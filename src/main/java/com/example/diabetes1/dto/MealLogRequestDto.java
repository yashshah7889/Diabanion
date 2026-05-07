package com.example.diabetes1.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class MealLogRequestDto {

    @NotNull
    private Long userId;

    @NotBlank
    private String mealName;

    @NotNull
    private String mealType;

    // Optional — if omitted the service uses LocalDateTime.now()
    private LocalDateTime mealTime;

    // optional — user may not know exact values, that's fine
    @PositiveOrZero
    private Double carbsGrams;

    @PositiveOrZero
    private Double proteinGrams;

    private String notes;
}
