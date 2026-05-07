package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "bedtime_logs",
       uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "log_date"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BedtimeLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // one log per calendar night — used for deduplication and joining with next morning's NightLog
    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    @Column(name = "log_time", nullable = false)
    private LocalDateTime logTime;

    // glucose at the moment of logging — the single most important bedtime predictor
    @Column(name = "bedtime_glucose", nullable = false)
    private Double bedtimeGlucose;

    // how long since they last ate (computed from MealLog if not provided manually)
    @Column(name = "minutes_since_last_meal")
    private Integer minutesSinceLastMeal;

    // carbs at last meal — slow-digesting carbs = lower overnight drop
    @Column(name = "last_meal_carbs")
    private Double lastMealCarbs;

    // name of last meal for AI context (e.g. "rice and dal")
    @Column(name = "last_meal_name")
    private String lastMealName;

    private String notes;

    // whether the user consumed alcohol today — suppresses liver glucose release, raising overnight hypo risk
    @Column(name = "had_alcohol")
    private Boolean hadAlcohol;
}
