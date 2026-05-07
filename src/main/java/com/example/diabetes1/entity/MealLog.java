package com.example.diabetes1.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "meal_logs")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MealLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String mealName;

    private LocalDateTime mealTime;

    @Enumerated(EnumType.STRING)
    private MealType mealType;

    // actual carbohydrates consumed in grams — the core number for glucose management
    @PositiveOrZero
    private Double carbsGrams;

    // protein consumed in grams — important for muscle maintenance and satiety
    @PositiveOrZero
    private Double proteinGrams;

    private String notes;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;
}
