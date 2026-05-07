package com.example.diabetes1.repository;

import com.example.diabetes1.entity.MealLog;
import com.example.diabetes1.entity.MealType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MealLogRepository extends JpaRepository<MealLog, Long> {

    Optional<MealLog> findByMealName(String mealName);

    // most recent meal for a user — used to auto-compute bedtime meal timing
    Optional<MealLog> findTopByUserIdOrderByMealTimeDesc(Long userId);

    // all meals for a user after a given time — used for pattern analysis
    List<MealLog> findByUserIdAndMealTimeAfter(Long userId, LocalDateTime since);

    // most recent meal of a specific type logged after a given time — used to check if meal was already logged today
    Optional<MealLog> findTopByUserIdAndMealTypeAndMealTimeAfterOrderByMealTimeDesc(Long userId, MealType mealType, LocalDateTime since);
}
