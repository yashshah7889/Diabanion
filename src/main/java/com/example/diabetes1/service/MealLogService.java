package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.MealLogRequestDto;
import com.example.diabetes1.dto.MealLogResponseDto;
import com.example.diabetes1.entity.MealLog;
import com.example.diabetes1.entity.MealType;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.MealLogRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MealLogService {

    private final UserRepository userRepository;
    private final MealLogRepository mealLogRepository;

    @Transactional
    public MealLogResponseDto create(MealLogRequestDto request) {

        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found"));

        MealType mealType = MealType.valueOf(request.getMealType());

        LocalDateTime mealTime = request.getMealTime() != null
                ? request.getMealTime()
                : LocalDateTime.now();

        MealLog entity = MealLog.builder()
                .mealName(request.getMealName())
                .mealType(mealType)
                .mealTime(mealTime)
                .carbsGrams(request.getCarbsGrams())
                .proteinGrams(request.getProteinGrams())
                .notes(request.getNotes())
                .user(user)
                .build();

        MealLog saved = mealLogRepository.save(entity);

        return new MealLogResponseDto(
                saved.getId(),
                saved.getMealName(),
                saved.getMealTime(),
                saved.getMealType(),
                saved.getCarbsGrams(),
                saved.getProteinGrams(),
                saved.getNotes()
        );
    }

    public Optional<MealLogResponseDto> getTodayMeal(Long userId, String mealType) {
        MealType type = MealType.valueOf(mealType.toUpperCase());
        LocalDateTime startOfDay = LocalDate.now().atStartOfDay();
        return mealLogRepository
                .findTopByUserIdAndMealTypeAndMealTimeAfterOrderByMealTimeDesc(userId, type, startOfDay)
                .map(m -> new MealLogResponseDto(
                        m.getId(), m.getMealName(), m.getMealTime(),
                        m.getMealType(), m.getCarbsGrams(), m.getProteinGrams(), m.getNotes()));
    }
}
