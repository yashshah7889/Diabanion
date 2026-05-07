package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class BedtimeLogResponseDto {

    private Long id;
    private LocalDate logDate;
    private LocalDateTime logTime;

    private Double bedtimeGlucose;
    private Integer minutesSinceLastMeal;
    private Double  lastMealCarbs;
    private String  lastMealName;
    private String  notes;

    // true if meal timing was auto-filled from the MealLog (so the user knows)
    private boolean mealAutoFilled;

    private Boolean hadAlcohol;
}
