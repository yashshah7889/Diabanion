package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.BedtimeLogRequestDto;
import com.example.diabetes1.dto.BedtimeLogResponseDto;
import com.example.diabetes1.entity.BedtimeLog;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.BedtimeLogRepository;
import com.example.diabetes1.repository.MealLogRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class BedtimeService {

    private final BedtimeLogRepository bedtimeLogRepository;
    private final MealLogRepository mealLogRepository;
    private final UserRepository userRepository;

    /**
     * Upsert — one bedtime log per user per calendar day.
     * Meal timing and carbs are auto-computed from the most recent MealLog
     * if not explicitly provided in the request.
     */
    @Transactional
    public BedtimeLogResponseDto upsert(BedtimeLogRequestDto request) {
        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found: " + request.getUserId()));

        LocalDate today = LocalDate.now();

        // Find existing or create new
        BedtimeLog log = bedtimeLogRepository.findByUserIdAndLogDate(user.getId(), today)
                .orElse(BedtimeLog.builder().user(user).logDate(today).build());

        log.setLogTime(LocalDateTime.now());
        log.setBedtimeGlucose(request.getBedtimeGlucose());
        log.setNotes(request.getNotes());

        // Apply explicitly provided values
        if (request.getMinutesSinceLastMeal() != null) log.setMinutesSinceLastMeal(request.getMinutesSinceLastMeal());
        if (request.getLastMealCarbs()         != null) log.setLastMealCarbs(request.getLastMealCarbs());
        if (request.getLastMealName()          != null) log.setLastMealName(request.getLastMealName());
        if (request.getHadAlcohol()            != null) log.setHadAlcohol(request.getHadAlcohol());

        // Auto-fill from most recent MealLog when the field is still missing
        boolean autoFilled = false;
        if (log.getMinutesSinceLastMeal() == null || log.getLastMealCarbs() == null) {
            var lastMeal = mealLogRepository.findTopByUserIdOrderByMealTimeDesc(user.getId());
            if (lastMeal.isPresent()) {
                autoFilled = true;
                var meal = lastMeal.get();
                if (log.getMinutesSinceLastMeal() == null) {
                    long mins = ChronoUnit.MINUTES.between(meal.getMealTime(), LocalDateTime.now());
                    log.setMinutesSinceLastMeal((int) mins);
                }
                if (log.getLastMealCarbs() == null && meal.getCarbsGrams() != null) {
                    log.setLastMealCarbs(meal.getCarbsGrams());
                }
                if (log.getLastMealName() == null && meal.getMealName() != null) {
                    log.setLastMealName(meal.getMealName());
                }
            }
        }

        BedtimeLog saved = bedtimeLogRepository.save(log);
        return toDto(saved, autoFilled);
    }

    public Optional<BedtimeLogResponseDto> getLatest(Long userId) {
        return bedtimeLogRepository.findTopByUserIdOrderByLogDateDesc(userId)
                .map(b -> toDto(b, false));
    }

    private BedtimeLogResponseDto toDto(BedtimeLog b, boolean autoFilled) {
        return BedtimeLogResponseDto.builder()
                .id(b.getId())
                .logDate(b.getLogDate())
                .logTime(b.getLogTime())
                .bedtimeGlucose(b.getBedtimeGlucose())
                .minutesSinceLastMeal(b.getMinutesSinceLastMeal())
                .lastMealCarbs(b.getLastMealCarbs())
                .lastMealName(b.getLastMealName())
                .notes(b.getNotes())
                .hadAlcohol(b.getHadAlcohol())
                .mealAutoFilled(autoFilled)
                .build();
    }
}
