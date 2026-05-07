package com.example.diabetes1.repository;

import com.example.diabetes1.entity.MealType;
import com.example.diabetes1.entity.UserFoodPreference;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface FoodPreferenceRepository extends JpaRepository<UserFoodPreference, Long> {

    // all meal preferences for a user — used to populate the full preferences section
    List<UserFoodPreference> findByUserId(Long userId);

    // single preference for a specific meal slot — used for upsert logic
    Optional<UserFoodPreference> findByUserIdAndMealType(Long userId, MealType mealType);
}
