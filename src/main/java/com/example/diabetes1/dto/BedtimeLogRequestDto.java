package com.example.diabetes1.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class BedtimeLogRequestDto {

    @NotNull
    private Long userId;

    @NotNull
    @DecimalMin(value = "1.5", message = "Bedtime glucose must be at least 1.5 mmol/L")
    @DecimalMax(value = "33.3", message = "Bedtime glucose cannot exceed 33.3 mmol/L")
    private Double bedtimeGlucose;

    // If null, auto-computed from the most recent MealLog
    private Integer minutesSinceLastMeal;
    private Double  lastMealCarbs;
    private String  lastMealName;

    private String notes;

    private Boolean hadAlcohol;
}
