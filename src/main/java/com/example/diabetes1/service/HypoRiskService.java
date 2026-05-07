package com.example.diabetes1.service;

import com.example.diabetes1.dto.HypoRiskResult;
import com.example.diabetes1.entity.ActivityLevel;
import com.example.diabetes1.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
public class HypoRiskService {

    private final CurrentGlucoseService currentGlucoseService;
    private final OvernightCgmService overnightCgmService;
    private final IobService iobService;
    private final ExerciseLogService exerciseLogService;

    /**
     * Calculates a 0-100 hypo risk score from five independent factors.
     * Score bands: LOW 0-25, MODERATE 26-50, HIGH 51-75, VERY_HIGH 76-100.
     *
     * Factor weights:
     *   Current glucose level    → up to 30 pts
     *   Glucose trend direction  → up to 25 pts
     *   Recent rapid insulin     → up to 20 pts
     *   Night lows last 7 days   → up to 15 pts
     *   Activity level           → up to 10 pts
     */
    public HypoRiskResult calculate(User user) {
        int score = 0;
        List<String> factors = new ArrayList<>();

        // ── Factor 1: Current glucose (0–30 pts) ──────────────────────────────
        Double glucose = currentGlucoseService.findLatest(user.getId())
                .map(CurrentGlucoseService.GlucosePoint::value)
                .orElse(null);

        if (glucose != null) {
            if (glucose <= 3.0) {
                score += 30;
                factors.add("glucose critically low (" + glucose + " mmol/L)");
            } else if (glucose <= 5.0) {
                score += 20;
                factors.add("glucose borderline low (" + glucose + " mmol/L)");
            } else if (glucose <= 7.0) {
                score += 10;
                factors.add("glucose low-normal (" + glucose + " mmol/L)");
            }
        }

        // ── Factor 2: Glucose trend (0–25 pts) ────────────────────────────────
        List<CurrentGlucoseService.GlucosePoint> last5 = currentGlucoseService
                .findRecentDescending(user.getId(), 1).stream().limit(5).toList();
        if (last5.size() >= 3) {
            double recent = last5.subList(0, 2).stream()
                    .mapToDouble(CurrentGlucoseService.GlucosePoint::value).average().orElse(0);
            double older  = last5.subList(2, last5.size()).stream()
                    .mapToDouble(CurrentGlucoseService.GlucosePoint::value).average().orElse(0);
            double diff = recent - older;
            if (diff < -2.0) {
                score += 25;
                factors.add("glucose falling rapidly");
            } else if (diff < -0.5) {
                score += 12;
                factors.add("glucose trending down");
            }
        }

        // ── Factor 3: Insulin on Board (0–20 pts) ─────────────────────────────
        double iob = iobService.calculateTotalIob(user.getId());
        if (iob >= 3.0) {
            score += 20;
            factors.add(iob + "u IOB — significant insulin still active");
        } else if (iob >= 1.5) {
            score += 12;
            factors.add(iob + "u IOB — moderate insulin still active");
        } else if (iob >= 0.5) {
            score += 5;
            factors.add(iob + "u IOB — small amount of insulin still active");
        }

        // ── Factor 4: Night lows in last 7 days (0–15 pts) — from CGM ─────────
        long nightLows7d = overnightCgmService.countNightLowsInLastNDays(user.getId(), 7);
        if (nightLows7d >= 3) {
            score += 15;
            factors.add(nightLows7d + " night lows in last 7 days");
        } else if (nightLows7d >= 1) {
            score += 8;
            factors.add(nightLows7d + " night low(s) in last 7 days");
        }

        // ── Factor 5: Activity level (0–10 pts) ───────────────────────────────
        if (user.getActivityLevel() == ActivityLevel.ATHLETE) {
            score += 10;
            factors.add("athlete activity level");
        } else if (user.getActivityLevel() == ActivityLevel.VERY_ACTIVE) {
            score += 7;
            factors.add("very active lifestyle");
        } else if (user.getActivityLevel() == ActivityLevel.MODERATELY_ACTIVE) {
            score += 3;
        }

        // ── Factor 6: Recent exercise — most critical risk factor (0–25 pts) ──
        // Aerobic exercise raises insulin sensitivity for up to 24h.
        // Anaerobic exercise causes a delayed glycogen-replenishment crash 6–12h post-workout.
        // This outweighs generic activity level because it is session-specific evidence.
        int exercisePts = exerciseLogService.computeRiskContribution(user.getId());
        if (exercisePts > 0) {
            score += exercisePts;
            String desc = exerciseLogService.riskFactorDescription(user.getId());
            if (desc != null) factors.add(desc);
        }

        score = Math.min(100, score);

        String level;
        if (score >= 76)      level = "VERY_HIGH";
        else if (score >= 51) level = "HIGH";
        else if (score >= 26) level = "MODERATE";
        else                  level = "LOW";

        String hypoPrediction = predictHypo(user.getId());

        return new HypoRiskResult(score, level, factors, glucose, hypoPrediction);
    }

    /**
     * Predicts when (if ever) glucose will reach 4.0 mmol/L using least-squares
     * linear regression over the last 5 readings.
     *
     * WHY LEAST SQUARES (not just first-to-last slope):
     *   A single noisy reading at the start or end would skew a simple slope badly.
     *   Least squares fits the best straight line through all 5 points — much more
     *   robust to a single mis-timed or inaccurate reading.
     *
     * Returns null if:
     *   - Fewer than 3 readings (not enough for a meaningful trend)
     *   - Slope is flat or positive (glucose not falling)
     *   - Predicted time to 4.0 is > 120 min (too far out to be actionable)
     *
     * Returns a warning string if glucose is predicted to hit 4.0 within 2 hours.
     */
    public String predictHypo(Long userId) {
        List<CurrentGlucoseService.GlucosePoint> last5 = currentGlucoseService
                .findRecentDescending(userId, 1).stream().limit(5).toList();

        if (last5.size() < 3) return null;

        // convert timestamps to minutes-ago (relative to now) for regression
        Instant now = Instant.now();
        int n = last5.size();

        double[] x = new double[n]; // minutes ago (positive = in the past)
        double[] y = new double[n]; // glucose values

        for (int i = 0; i < n; i++) {
            x[i] = Duration.between(last5.get(i).timestamp(), now).toMinutes();
            y[i] = last5.get(i).value();
        }

        // least squares: slope (b) and intercept (a) for y = a + b*x
        // where x=0 is "now" and x is minutes in the past
        double sumX  = 0, sumY  = 0, sumXY = 0, sumX2 = 0;
        for (int i = 0; i < n; i++) {
            sumX  += x[i];
            sumY  += y[i];
            sumXY += x[i] * y[i];
            sumX2 += x[i] * x[i];
        }
        double denominator = (n * sumX2 - sumX * sumX);
        if (Math.abs(denominator) < 1e-9) return null; // all readings at same time

        double slope     = (n * sumXY - sumX * sumY) / denominator; // mmol/L per minute-in-past
        double intercept = (sumY - slope * sumX) / n;               // glucose at x=0 (now)

        // slope here is "change per minute going backwards in time"
        // a positive slope means glucose was higher in the past → falling now
        // we want: ratePerMinute = how fast glucose is changing going forward
        // going forward = decreasing x → rate = -slope
        double ratePerMinuteForward = -slope;

        // only warn if glucose is actually falling
        if (ratePerMinuteForward >= 0) return null;

        double currentGlucose = intercept;
        double hypoThreshold  = 4.0;

        if (currentGlucose <= hypoThreshold) return null; // already at/below threshold

        // minutes until glucose hits 4.0 at current rate
        double minutesToHypo = (currentGlucose - hypoThreshold) / Math.abs(ratePerMinuteForward);

        if (minutesToHypo > 120) return null; // too far out to warn about

        long minutesRounded = Math.round(minutesToHypo);
        String urgency = minutesToHypo <= 30 ? "URGENT — " : "";

        return urgency + "Glucose falling at " +
               String.format("%.2f", Math.abs(ratePerMinuteForward)) +
               " mmol/L per minute — may reach 4.0 mmol/L in ~" +
               minutesRounded + " min based on current trend";
    }

    /**
     * Returns a safety alert string when exercise is mentioned in notes and the
     * current glucose creates a risk. Returns null if exercise not mentioned or
     * glucose is in a safe range.
     */
    public String exerciseAlert(Double glucose, String notes) {
        if (glucose == null || !mentionsExercise(notes)) return null;

        if (glucose <= 3.0)  return "STOP — glucose critically low (" + glucose + " mmol/L). Treat hypo BEFORE any exercise.";
        if (glucose <= 5.0)  return "Glucose low before exercise (" + glucose + " mmol/L). Eat 15g fast carbs (juice / glucose tabs) and wait 15 minutes. Light walking only.";
        if (glucose <= 9.0)  return null; // safe range — no alert needed
        if (glucose <= 14.0) return "Glucose elevated (" + glucose + " mmol/L). Avoid high-intensity exercise — stick to moderate walking or light yoga right now.";
        return "Glucose very high (" + glucose + " mmol/L). Avoid exercise until it comes down. High-intensity training can push it higher. Check for ketones.";
    }

    private static boolean mentionsExercise(String text) {
        if (text == null || text.isBlank()) return false;
        String t = text.toLowerCase();
        return t.contains("exercise") || t.contains("workout") || t.contains("walk")
            || t.contains("run") || t.contains("gym") || t.contains("jog")
            || t.contains("swim") || t.contains("sport") || t.contains("cycling")
            || t.contains("cardio") || t.contains("training");
    }
}
