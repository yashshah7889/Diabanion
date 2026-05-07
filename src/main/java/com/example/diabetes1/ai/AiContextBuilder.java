package com.example.diabetes1.ai;

import com.example.diabetes1.dto.HypoRiskResult;
import com.example.diabetes1.entity.MealType;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.entity.UserFoodPreference;
import com.example.diabetes1.repository.FoodPreferenceRepository;
import com.example.diabetes1.repository.InsulinDoseRepository;
import com.example.diabetes1.service.CurrentGlucoseService;
import com.example.diabetes1.service.IobService;
import com.example.diabetes1.service.MealOutcomeService;
import com.example.diabetes1.service.OvernightCgmService;
import com.example.diabetes1.service.PatternAnalysisService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
@RequiredArgsConstructor
public class AiContextBuilder {

    private final CurrentGlucoseService currentGlucoseService;
    private final InsulinDoseRepository insulinDoseRepository;
    private final PatternAnalysisService patternAnalysisService;
    private final OvernightCgmService overnightCgmService;
    private final FoodPreferenceRepository foodPreferenceRepository;
    private final MealOutcomeService mealOutcomeService;
    private final IobService iobService;

    private static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("HH:mm dd-MMM");

    public String build(User user, String mealType, String mealDescription,
                        String extraNotes, boolean isPostMeal, boolean isBedtime,
                        HypoRiskResult hypoRisk, String bedtimeSection,
                        String conversationHistory) {
        StringBuilder ctx = new StringBuilder();

        appendUserProfile(ctx, user);
        appendHypoRisk(ctx, hypoRisk);
        appendLastNightSection(ctx, user.getId());
        appendGlucoseSection(ctx, user.getId());
        appendInsulinSection(ctx, user.getId());
        appendIobSection(ctx, user.getId());

        if (isBedtime) {
            // Bedtime: replace food preferences + daytime pattern with sleep-specific sections
            if (bedtimeSection != null) ctx.append(bedtimeSection);
            appendBedtimeRequest(ctx, mealDescription, extraNotes);
        } else {
            appendFoodPreferences(ctx, user, mealType);
            appendPatternSection(ctx, user.getId());
            appendMealOutcomeHistory(ctx, user.getId(), MealType.valueOf(mealType));
            // Conversation history goes right before the meal request so it's the last thing the AI reads
            if (conversationHistory != null && !conversationHistory.isBlank()) {
                ctx.append(conversationHistory);
            }
            appendMealRequest(ctx, user.getId(), mealType, mealDescription, extraNotes, isPostMeal);
        }

        return ctx.toString();
    }

    private void appendUserProfile(StringBuilder ctx, User user) {
        ctx.append("=== USER PROFILE ===\n");
        ctx.append("Name: ").append(user.getName()).append("\n");
        ctx.append("Weight: ").append(user.getWeightKg()).append(" kg\n");
        ctx.append("Activity Level: ").append(user.getActivityLevel()).append("\n");
        if (user.getInsulinToCarbRatio() != null) {
            ctx.append("Insulin-to-Carb Ratio: 1 unit covers ").append(user.getInsulinToCarbRatio()).append("g carbs\n");
        }
        if (user.getTargetGlucose() != null) {
            ctx.append("Target Glucose: ").append(user.getTargetGlucose()).append(" mmol/L\n");
        }
        ctx.append("\n");
    }

    private void appendHypoRisk(StringBuilder ctx, HypoRiskResult risk) {
        ctx.append("=== HYPO RISK SCORE ===\n");
        ctx.append("NOTE: This is a relative safety indicator derived from available data — NOT a clinical diagnostic tool.\n");
        ctx.append("Score: ").append(risk.getScore()).append("/100 (").append(risk.getLevel()).append(")\n");
        if (!risk.getFactors().isEmpty()) {
            ctx.append("Factors driving the score: ").append(String.join(", ", risk.getFactors())).append("\n");
        }
        // Hypo prediction from linear regression — include if available
        if (risk.getHypoPrediction() != null) {
            ctx.append("TREND PREDICTION: ").append(risk.getHypoPrediction()).append("\n");
        }
        switch (risk.getLevel()) {
            case "VERY_HIGH" -> ctx.append("ACTION: Treat this as high-priority safety concern. Prioritise glucose-raising foods.\n");
            case "HIGH"      -> ctx.append("ACTION: Recommend extra carb buffer and monitor closely.\n");
            case "MODERATE"  -> ctx.append("ACTION: Note the elevated risk when sizing carb recommendations.\n");
            default          -> {}
        }
        ctx.append("\n");
    }

    private void appendLastNightSection(StringBuilder ctx, Long userId) {
        ctx.append("=== LAST NIGHT (CGM) ===\n");

        OvernightCgmService.OvernightSummary night = overnightCgmService.getLastNightSummary(userId);

        if (!night.hasCgmData()) {
            ctx.append("No CGM data for last night — CGM may not have been synced.\n");
            ctx.append("Factor this uncertainty into your advice.\n");
        } else {
            ctx.append("Readings recorded: ").append(night.readingCount()).append("\n");
            if (night.wakeUpGlucose() != null) {
                ctx.append("Wake-up glucose (last reading before 7:30 AM): ")
                   .append(night.wakeUpGlucose()).append(" mmol/L\n");
            }
            ctx.append("Night low (<4.0): ").append(night.hadNightLow() ? "YES" : "No");
            if (night.hadNightLow() && night.nightLowValue() != null) {
                ctx.append(" — lowest ").append(night.nightLowValue()).append(" mmol/L");
            }
            ctx.append("\n");
            ctx.append("Night high (>9.5): ").append(night.hadNightHigh() ? "YES" : "No");
            if (night.hadNightHigh() && night.nightHighValue() != null) {
                ctx.append(" — highest ").append(night.nightHighValue()).append(" mmol/L");
            }
            ctx.append("\n");
        }
        ctx.append("\n");
    }

    private void appendGlucoseSection(StringBuilder ctx, Long userId) {
        ctx.append("=== CURRENT GLUCOSE ===\n");

        currentGlucoseService.findLatest(userId).ifPresentOrElse(p -> {
            String status  = CurrentGlucoseService.computeStatus(p.value());
            String timeStr = FMT.format(p.timestamp().atZone(ZoneId.systemDefault()));
            ctx.append("Latest: ").append(p.value()).append(" mmol/L")
               .append(" (").append(status).append(")")
               .append(" at ").append(timeStr);
            if ("CGM".equals(p.source())) ctx.append(" [CGM Live]");
            ctx.append("\n");
        }, () -> ctx.append("No readings available.\n"));

        List<CurrentGlucoseService.GlucosePoint> recent = currentGlucoseService.findRecentDescending(userId, 2);
        if (!recent.isEmpty()) {
            double high = recent.stream().mapToDouble(CurrentGlucoseService.GlucosePoint::value).max().orElse(0);
            double low  = recent.stream().mapToDouble(CurrentGlucoseService.GlucosePoint::value).min().orElse(0);
            ctx.append("2-hour high: ").append(high).append(" mmol/L\n");
            ctx.append("2-hour low:  ").append(low).append(" mmol/L\n");
        }
        ctx.append("\n");
    }

    private void appendInsulinSection(StringBuilder ctx, Long userId) {
        ctx.append("=== LAST INSULIN DOSE ===\n");
        insulinDoseRepository.findTopByUserIdOrderByDoseTimeDesc(userId).ifPresentOrElse(d -> {
            ctx.append("Type: ").append(d.getInsulinType()).append("\n");
            ctx.append("Units: ").append(d.getUnits()).append("\n");
            ctx.append("Time: ").append(d.getDoseTime().format(FMT)).append("\n");
            if (d.getNotes() != null && !d.getNotes().isBlank()) {
                ctx.append("Notes: ").append(d.getNotes()).append("\n");
            }
        }, () -> ctx.append("No insulin doses logged yet.\n"));
        ctx.append("\n");
    }

    private void appendIobSection(StringBuilder ctx, Long userId) {
        double iob = iobService.calculateTotalIob(userId);
        ctx.append("=== INSULIN ON BOARD (IOB) ===\n");
        if (iob > 0) {
            ctx.append("Rapid-acting insulin still active: ").append(iob).append("u\n");
            ctx.append("(Linear decay over 4-hour duration of action — factor into carb sizing)\n");
        } else {
            ctx.append("No rapid-acting insulin currently active.\n");
        }
        ctx.append("\n");
    }

    private void appendFoodPreferences(StringBuilder ctx, User user, String mealTypeStr) {
        ctx.append("=== FOOD PREFERENCES ===\n");

        if (user.getDietType() != null) {
            ctx.append("Diet type: ").append(user.getDietType()).append("\n");
        }

        List<UserFoodPreference> allPrefs = foodPreferenceRepository.findByUserId(user.getId());

        if (allPrefs.isEmpty()) {
            ctx.append("No food preferences set yet — suggest a variety of suitable options.\n\n");
            return;
        }

        MealType currentMeal = MealType.valueOf(mealTypeStr);
        allPrefs.stream()
                .filter(p -> p.getMealType() == currentMeal)
                .findFirst()
                .ifPresent(p -> {
                    ctx.append("THIS MEAL (").append(p.getMealType()).append(") — prioritise these:\n");
                    appendPrefLine(ctx, "  Preferred foods", p.getPreferredFoods());
                    appendPrefLine(ctx, "  Avoid",           p.getAvoidFoods());
                    appendPrefLine(ctx, "  Cuisine",         p.getCuisinePreference());
                    appendPrefLine(ctx, "  Notes",           p.getNotes());
                });

        allPrefs.stream()
                .filter(p -> p.getMealType() != currentMeal)
                .forEach(p -> {
                    ctx.append(p.getMealType()).append(": ");
                    ctx.append(p.getPreferredFoods() != null ? p.getPreferredFoods() : "no preference set");
                    if (p.getAvoidFoods() != null) ctx.append(" | avoid: ").append(p.getAvoidFoods());
                    ctx.append("\n");
                });

        ctx.append("\n");
    }

    private void appendPrefLine(StringBuilder ctx, String label, String value) {
        if (value != null && !value.isBlank()) {
            ctx.append(label).append(": ").append(value).append("\n");
        }
    }

    private void appendPatternSection(StringBuilder ctx, Long userId) {
        PatternSummary p = patternAnalysisService.analyse(userId);
        ctx.append("=== PERSONAL PATTERNS (last 30 days) ===\n");

        if (!p.isHasEnoughData()) {
            ctx.append("Not enough history yet — advice based on today's data only.\n\n");
            return;
        }

        ctx.append("Night lows: ").append(p.getNightLowsLast30Days()).append(" nights in 30 days\n");
        ctx.append("Night highs: ").append(p.getNightHighsLast30Days()).append(" nights in 30 days\n");
        if (p.getAverageWakeUpGlucose() != null) {
            ctx.append("Average wake-up glucose: ")
               .append(String.format("%.1f", p.getAverageWakeUpGlucose()))
               .append(" mmol/L\n");
        }
        ctx.append("This week — daytime lows: ").append(p.getLowsLast7Days())
           .append(", daytime highs: ").append(p.getHighsLast7Days()).append("\n");
        if (p.getAverageGlucoseLast7Days() != null) {
            ctx.append("7-day daytime average: ")
               .append(String.format("%.1f", p.getAverageGlucoseLast7Days()))
               .append(" mmol/L\n");
        }
        ctx.append("Recent trend: ").append(p.getRecentTrend()).append("\n");
        ctx.append("Highest post-meal spike risk: ").append(p.getHighestRiskMealType()).append("\n");
        ctx.append("Daytime averages by period:\n");
        appendAvg(ctx, "  Morning   (06–12)", p.getMorningAvg());
        appendAvg(ctx, "  Afternoon (12–18)", p.getAfternoonAvg());
        appendAvg(ctx, "  Evening   (18–22)", p.getEveningAvg());
        ctx.append("\n");
    }

    private void appendAvg(StringBuilder ctx, String label, Double value) {
        ctx.append(label).append(": ");
        ctx.append(value != null ? value + " mmol/L" : "no data").append("\n");
    }

    private void appendBedtimeRequest(StringBuilder ctx, String mealDescription, String extraNotes) {
        ctx.append("=== BEDTIME REQUEST ===\n");
        if (mealDescription != null && !mealDescription.isBlank()) {
            ctx.append("Last meal / planned snack: ").append(mealDescription).append("\n");
        }
        if (extraNotes != null && !extraNotes.isBlank()) {
            ctx.append("Extra notes: ").append(extraNotes).append("\n");
        }
        ctx.append("\nIs it safe for me to sleep now? Should I eat a bedtime snack, and if so, what?");
    }

    private void appendMealOutcomeHistory(StringBuilder ctx, Long userId, MealType mealType) {
        String history = mealOutcomeService.buildContextSection(userId, mealType);
        if (history != null && !history.isBlank()) {
            ctx.append(history);
        }
    }

    private void appendMealRequest(StringBuilder ctx, Long userId, String mealType, String mealDescription,
                                   String extraNotes, boolean isPostMeal) {
        if (isPostMeal) {
            ctx.append("=== MEAL JUST EATEN ===\n");
            ctx.append("Meal type: ").append(mealType).append("\n");
            ctx.append("Food eaten: ").append(mealDescription).append("\n");
            ctx.append("DATA NOTE: Post-meal spike patterns above only reflect meals where the user manually logged glucose 30-120 min after eating. Meals with no post-meal reading logged are excluded — spike risk may be underestimated.\n");
        } else {
            ctx.append("=== MEAL BEING PLANNED ===\n");
            ctx.append("Meal type: ").append(mealType).append("\n");
            ctx.append("Food: ").append(mealDescription).append("\n");
            // Pre-bolus timing based on current glucose — key T1D practice to prevent post-meal spikes
            currentGlucoseService.findLatest(userId).ifPresent(p -> {
                double g = p.value();
                String timing;
                if      (g < 4.0) timing = "glucose is LOW — eat first, give insulin with or after food";
                else if (g < 5.5) timing = "give insulin right before eating (0–5 min pre-bolus)";
                else if (g < 8.0) timing = "give insulin 10–15 min before eating";
                else              timing = "give insulin 20–30 min before eating — glucose is above target";
                ctx.append("PRE-BOLUS TIMING CONTEXT: ").append(timing).append("\n");
            });
        }
        if (extraNotes != null && !extraNotes.isBlank()) {
            ctx.append("Extra notes: ").append(extraNotes).append("\n");
        }
        ctx.append("\n");
        if (isPostMeal) {
            ctx.append("Analyse what I ate. Predict my glucose trajectory and advise on exercise timing and what to adjust at my next meal.");
        } else {
            ctx.append("Give me carb target, protein target, pre-bolus timing, food options, exercise note if applicable, and any pattern alerts.");
        }
    }
}
