package com.example.diabetes1.service;

import com.example.diabetes1.entity.BedtimeLog;
import com.example.diabetes1.repository.BedtimeLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Computes a personalized overnight glucose prediction for the AI context.
 *
 * HOW IT WORKS:
 *   1. Load all historical BedtimeLogs for this user.
 *   2. For each one, look up the overnight CGM data (10 PM → 7:30 AM) via OvernightCgmService.
 *   3. Record the pair: (bedtime BG, wake-up BG, had night low).
 *   4. Filter to "similar" nights — bedtime BG within ±2 mmol/L of tonight's BG.
 *      If no close matches yet, fall back to all nights.
 *   5. Calculate: average overnight drop, predicted morning BG, night low rate.
 *
 * The prediction improves every night the CGM syncs — completely personalized over time.
 */
@Service
@RequiredArgsConstructor
public class BedtimePredictionService {

    private final BedtimeLogRepository bedtimeLogRepository;
    private final OvernightCgmService overnightCgmService;

    /** Returns a pre-formatted context section string ready to be appended to the AI prompt. */
    public String buildContextSection(Long userId, double currentBedtimeGlucose) {
        List<BedtimeLog> history = bedtimeLogRepository.findByUserIdOrderByLogDateDesc(userId);

        if (history.isEmpty()) {
            return """
                    === PERSONAL SLEEP PREDICTION ===
                    No sleep history yet. Use clinical T1D guidelines to advise.

                    """;
        }

        // Pair each bedtime log with the overnight CGM data for that night
        record Night(double bedtime, double morning, boolean hadLow) {}
        List<Night> nights = new ArrayList<>();

        for (BedtimeLog b : history) {
            OvernightCgmService.OvernightSummary overnight =
                    overnightCgmService.getSummaryForDate(userId, b.getLogDate());
            if (overnight.hasCgmData() && overnight.wakeUpGlucose() != null) {
                nights.add(new Night(
                        b.getBedtimeGlucose(),
                        overnight.wakeUpGlucose(),
                        overnight.hadNightLow()
                ));
            }
        }

        if (nights.isEmpty()) {
            return String.format("""
                    === PERSONAL SLEEP PREDICTION ===
                    %d night(s) logged but no overnight CGM data to compare yet.
                    Prediction accuracy improves as CGM syncs each night.

                    """, history.size());
        }

        // Find nights where bedtime BG was close to tonight's
        List<Night> similar = nights.stream()
                .filter(n -> Math.abs(n.bedtime() - currentBedtimeGlucose) <= 2.0)
                .toList();

        List<Night> sample = similar.isEmpty() ? nights : similar;
        String basis = similar.isEmpty()
                ? "All " + sample.size() + " night(s) — not enough nights at BG ~" + currentBedtimeGlucose + " yet"
                : sample.size() + " night(s) with bedtime BG near " + currentBedtimeGlucose + " mmol/L";

        double avgDrop = sample.stream()
                .mapToDouble(n -> n.bedtime() - n.morning())
                .average()
                .orElse(0);

        double lowRate = sample.stream()
                .mapToDouble(n -> n.hadLow() ? 1.0 : 0.0)
                .average()
                .orElse(0);

        double predicted = currentBedtimeGlucose - avgDrop;

        String riskLabel;
        if (lowRate >= 0.50) riskLabel = "HIGH";
        else if (lowRate >= 0.20) riskLabel = "MODERATE";
        else riskLabel = "LOW";

        return String.format("""
                === PERSONAL SLEEP PREDICTION ===
                Sample: %s
                Typical overnight drop: %.1f mmol/L
                Predicted morning glucose: ~%.1f mmol/L
                Night low occurred: %d%% of similar nights → risk = %s
                Total nights tracked: %d (more = better prediction)

                """,
                basis, avgDrop, predicted,
                Math.round(lowRate * 100), riskLabel,
                history.size());
    }
}
