package com.example.diabetes1.dto;

import com.example.diabetes1.entity.ExerciseType;
import com.example.diabetes1.entity.IntensityLevel;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ExerciseLogRequestDto {

    @NotNull
    private Long userId;

    @NotNull
    private ExerciseType exerciseType;

    @NotNull
    private IntensityLevel intensityLevel;

    @NotNull
    @Min(1)
    @Max(480)
    private Integer durationMinutes;

    private LocalDateTime loggedAt;

    private String notes;
}
