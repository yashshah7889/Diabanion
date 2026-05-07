package com.example.diabetes1.service;

import com.example.diabetes1.entity.CgmReading;
import com.example.diabetes1.entity.MealOutcome;
import com.example.diabetes1.entity.MealType;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.CgmReadingRepository;
import com.example.diabetes1.repository.MealOutcomeRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Tracks AI carb suggestions and their actual glucose outcomes.
 *
 * LIFECYCLE:
 *   1. PRE_MEAL AI call → recordSuggestion() saves the AI's carb target
 *   2. POST_MEAL glucose logged → recordOutcome() links the glucose to the suggestion
 *   3. Next PRE_MEAL call → buildContextSection() returns history for the AI context
 *
 * WHY THIS MATTERS:
 *   Without this, the AI makes suggestions without ever knowing if they worked.
 *   With this, it can say "last time you had this meal and followed the 45g target,
 *   your glucose went to 10.2 (above target) — suggesting 40g today."
 */
@Service
@RequiredArgsConstructor
public class MealOutcomeService {

    private static final Pattern CARB_PATTERN =
            Pattern.compile("CARB TARGET:\\s*(\\d+(?:\\.\\d+)?)g", Pattern.CASE_INSENSITIVE);

    // max window to link a POST_MEAL glucose back to a PRE_MEAL suggestion
    private static final int LINK_WINDOW_HOURS = 4;

    private final MealOutcomeRepository mealOutcomeRepository;
    private final UserRepository userRepository;
    private final CgmReadingRepository cgmReadingRepository;

    /**
     * Called after a successful PRE_MEAL AI response.
     * Parses the carb target from the AI's text and saves an unresolved record.
     */
    @Transactional
    public void recordSuggestion(User user, MealType mealType,
                                 String mealDescription, String aiResponse) {
        Double suggestedCarbs = parseCarbTarget(aiResponse);

        MealOutcome outcome = MealOutcome.builder()
                .user(user)
                .mealType(mealType)
                .mealDescription(mealDescription)
                .aiSuggestedCarbs(suggestedCarbs)
                .recordedAt(LocalDateTime.now())
                .build();

        mealOutcomeRepository.save(outcome);
    }

    /**
     * Called when a POST_MEAL glucose reading is saved.
     * Finds the most recent unresolved suggestion for this user (within the 4-hour window)
     * and records the outcome against it.
     */
    @Transactional
    public void recordOutcome(Long userId, Double postMealGlucose) {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(LINK_WINDOW_HOURS);

        Optional<MealOutcome> pending = mealOutcomeRepository
                .findTopByUserIdAndResolvedAtIsNullAndRecordedAtAfterOrderByRecordedAtDesc(userId, cutoff);

        if (pending.isEmpty()) return; // no matching suggestion to link this reading to

        MealOutcome outcome = pending.get();
        outcome.setPostMealGlucose(postMealGlucose);
        outcome.setResolvedAt(LocalDateTime.now());

        Double targetGlucose = userRepository.findById(userId)
                .map(u -> u.getTargetGlucose() != null ? u.getTargetGlucose().doubleValue() : 8.0)
                .orElse(8.0);

        outcome.setOutcomeVsTarget(classify(postMealGlucose, targetGlucose));
        mealOutcomeRepository.save(outcome);
    }

    /**
     * Builds a history section for the AI context.
     * Shows resolved outcomes for the same meal type first (most relevant),
     * then fills with other recent outcomes if needed.
     */
    public String buildContextSection(Long userId, MealType mealType) {
        // most relevant: same meal type
        List<MealOutcome> byType = mealOutcomeRepository
                .findTop3ByUserIdAndMealTypeAndResolvedAtIsNotNullOrderByRecordedAtDesc(userId, mealType);

        // fallback: any recent resolved outcomes
        List<MealOutcome> recent = mealOutcomeRepository
                .findTop5ByUserIdAndResolvedAtIsNotNullOrderByRecordedAtDesc(userId);

        if (recent.isEmpty()) return "";

        // merge: same-type entries first, then others (deduped by id)
        java.util.LinkedHashMap<Long, MealOutcome> merged = new java.util.LinkedHashMap<>();
        byType.forEach(o -> merged.put(o.getId(), o));
        recent.forEach(o -> merged.put(o.getId(), o));

        List<MealOutcome> display = merged.values().stream().limit(4).toList();

        StringBuilder sb = new StringBuilder("=== MEAL OUTCOME HISTORY ===\n");
        sb.append("(your past AI suggestions and their actual glucose outcomes)\n");

        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("dd MMM HH:mm");
        for (MealOutcome o : display) {
            sb.append("\n");
            sb.append(o.getRecordedAt().format(fmt))
              .append(" | ").append(o.getMealType())
              .append(" | \"").append(o.getMealDescription()).append("\"\n");

            if (o.getAiSuggestedCarbs() != null) {
                sb.append("  AI suggested: ").append(o.getAiSuggestedCarbs()).append("g carbs");
            } else {
                sb.append("  AI suggested: unknown (could not parse carb target)");
            }

            if (o.getPostMealGlucose() != null) {
                sb.append(" → post-meal glucose: ").append(o.getPostMealGlucose()).append(" mmol/L");
                sb.append(" → ").append(formatOutcome(o.getOutcomeVsTarget()));
            }
            sb.append("\n");
        }
        sb.append("\n");
        return sb.toString();
    }

    /**
     * Called after each CGM sync. Finds unresolved pre-meal suggestions whose
     * 30–120 min post-meal window has passed and resolves them using CGM peak glucose.
     * Skips outcomes where the window is not yet over, or where no CGM data exists.
     */
    @Transactional
    public void resolveFromCgm(Long userId) {
        LocalDateTime cutoff = LocalDateTime.now().minusHours(LINK_WINDOW_HOURS);
        List<MealOutcome> pending = mealOutcomeRepository
                .findByUserIdAndResolvedAtIsNullAndRecordedAtAfter(userId, cutoff);
        if (pending.isEmpty()) return;

        double targetGlucose = userRepository.findById(userId)
                .map(u -> u.getTargetGlucose() != null ? u.getTargetGlucose().doubleValue() : 8.0)
                .orElse(8.0);

        ZoneId zone = ZoneId.systemDefault();

        for (MealOutcome outcome : pending) {
            LocalDateTime windowStart = outcome.getRecordedAt().plusMinutes(30);
            LocalDateTime windowEnd   = outcome.getRecordedAt().plusHours(2);

            // wait until the full window has elapsed before resolving
            if (LocalDateTime.now().isBefore(windowEnd.plusMinutes(15))) continue;

            Instant wStart = windowStart.atZone(zone).toInstant();
            Instant wEnd   = windowEnd.atZone(zone).toInstant();

            List<CgmReading> readings = cgmReadingRepository
                    .findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(userId, wStart, wEnd);

            if (readings.isEmpty()) continue; // no CGM data in window yet

            double peakGlucose = readings.stream()
                    .mapToDouble(CgmReading::getGlucoseMmol)
                    .max().orElse(0);

            outcome.setPostMealGlucose(Math.round(peakGlucose * 10.0) / 10.0);
            outcome.setResolvedAt(LocalDateTime.now());
            outcome.setOutcomeVsTarget(classify(peakGlucose, targetGlucose));
            mealOutcomeRepository.save(outcome);
        }
    }

    // ── Internals ─────────────────────────────────────────────────────────────

    /**
     * Extracts the carb number from "CARB TARGET: 45g — reason here".
     * Returns null if the format is not found (e.g. for BEDTIME/POST_MEAL contexts).
     */
    private Double parseCarbTarget(String aiResponse) {
        if (aiResponse == null) return null;
        Matcher m = CARB_PATTERN.matcher(aiResponse);
        return m.find() ? Double.parseDouble(m.group(1)) : null;
    }

    /**
     * Post-meal glucose classification relative to user's personal target.
     * T1D post-meal glucose is naturally higher than fasting target.
     * We use target + 3 mmol/L as the acceptable post-meal ceiling.
     */
    private String classify(double postMealGlucose, double targetGlucose) {
        double ceiling = targetGlucose + 3.0;
        if (postMealGlucose < targetGlucose)  return "BELOW_TARGET";
        if (postMealGlucose <= ceiling)        return "ON_TARGET";
        return "ABOVE_TARGET";
    }

    private String formatOutcome(String outcome) {
        if (outcome == null) return "outcome unknown";
        return switch (outcome) {
            case "BELOW_TARGET" -> "BELOW TARGET (may have under-eaten)";
            case "ON_TARGET"    -> "ON TARGET ✓";
            case "ABOVE_TARGET" -> "ABOVE TARGET (glucose went higher than expected)";
            default             -> outcome;
        };
    }
}
