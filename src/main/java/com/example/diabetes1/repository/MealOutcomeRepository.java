package com.example.diabetes1.repository;

import com.example.diabetes1.entity.MealOutcome;
import com.example.diabetes1.entity.MealType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface MealOutcomeRepository extends JpaRepository<MealOutcome, Long> {

    // find the most recent unresolved suggestion — used to link POST_MEAL glucose to it
    Optional<MealOutcome> findTopByUserIdAndResolvedAtIsNullOrderByRecordedAtDesc(Long userId);

    Optional<MealOutcome> findTopByUserIdAndResolvedAtIsNullAndRecordedAtAfterOrderByRecordedAtDesc(
            Long userId, LocalDateTime since);
    List<MealOutcome> findByUserIdAndResolvedAtIsNullAndRecordedAtAfter(Long userId, LocalDateTime since);

    // last N resolved outcomes for a user — used for context history
    List<MealOutcome> findTop5ByUserIdAndResolvedAtIsNotNullOrderByRecordedAtDesc(Long userId);

    // last N resolved outcomes filtered by meal type — for more relevant context
    List<MealOutcome> findTop3ByUserIdAndMealTypeAndResolvedAtIsNotNullOrderByRecordedAtDesc(
            Long userId, MealType mealType);
}
