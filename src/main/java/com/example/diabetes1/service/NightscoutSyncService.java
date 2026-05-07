package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.CgmHourlyStatsDto;
import com.example.diabetes1.dto.CgmSyncResponseDto;
import com.example.diabetes1.dto.NightscoutEntryDto;
import com.example.diabetes1.entity.CgmReading;
import com.example.diabetes1.repository.CgmReadingRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.TextStyle;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class NightscoutSyncService {

    private static final double MG_DL_TO_MMOL = 18.0182;

    @Value("${nightscout.url}")
    private String nightscoutUrl;

    @Value("${nightscout.api-token}")
    private String nightscoutToken;

    private final CgmReadingRepository cgmReadingRepository;
    private final UserRepository userRepository;
    private final MealOutcomeService mealOutcomeService;

    public CgmSyncResponseDto syncAndGetHourly(Long userId) {
        userRepository.findById(userId)
                .orElseThrow(() -> new AppException("User not found: " + userId));

        List<NightscoutEntryDto> entries = fetchEntries(288);

        int saved = 0;
        for (NightscoutEntryDto entry : entries) {
            if (entry.getSgv() <= 0) continue;
            Instant ts = Instant.ofEpochMilli(entry.getDate());
            if (cgmReadingRepository.findByUserIdAndRecordedAt(userId, ts).isEmpty()) {
                cgmReadingRepository.save(CgmReading.builder()
                        .userId(userId)
                        .glucoseMmol(Math.round((entry.getSgv() / MG_DL_TO_MMOL) * 10.0) / 10.0)
                        .direction(entry.getDirection())
                        .recordedAt(ts)
                        .build());
                saved++;
            }
        }

        if (saved > 0) {
            mealOutcomeService.resolveFromCgm(userId);
        }

        Instant since = Instant.now().minusSeconds(86400);
        List<CgmReading> last24h = cgmReadingRepository
                .findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(userId, since);

        return CgmSyncResponseDto.builder()
                .newReadingsSaved(saved)
                .totalReadingsLast24h(last24h.size())
                .hourly(computeHourly(last24h))
                .build();
    }

    private List<NightscoutEntryDto> fetchEntries(int count) {
        RestClient client = RestClient.create(nightscoutUrl);
        List<NightscoutEntryDto> result = client.get()
                .uri("/api/v1/entries.json?count=" + count + "&token=" + nightscoutToken)
                .retrieve()
                .body(new ParameterizedTypeReference<>() {});
        return result != null ? result : List.of();
    }

    private static final ZoneId EST = ZoneId.of("America/New_York");

    private List<CgmHourlyStatsDto> computeHourly(List<CgmReading> readings) {
        // Sort key "2026-05-01T14" sorts chronologically as a string
        Map<String, List<Double>> byKey  = new TreeMap<>();
        Map<String, String>       labels = new LinkedHashMap<>();

        for (CgmReading r : readings) {
            ZonedDateTime zdt  = r.getRecordedAt().atZone(EST);
            String sortKey     = String.format("%s T%02d", zdt.toLocalDate(), zdt.getHour());
            String monthDay    = zdt.getMonth().getDisplayName(TextStyle.SHORT, Locale.ENGLISH)
                                 + " " + String.format("%02d", zdt.getDayOfMonth());
            String label       = monthDay + " · " + String.format("%02d", zdt.getHour()) + ":00 EST";
            byKey.computeIfAbsent(sortKey, k -> new ArrayList<>()).add(r.getGlucoseMmol());
            labels.putIfAbsent(sortKey, label);
        }

        return byKey.entrySet().stream().map(e -> {
            List<Double> vals = e.getValue();
            double min = vals.stream().mapToDouble(Double::doubleValue).min().orElse(0);
            double max = vals.stream().mapToDouble(Double::doubleValue).max().orElse(0);
            double avg = vals.stream().mapToDouble(Double::doubleValue).average().orElse(0);
            return CgmHourlyStatsDto.builder()
                    .label(labels.get(e.getKey()))
                    .lowMmol(Math.round(min * 10.0) / 10.0)
                    .highMmol(Math.round(max * 10.0) / 10.0)
                    .avgMmol(Math.round(avg * 10.0) / 10.0)
                    .count(vals.size())
                    .build();
        }).collect(Collectors.toList());
    }
}
