package com.example.diabetes1.service;

import com.example.diabetes1.entity.CgmReading;
import com.example.diabetes1.repository.CgmReadingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.*;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Derives all overnight glucose statistics directly from CGM readings.
 *
 * Overnight window: 10:00 PM → 7:30 AM (local timezone).
 * This replaces the manual NightLog morning check-in entirely — the CGM
 * already has the data and human recall is less reliable than sensor data.
 *
 * "Wake-up glucose" = the last CGM reading recorded before 7:30 AM —
 * the reading closest to when the user actually wakes up.
 */
@Service
@RequiredArgsConstructor
public class OvernightCgmService {

    private static final LocalTime NIGHT_START    = LocalTime.of(22, 0);
    private static final LocalTime NIGHT_END      = LocalTime.of(7, 30);
    private static final double    HYPO_THRESHOLD = 4.0;   // mmol/L
    private static final double    HYPER_THRESHOLD = 9.5;  // mmol/L

    private final CgmReadingRepository cgmReadingRepository;

    public record OvernightSummary(
        Double  wakeUpGlucose,   // last CGM reading in the 10 PM–7:30 AM window
        boolean hadNightLow,     // any reading < 4.0 mmol/L
        Double  nightLowValue,   // minimum reading (only set if hadNightLow)
        boolean hadNightHigh,    // any reading > 9.5 mmol/L
        Double  nightHighValue,  // maximum reading (only set if hadNightHigh)
        int     readingCount,
        boolean hasCgmData       // false = no CGM readings found for this window
    ) {}

    /** Last night: 10 PM yesterday → 7:30 AM today */
    public OvernightSummary getLastNightSummary(Long userId) {
        return getSummaryForDate(userId, LocalDate.now().minusDays(1));
    }

    /**
     * Overnight summary for a specific night, identified by its START date.
     * bedtimeDate 22:00 → (bedtimeDate + 1) 07:30.
     */
    public OvernightSummary getSummaryForDate(Long userId, LocalDate bedtimeDate) {
        ZoneId zone = ZoneId.systemDefault();
        Instant start = bedtimeDate.atTime(NIGHT_START).atZone(zone).toInstant();
        Instant end   = bedtimeDate.plusDays(1).atTime(NIGHT_END).atZone(zone).toInstant();

        List<Double> values = cgmReadingRepository
                .findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(userId, start, end)
                .stream().map(CgmReading::getGlucoseMmol).collect(Collectors.toList());

        return computeSummary(values);
    }

    /** Count nights with any CGM reading < 4.0 mmol/L in the overnight window, last N days. */
    public long countNightLowsInLastNDays(Long userId, int days) {
        return batchSummaries(userId, days).stream()
                .filter(s -> s.hasCgmData() && s.hadNightLow()).count();
    }

    /** Count nights with any CGM reading > 9.5 mmol/L in the overnight window, last N days. */
    public long countNightHighsInLastNDays(Long userId, int days) {
        return batchSummaries(userId, days).stream()
                .filter(s -> s.hasCgmData() && s.hadNightHigh()).count();
    }

    /** Average wake-up glucose (last CGM reading in the morning window) over the last N days. */
    public Double averageWakeUpGlucoseLastNDays(Long userId, int days) {
        OptionalDouble avg = batchSummaries(userId, days).stream()
                .filter(s -> s.hasCgmData() && s.wakeUpGlucose() != null)
                .mapToDouble(OvernightSummary::wakeUpGlucose)
                .average();
        return avg.isPresent() ? round1dp(avg.getAsDouble()) : null;
    }

    /** Count how many of the last N nights had at least one CGM reading. */
    public long countNightsWithDataInLastNDays(Long userId, int days) {
        return batchSummaries(userId, days).stream().filter(OvernightSummary::hasCgmData).count();
    }

    // ── Private ───────────────────────────────────────────────────────────────

    /**
     * Fetches all overnight readings for the last N nights in ONE database query,
     * then partitions them into per-night summaries in memory.
     * This avoids N round-trips for historical queries (e.g. 30-day pattern analysis).
     */
    private List<OvernightSummary> batchSummaries(Long userId, int days) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now();

        Instant windowStart = today.minusDays(days).atTime(NIGHT_START).atZone(zone).toInstant();
        Instant windowEnd   = today.atTime(NIGHT_END).atZone(zone).toInstant();

        List<CgmReading> all = cgmReadingRepository
                .findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(userId, windowStart, windowEnd);

        List<OvernightSummary> result = new ArrayList<>();
        for (int i = 1; i <= days; i++) {
            LocalDate nightDate = today.minusDays(i);
            Instant ns = nightDate.atTime(NIGHT_START).atZone(zone).toInstant();
            Instant ne = nightDate.plusDays(1).atTime(NIGHT_END).atZone(zone).toInstant();

            List<Double> values = all.stream()
                    .filter(r -> !r.getRecordedAt().isBefore(ns) && !r.getRecordedAt().isAfter(ne))
                    .map(CgmReading::getGlucoseMmol)
                    .collect(Collectors.toList());

            result.add(computeSummary(values));
        }
        return result;
    }

    private static OvernightSummary computeSummary(List<Double> values) {
        if (values.isEmpty()) {
            return new OvernightSummary(null, false, null, false, null, 0, false);
        }
        DoubleSummaryStatistics stats = values.stream().mapToDouble(Double::doubleValue).summaryStatistics();
        double min    = stats.getMin();
        double max    = stats.getMax();
        double wakeUp = values.get(values.size() - 1); // last reading = closest to morning

        return new OvernightSummary(
                round1dp(wakeUp),
                min < HYPO_THRESHOLD,
                min < HYPO_THRESHOLD ? round1dp(min) : null,
                max > HYPER_THRESHOLD,
                max > HYPER_THRESHOLD ? round1dp(max) : null,
                values.size(),
                true
        );
    }

    private static double round1dp(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
