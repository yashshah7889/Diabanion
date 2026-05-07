package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.DailyStatusResponseDto;
import com.example.diabetes1.dto.NightLogRequestDto;
import com.example.diabetes1.dto.NightLogResponseDto;
import com.example.diabetes1.entity.NightLog;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.NightLogRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class NightLogService {

    private final NightLogRepository nightLogRepository;
    private final UserRepository userRepository;

    @Transactional
    public NightLogResponseDto logNight(NightLogRequestDto request) {
        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found: " + request.getUserId()));

        LocalDate today = LocalDate.now();

        // prevent duplicate submissions — one morning check-in per day per user
        if (nightLogRepository.findByUserIdAndLogDate(user.getId(), today).isPresent()) {
            throw new AppException("Night log for today (" + today + ") already submitted.");
        }

        NightLog log = NightLog.builder()
                .user(user)
                .logDate(today)
                .wakeUpGlucose(request.getWakeUpGlucose())
                .hadNightLow(Boolean.TRUE.equals(request.getHadNightLow()))
                .nightLowValue(request.getNightLowValue())
                .numberOfWakeUps(request.getNumberOfWakeUps())
                .hadNightHigh(Boolean.TRUE.equals(request.getHadNightHigh()))
                .nightHighValue(request.getNightHighValue())
                .notes(request.getNotes())
                .build();

        NightLog saved = nightLogRepository.save(log);
        return toResponse(saved);
    }

    public DailyStatusResponseDto getDailyStatus(Long userId) {
        userRepository.findById(userId)
                .orElseThrow(() -> new AppException("User not found: " + userId));

        LocalDate today = LocalDate.now();
        boolean done = nightLogRepository.findByUserIdAndLogDate(userId, today).isPresent();

        String nextStep = done
                ? "Night log done. You're ready to log today's glucose readings, meals, and insulin."
                : "Start your day: log last night's data via POST /night-log before other entries.";

        return DailyStatusResponseDto.builder()
                .today(today)
                .nightLogDone(done)
                .nextStep(nextStep)
                .build();
    }

    public Optional<NightLog> getTodaysLog(Long userId) {
        return nightLogRepository.findByUserIdAndLogDate(userId, LocalDate.now());
    }

    public Optional<NightLog> getLastNightLog(Long userId) {
        return nightLogRepository.findByUserIdAndLogDate(userId, LocalDate.now().minusDays(1));
    }

    private NightLogResponseDto toResponse(NightLog log) {
        return NightLogResponseDto.builder()
                .id(log.getId())
                .logDate(log.getLogDate())
                .wakeUpGlucose(log.getWakeUpGlucose())
                .hadNightLow(log.isHadNightLow())
                .nightLowValue(log.getNightLowValue())
                .numberOfWakeUps(log.getNumberOfWakeUps())
                .hadNightHigh(log.isHadNightHigh())
                .nightHighValue(log.getNightHighValue())
                .notes(log.getNotes())
                .build();
    }
}
