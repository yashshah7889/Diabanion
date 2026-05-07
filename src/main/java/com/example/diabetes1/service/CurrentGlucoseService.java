package com.example.diabetes1.service;

import com.example.diabetes1.repository.CgmReadingRepository;
import com.example.diabetes1.repository.GlucoseReadingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Single source of truth for current glucose.
 * CGM live data is preferred; manual readings are the fallback.
 */
@Service
@RequiredArgsConstructor
public class CurrentGlucoseService {

    private final CgmReadingRepository cgmReadingRepository;
    private final GlucoseReadingRepository glucoseReadingRepository;

    public record GlucosePoint(double value, Instant timestamp, String source) {}

    public Optional<GlucosePoint> findLatest(Long userId) {
        Optional<GlucosePoint> cgm = cgmReadingRepository
                .findTopByUserIdOrderByRecordedAtDesc(userId)
                .map(r -> new GlucosePoint(r.getGlucoseMmol(), r.getRecordedAt(), "CGM"));

        Optional<GlucosePoint> manual = glucoseReadingRepository
                .findTopByUserIdOrderByReadingTimeDesc(userId)
                .map(r -> new GlucosePoint(
                        r.getGlucoseValue(),
                        r.getReadingTime().atZone(ZoneId.systemDefault()).toInstant(),
                        "MANUAL"
                ));

        if (cgm.isEmpty()) return manual;
        if (manual.isEmpty()) return cgm;
        // Return whichever is more recent
        return cgm.get().timestamp().isAfter(manual.get().timestamp()) ? cgm : manual;
    }

    /**
     * Returns up to the last N hours of readings, newest first.
     * CGM is preferred (5-min resolution); falls back to manual if no CGM data.
     */
    public List<GlucosePoint> findRecentDescending(Long userId, int hours) {
        Instant since = Instant.now().minusSeconds((long) hours * 3600);
        List<GlucosePoint> cgm = cgmReadingRepository
                .findByUserIdAndRecordedAtAfterOrderByRecordedAtDesc(userId, since)
                .stream()
                .map(r -> new GlucosePoint(r.getGlucoseMmol(), r.getRecordedAt(), "CGM"))
                .collect(Collectors.toList());
        if (!cgm.isEmpty()) return cgm;

        return glucoseReadingRepository
                .findReadingsSince(userId, since.atZone(ZoneId.systemDefault()).toLocalDateTime())
                .stream()
                .map(r -> new GlucosePoint(
                        r.getGlucoseValue(),
                        r.getReadingTime().atZone(ZoneId.systemDefault()).toInstant(),
                        "MANUAL"
                ))
                .collect(Collectors.toList());
    }

    public static String computeStatus(double mmol) {
        if (mmol < 4.0)  return "LOW";
        if (mmol > 10.0) return "HIGH";
        return "NORMAL";
    }
}
