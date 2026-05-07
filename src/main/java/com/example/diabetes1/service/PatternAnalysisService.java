package com.example.diabetes1.service;

import com.example.diabetes1.ai.PatternSummary;
import com.example.diabetes1.entity.CgmReading;
import com.example.diabetes1.entity.MealLog;
import com.example.diabetes1.entity.MealType;
import com.example.diabetes1.repository.CgmReadingRepository;
import com.example.diabetes1.repository.MealLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;

@Service
@RequiredArgsConstructor
public class PatternAnalysisService {

    private final CgmReadingRepository cgmReadingRepository;
    private final MealLogRepository mealLogRepository;
    private final OvernightCgmService overnightCgmService;
    private final CurrentGlucoseService currentGlucoseService;

    private static final int MIN_CGM_READINGS = 10;

    public PatternSummary analyse(Long userId) {

        Instant now            = Instant.now();
        Instant sevenDaysAgo   = now.minus(7, ChronoUnit.DAYS);
        Instant thirtyDaysAgo  = now.minus(30, ChronoUnit.DAYS);
        Instant fourteenDaysAgo = now.minus(14, ChronoUnit.DAYS);

        List<CgmReading> last30Days = cgmReadingRepository
                .findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(userId, thirtyDaysAgo);

        long nightsWithData = overnightCgmService.countNightsWithDataInLastNDays(userId, 30);

        if (last30Days.size() < MIN_CGM_READINGS && nightsWithData < 3) {
            return PatternSummary.builder()
                    .hasEnoughData(false)
                    .recentTrend("Not enough data yet — sync CGM data first")
                    .highestRiskMealType("Not enough data yet")
                    .build();
        }

        List<CgmReading> last7Days = cgmReadingRepository
                .findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(userId, sevenDaysAgo);

        return PatternSummary.builder()
                .hasEnoughData(true)

                // Night data — derived automatically from CGM (10 PM → 7:30 AM window)
                .nightLowsLast30Days(overnightCgmService.countNightLowsInLastNDays(userId, 30))
                .nightHighsLast30Days(overnightCgmService.countNightHighsInLastNDays(userId, 30))
                .averageWakeUpGlucose(overnightCgmService.averageWakeUpGlucoseLastNDays(userId, 30))

                // Daytime data — from CGM
                .lowsLast7Days(
                    cgmReadingRepository.countByUserIdAndGlucoseMmolLessThanAndRecordedAtAfter(userId, 4.0, sevenDaysAgo))
                .highsLast7Days(
                    cgmReadingRepository.countByUserIdAndGlucoseMmolGreaterThanAndRecordedAtAfter(userId, 10.0, sevenDaysAgo))
                .averageGlucoseLast7Days(
                    roundTo1dp(cgmReadingRepository.averageGlucoseSince(userId, sevenDaysAgo)))

                .recentTrend(calculateRecentTrend(userId))
                .morningAvg(cgmAverageForHourRange(last30Days, 6, 12))
                .afternoonAvg(cgmAverageForHourRange(last30Days, 12, 18))
                .eveningAvg(cgmAverageForHourRange(last30Days, 18, 22))
                .highestRiskMealType(findHighestRiskMealType(userId, fourteenDaysAgo))
                .build();
    }

    private Double cgmAverageForHourRange(List<CgmReading> readings, int startHour, int endHour) {
        OptionalDouble avg = readings.stream()
                .filter(r -> {
                    int h = r.getRecordedAt().atZone(ZoneId.systemDefault()).getHour();
                    return startHour < endHour ? (h >= startHour && h < endHour)
                                               : (h >= startHour || h < endHour);
                })
                .mapToDouble(CgmReading::getGlucoseMmol)
                .average();
        return avg.isPresent() ? roundTo1dp(avg.getAsDouble()) : null;
    }

    private String calculateRecentTrend(Long userId) {
        var last5 = currentGlucoseService.findRecentDescending(userId, 1).stream().limit(5).toList();
        if (last5.size() < 3) return "Not enough data";
        double recent = last5.subList(0, 2).stream().mapToDouble(CurrentGlucoseService.GlucosePoint::value).average().orElse(0);
        double older  = last5.subList(2, last5.size()).stream().mapToDouble(CurrentGlucoseService.GlucosePoint::value).average().orElse(0);
        double diff = recent - older;
        if (diff >  0.5) return "RISING";
        if (diff < -0.5) return "FALLING";
        return "STABLE";
    }

    private String findHighestRiskMealType(Long userId, Instant since) {
        LocalDateTime sinceLocal = since.atZone(ZoneId.systemDefault()).toLocalDateTime();
        List<MealLog> meals = mealLogRepository.findByUserIdAndMealTimeAfter(userId, sinceLocal);
        if (meals.isEmpty()) return "Not enough data";

        Map<MealType, int[]> spikeCounts = new EnumMap<>(MealType.class);
        for (MealLog meal : meals) {
            MealType type = meal.getMealType();
            spikeCounts.putIfAbsent(type, new int[]{0, 0});
            spikeCounts.get(type)[0]++;

            Instant windowStart = meal.getMealTime().plusMinutes(30)
                    .atZone(ZoneId.systemDefault()).toInstant();
            Instant windowEnd = meal.getMealTime().plusHours(2)
                    .atZone(ZoneId.systemDefault()).toInstant();

            boolean spiked = cgmReadingRepository
                    .findByUserIdAndRecordedAtBetweenOrderByRecordedAtAsc(userId, windowStart, windowEnd)
                    .stream().anyMatch(r -> r.getGlucoseMmol() > 10.0);
            if (spiked) spikeCounts.get(type)[1]++;
        }

        return spikeCounts.entrySet().stream()
                .filter(e -> e.getValue()[0] > 0)
                .max(Comparator.comparingDouble(e -> (double) e.getValue()[1] / e.getValue()[0]))
                .map(e -> {
                    int[] c = e.getValue();
                    int pct = (int) ((double) c[1] / c[0] * 100);
                    return e.getKey().name() + " (" + pct + "% of meals caused a spike)";
                })
                .orElse("Not enough data");
    }

    private Double roundTo1dp(Double v) {
        return v != null ? Math.round(v * 10.0) / 10.0 : null;
    }
}
