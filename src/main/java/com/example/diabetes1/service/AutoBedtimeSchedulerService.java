package com.example.diabetes1.service;

import com.example.diabetes1.dto.AiSuggestRequestDto;
import com.example.diabetes1.dto.AiSuggestResponseDto;
import com.example.diabetes1.dto.BedtimeLogRequestDto;
import com.example.diabetes1.entity.BedtimeAutoAdvice;
import com.example.diabetes1.entity.CgmReading;
import com.example.diabetes1.entity.MealType;
import com.example.diabetes1.repository.BedtimeAutoAdviceRepository;
import com.example.diabetes1.repository.CgmReadingRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
@RequiredArgsConstructor
@Slf4j
public class AutoBedtimeSchedulerService {

    private final UserRepository userRepository;
    private final CgmReadingRepository cgmReadingRepository;
    private final BedtimeService bedtimeService;
    private final AiSuggestionService aiSuggestionService;
    private final BedtimeAutoAdviceRepository adviceRepository;

    // Runs at 10:30 PM Eastern Time every day
    @Scheduled(cron = "0 30 22 * * *", zone = "America/New_York")
    public void generateNightlyAdvice() {
        log.info("Auto bedtime scheduler triggered at 10:30 PM EST");
        userRepository.findAll().forEach(user -> {
            try {
                // Require a CGM reading within the last 30 minutes
                List<CgmReading> recent = cgmReadingRepository
                        .findByUserIdAndRecordedAtAfterOrderByRecordedAtAsc(
                                user.getId(), Instant.now().minusSeconds(1800));
                if (recent.isEmpty()) {
                    log.info("No recent CGM data for user {} — skipping auto bedtime", user.getId());
                    return;
                }

                double latestGlucose = recent.get(recent.size() - 1).getGlucoseMmol();

                BedtimeLogRequestDto btLog = new BedtimeLogRequestDto();
                btLog.setUserId(user.getId());
                btLog.setBedtimeGlucose(latestGlucose);
                btLog.setNotes("Auto-generated at 10:30 PM from CGM reading");
                bedtimeService.upsert(btLog);

                AiSuggestRequestDto aiRequest = new AiSuggestRequestDto();
                aiRequest.setUserId(user.getId());
                aiRequest.setMealContext("BEDTIME");
                aiRequest.setMealType(MealType.DINNER);
                aiRequest.setMealDescription("Automatic bedtime check-in");
                aiRequest.setNotes("Auto-generated at 10:30 PM EST from CGM reading.");
                AiSuggestResponseDto response = aiSuggestionService.suggest(aiRequest);

                adviceRepository.save(BedtimeAutoAdvice.builder()
                        .userId(user.getId())
                        .advice(response.getAdvice())
                        .bedtimeGlucose(latestGlucose)
                        .hypoRiskScore(response.getHypoRiskScore())
                        .hypoRiskLevel(response.getHypoRiskLevel())
                        .generatedAt(Instant.now())
                        .build());

                log.info("Auto bedtime advice saved for user {}, glucose={}", user.getId(), latestGlucose);
            } catch (Exception e) {
                log.error("Auto bedtime advice failed for user {}: {}", user.getId(), e.getMessage());
            }
        });
    }
}
