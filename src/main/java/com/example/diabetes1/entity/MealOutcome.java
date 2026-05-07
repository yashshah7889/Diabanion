package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Records the result of each AI pre-meal suggestion.
 * Created when a PRE_MEAL AI call is made (stores what the AI suggested).
 * Resolved when a POST_MEAL glucose reading is logged (stores actual outcome).
 * Used to feed "last time you had this, your glucose went to X" into future AI context.
 */
@Entity
@Table(name = "meal_outcomes")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MealOutcome {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // what the user said they planned to eat (from mealDescription in the AI request)
    @Column(name = "meal_description", length = 500)
    private String mealDescription;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_type")
    private MealType mealType;

    // carb target extracted from the AI response ("CARB TARGET: 45g" → 45.0)
    @Column(name = "ai_suggested_carbs")
    private Double aiSuggestedCarbs;

    // glucose logged as POST_MEAL within 1-3h after this suggestion — null until resolved
    @Column(name = "post_meal_glucose")
    private Double postMealGlucose;

    // how the outcome compared to the user's personal target — null until resolved
    // values: BELOW_TARGET | ON_TARGET | ABOVE_TARGET
    @Column(name = "outcome_vs_target", length = 20)
    private String outcomeVsTarget;

    // when the PRE_MEAL advice was given
    @Column(name = "recorded_at", nullable = false)
    private LocalDateTime recordedAt;

    // when the post-meal glucose was logged — null until resolved
    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;
}
