package com.example.diabetes1.entity;

import jakarta.persistence.*;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.*;

import java.time.LocalDate;

@Entity
@Table(
    name = "night_logs",
    uniqueConstraints = @UniqueConstraint(
        columnNames = {"user_id", "log_date"},
        name = "uq_night_log_user_date"
    )
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class NightLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // the calendar date this morning entry is logged — one per user per day
    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    // glucose reading immediately on waking — most reliable overnight indicator
    @Positive
    @Column(nullable = false)
    private Double wakeUpGlucose;

    // did glucose go LOW (< 4 mmol/L) at any point overnight?
    @Column(nullable = false)
    private boolean hadNightLow;

    // approximate lowest glucose reading overnight — from CGM or memory check
    // only meaningful when hadNightLow = true, but stored if provided
    @Positive
    private Double nightLowValue;

    // how many times the user woke up or checked glucose during the night
    @PositiveOrZero
    private Integer numberOfWakeUps;

    // did glucose go HIGH (> 9.5 mmol/L) at any point overnight?
    @Column(nullable = false)
    private boolean hadNightHigh;

    // approximate highest glucose reading overnight
    @Positive
    private Double nightHighValue;

    private String notes;
}
