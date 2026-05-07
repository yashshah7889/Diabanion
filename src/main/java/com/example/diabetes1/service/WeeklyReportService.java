package com.example.diabetes1.service;

import com.example.diabetes1.ai.GroqMessage;
import com.example.diabetes1.ai.GroqRequest;
import com.example.diabetes1.ai.GroqResponse;
import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.WeeklyReportResponseDto;
import com.example.diabetes1.entity.*;
import com.example.diabetes1.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class WeeklyReportService {

    private static final String MODEL = "llama-3.3-70b-versatile";

    private static final String NARRATIVE_PROMPT = """
            You are writing a T1D weekly summary for an endocrinologist.
            Write exactly 4 clinical sentences using only the data below — no assumptions, no advice:
            1. Overall glucose control: reference the average glucose, TIR%, and trend (stable/improving/worsening based on CV%).
            2. Hypoglycemia and hyperglycemia: cite exact counts and the overnight low/high nights.
            3. Lifestyle context: mention exercise sessions and meal patterns if available.
            4. One key observation — either a concern (if hypo events > 3, or TIR < 50%, or CV > 50%) or a positive finding.
            Be objective and factual. Use mmol/L throughout. Do not give medical recommendations.
            """;

    private final UserRepository           userRepository;
    private final GlucoseReadingRepository glucoseReadingRepository;
    private final CgmReadingRepository     cgmReadingRepository;
    private final InsulinDoseRepository    insulinDoseRepository;
    private final MealLogRepository        mealLogRepository;
    private final OvernightCgmService      overnightCgmService;
    private final ExerciseLogRepository    exerciseLogRepository;
    private final KetoneReadingRepository  ketoneReadingRepository;
    private final RestClient               groqRestClient;

    public WeeklyReportResponseDto generate(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("User not found: " + userId));

        LocalDate today   = LocalDate.now();
        LocalDate weekAgo = today.minusDays(7);
        LocalDateTime since7dLocal   = weekAgo.atStartOfDay();
        Instant       since7dInstant = since7dLocal.atZone(ZoneId.systemDefault()).toInstant();

        WeeklyReportResponseDto.WeeklyReportResponseDtoBuilder b = WeeklyReportResponseDto.builder()
                .patientName(user.getName())
                .reportFrom(weekAgo)
                .reportTo(today)
                .generatedOn(today);

        // ── Glucose ───────────────────────────────────────────────────────────
        List<Double> manual = glucoseReadingRepository.findReadingsSince(userId, since7dLocal)
                .stream().map(GlucoseReading::getGlucoseValue)
                .filter(Objects::nonNull).collect(Collectors.toList());
        List<Double> cgm = cgmReadingRepository
                .findByUserIdAndRecordedAtAfterOrderByRecordedAtDesc(userId, since7dInstant)
                .stream().map(CgmReading::getGlucoseMmol).collect(Collectors.toList());

        List<Double> all = new ArrayList<>(manual);
        all.addAll(cgm);

        if (all.size() < 3) {
            b.insufficientGlucoseData(true).totalReadings(all.size());
        } else {
            b.insufficientGlucoseData(false);
            b.totalReadings(all.size());

            long inRange = all.stream().filter(v -> v >= 3.9 && v <= 10.0).count();
            long below   = all.stream().filter(v -> v < 3.9).count();
            long above   = all.stream().filter(v -> v > 10.0).count();
            int  total   = all.size();

            double avg = all.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            double var  = all.stream().mapToDouble(v -> Math.pow(v - avg, 2)).average().orElse(0);
            double sd   = Math.sqrt(var);
            double cv   = avg > 0 ? r1(sd / avg * 100) : 0;

            b.tirPercent(r1(inRange * 100.0 / total))
             .timeBelowPercent(r1(below * 100.0 / total))
             .timeAbovePercent(r1(above * 100.0 / total))
             .avgGlucose(r1(avg))
             .cvPercent(cv)
             .cvStatus(cv < 36 ? "STABLE" : cv < 50 ? "VARIABLE" : "HIGHLY_VARIABLE")
             .lowestGlucose(all.stream().mapToDouble(Double::doubleValue).min().orElse(0))
             .highestGlucose(all.stream().mapToDouble(Double::doubleValue).max().orElse(0))
             .hypoEvents((int) below)
             .hyperEvents((int) above);
        }

        // ── Overnight (from CGM — no manual entry needed) ─────────────────────
        b.nightLogDaysSubmitted((int) overnightCgmService.countNightsWithDataInLastNDays(userId, 7))
         .nightLowDays((int) overnightCgmService.countNightLowsInLastNDays(userId, 7))
         .nightHighDays((int) overnightCgmService.countNightHighsInLastNDays(userId, 7));

        Double avgWakeUp = overnightCgmService.averageWakeUpGlucoseLastNDays(userId, 7);
        if (avgWakeUp != null) b.avgWakeUpGlucose(avgWakeUp);

        // ── Insulin ───────────────────────────────────────────────────────────
        List<InsulinDose> allDoses = insulinDoseRepository.findByUserIdAndDoseTimeAfter(userId, since7dLocal);
        b.totalInsulinDoses(allDoses.size());

        double rapidTotal = allDoses.stream()
                .filter(d -> d.getInsulinType() == InsulinType.RAPID_ACTING)
                .mapToDouble(d -> d.getUnits() != null ? d.getUnits() : 0).sum();
        double longTotal = allDoses.stream()
                .filter(d -> d.getInsulinType() == InsulinType.LONG_ACTING)
                .mapToDouble(d -> d.getUnits() != null ? d.getUnits() : 0).sum();

        b.avgDailyRapidUnits(r1(rapidTotal / 7.0))
         .avgDailyLongUnits(r1(longTotal / 7.0));

        // ── Meals ─────────────────────────────────────────────────────────────
        List<MealLog> meals = mealLogRepository.findByUserIdAndMealTimeAfter(userId, since7dLocal);
        b.totalMealsLogged(meals.size());

        OptionalDouble avgCarbs = meals.stream()
                .filter(m -> m.getCarbsGrams() != null)
                .mapToDouble(MealLog::getCarbsGrams).average();
        if (avgCarbs.isPresent()) b.avgCarbsPerMeal(r1(avgCarbs.getAsDouble()));

        meals.stream()
                .filter(m -> m.getMealType() != null)
                .collect(Collectors.groupingBy(MealLog::getMealType, Collectors.counting()))
                .entrySet().stream()
                .max(Map.Entry.comparingByValue())
                .ifPresent(e -> b.mostLoggedMealType(e.getKey().name()));

        // ── Exercise ──────────────────────────────────────────────────────────
        List<ExerciseLog> exercises = exerciseLogRepository
                .findByUserIdAndLoggedAtAfterOrderByLoggedAtDesc(userId, since7dLocal);
        b.exerciseSessions(exercises.size());
        b.totalExerciseMinutes(exercises.stream()
                .mapToInt(e -> e.getDurationMinutes() != null ? e.getDurationMinutes() : 0).sum());

        if (!exercises.isEmpty()) {
            Map<ExerciseType, Long> byType = exercises.stream()
                    .collect(Collectors.groupingBy(ExerciseLog::getExerciseType, Collectors.counting()));
            String summary = byType.entrySet().stream()
                    .map(e -> e.getValue() + " " + e.getKey().name().toLowerCase())
                    .collect(Collectors.joining(", "));
            b.exerciseSummary(summary);
        } else {
            b.exerciseSummary("none logged");
        }

        // ── Ketones ───────────────────────────────────────────────────────────
        List<KetoneReading> ketones = ketoneReadingRepository
                .findByUserIdAndRecordedAtAfter(userId, since7dLocal);
        b.ketoneReadings(ketones.size());
        ketones.stream()
                .filter(k -> k.getKetoneValue() != null)
                .max(Comparator.comparingDouble(KetoneReading::getKetoneValue))
                .ifPresent(k -> {
                    b.highestKetone(k.getKetoneValue());
                    b.highestKetoneLevel(ketoneLevel(k.getKetoneValue()));
                });

        // ── AI narrative ──────────────────────────────────────────────────────
        WeeklyReportResponseDto partial = b.build();
        b.aiNarrative(generateNarrative(partial));

        return b.build();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private String generateNarrative(WeeklyReportResponseDto r) {
        StringBuilder ctx = new StringBuilder();
        ctx.append("Patient: ").append(r.getPatientName())
           .append(" | Period: ").append(r.getReportFrom()).append(" to ").append(r.getReportTo()).append("\n\n");

        if (r.isInsufficientGlucoseData()) {
            ctx.append("GLUCOSE: Only ").append(r.getTotalReadings()).append(" readings — insufficient data.\n");
        } else {
            ctx.append("GLUCOSE (").append(r.getTotalReadings()).append(" readings):\n");
            ctx.append("  Average: ").append(r.getAvgGlucose()).append(" mmol/L\n");
            ctx.append("  TIR (3.9–10.0): ").append(r.getTirPercent()).append("%")
               .append(" | Below: ").append(r.getTimeBelowPercent()).append("%")
               .append(" | Above: ").append(r.getTimeAbovePercent()).append("%\n");
            ctx.append("  CV: ").append(r.getCvPercent()).append("% (").append(r.getCvStatus()).append(")\n");
            ctx.append("  Lowest: ").append(r.getLowestGlucose()).append(" | Highest: ").append(r.getHighestGlucose()).append(" mmol/L\n");
            ctx.append("  Hypo events (<3.9): ").append(r.getHypoEvents())
               .append(" | Hyper events (>10.0): ").append(r.getHyperEvents()).append("\n");
        }

        ctx.append("\nOVERNIGHT (").append(r.getNightLogDaysSubmitted()).append("/7 days reported):\n");
        ctx.append("  Night lows: ").append(r.getNightLowDays())
           .append(" | Night highs: ").append(r.getNightHighDays()).append("\n");
        if (r.getAvgWakeUpGlucose() != null)
            ctx.append("  Avg wake-up glucose: ").append(r.getAvgWakeUpGlucose()).append(" mmol/L\n");

        ctx.append("\nINSULIN:\n");
        ctx.append("  Total doses: ").append(r.getTotalInsulinDoses()).append("\n");
        ctx.append("  Avg rapid-acting: ").append(r.getAvgDailyRapidUnits()).append("u/day\n");
        ctx.append("  Avg long-acting: ").append(r.getAvgDailyLongUnits()).append("u/day\n");

        ctx.append("\nLIFESTYLE:\n");
        ctx.append("  Meals logged: ").append(r.getTotalMealsLogged());
        if (r.getAvgCarbsPerMeal() != null)
            ctx.append(" | Avg carbs/meal: ").append(r.getAvgCarbsPerMeal()).append("g");
        ctx.append("\n");
        ctx.append("  Exercise: ").append(r.getExerciseSessions()).append(" sessions | ")
           .append(r.getTotalExerciseMinutes()).append(" min total | ").append(r.getExerciseSummary()).append("\n");

        if (r.getKetoneReadings() != null && r.getKetoneReadings() > 0) {
            ctx.append("\nKETONES: ").append(r.getKetoneReadings()).append(" readings | Highest: ")
               .append(r.getHighestKetone()).append(" mmol/L (").append(r.getHighestKetoneLevel()).append(")\n");
        }

        try {
            GroqRequest req = GroqRequest.builder()
                    .model(MODEL)
                    .maxTokens(200)
                    .temperature(0.3)
                    .messages(List.of(
                            new GroqMessage("system", NARRATIVE_PROMPT),
                            new GroqMessage("user", ctx.toString())
                    ))
                    .build();

            GroqResponse resp = groqRestClient
                    .post()
                    .uri("/openai/v1/chat/completions")
                    .body(req)
                    .retrieve()
                    .body(GroqResponse.class);

            return resp != null ? resp.getResponseText() : "AI narrative unavailable.";
        } catch (Exception e) {
            return "AI narrative unavailable — check API connectivity.";
        }
    }

    private static String ketoneLevel(double v) {
        if (v < 0.6)  return "NORMAL";
        if (v < 1.5)  return "SLIGHTLY_ELEVATED";
        if (v < 3.0)  return "ELEVATED";
        return "DKA_RISK";
    }

    private static double r1(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
