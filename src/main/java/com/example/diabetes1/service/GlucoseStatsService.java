package com.example.diabetes1.service;

import com.example.diabetes1.dto.GlucoseStatsResponseDto;
import com.example.diabetes1.entity.CgmReading;
import com.example.diabetes1.entity.GlucoseReading;
import com.example.diabetes1.repository.CgmReadingRepository;
import com.example.diabetes1.repository.GlucoseReadingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class GlucoseStatsService {

    private final GlucoseReadingRepository glucoseReadingRepository;
    private final CgmReadingRepository cgmReadingRepository;

    public GlucoseStatsResponseDto computeStats(Long userId) {
        LocalDateTime since30dLocal = LocalDateTime.now().minusDays(30);
        LocalDateTime since90dLocal = LocalDateTime.now().minusDays(90);
        Instant since30dInstant = Instant.now().minus(30, ChronoUnit.DAYS);
        Instant since90dInstant = Instant.now().minus(90, ChronoUnit.DAYS);

        List<Double> manual30d = glucoseReadingRepository.findReadingsSince(userId, since30dLocal)
                .stream()
                .map(GlucoseReading::getGlucoseValue)
                .filter(v -> v != null)
                .collect(Collectors.toList());

        List<Double> cgm30d = cgmReadingRepository
                .findByUserIdAndRecordedAtAfterOrderByRecordedAtDesc(userId, since30dInstant)
                .stream()
                .map(CgmReading::getGlucoseMmol)
                .collect(Collectors.toList());

        List<Double> all30d = new ArrayList<>(manual30d);
        all30d.addAll(cgm30d);

        if (all30d.size() < 7) {
            return GlucoseStatsResponseDto.builder()
                    .readingsCount30d(all30d.size())
                    .insufficientData(true)
                    .build();
        }

        int total = all30d.size();

        long inRange = all30d.stream().filter(v -> v >= 3.9 && v <= 10.0).count();
        long low     = all30d.stream().filter(v -> v < 3.9).count();
        long high    = all30d.stream().filter(v -> v > 10.0).count();

        double tirPct  = round1dp(inRange * 100.0 / total);
        double lowPct  = round1dp(low     * 100.0 / total);
        double highPct = round1dp(high    * 100.0 / total);
        String tirStatus = tirPct >= 70 ? "GOOD" : tirPct >= 50 ? "NEEDS_WORK" : "POOR";

        double mean = all30d.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        double variance = all30d.stream()
                .mapToDouble(v -> Math.pow(v - mean, 2))
                .average().orElse(0);
        double stdDev = Math.sqrt(variance);
        double cv = mean > 0 ? round1dp(stdDev / mean * 100) : 0;
        String cvStatus = cv < 36 ? "STABLE" : cv < 50 ? "VARIABLE" : "HIGHLY_VARIABLE";

        // 90-day combined average for estimated HbA1c
        List<Double> manual90d = glucoseReadingRepository.findReadingsSince(userId, since90dLocal)
                .stream()
                .map(GlucoseReading::getGlucoseValue)
                .filter(v -> v != null)
                .collect(Collectors.toList());

        List<Double> cgm90d = cgmReadingRepository
                .findByUserIdAndRecordedAtAfterOrderByRecordedAtDesc(userId, since90dInstant)
                .stream()
                .map(CgmReading::getGlucoseMmol)
                .collect(Collectors.toList());

        List<Double> all90d = new ArrayList<>(manual90d);
        all90d.addAll(cgm90d);

        Double avg90d = all90d.isEmpty() ? null
                : all90d.stream().mapToDouble(Double::doubleValue).average().orElse(0);
        Double estimatedHbA1c = null;
        if (avg90d != null) {
            estimatedHbA1c = round1dp((avg90d * 1.59) + 2.59);
        }

        return GlucoseStatsResponseDto.builder()
                .readingsCount30d(total)
                .tirPercent(tirPct)
                .timeLowPercent(lowPct)
                .timeHighPercent(highPct)
                .tirStatus(tirStatus)
                .cvPercent(cv)
                .cvStatus(cvStatus)
                .avgGlucose90d(avg90d != null ? round1dp(avg90d) : null)
                .estimatedHbA1c(estimatedHbA1c)
                .insufficientData(false)
                .build();
    }

    private double round1dp(double v) {
        return Math.round(v * 10.0) / 10.0;
    }
}
