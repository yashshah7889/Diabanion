package com.example.diabetes1.dto;

import com.example.diabetes1.entity.ExerciseType;
import com.example.diabetes1.entity.IntensityLevel;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@Builder
public class ExerciseLogResponseDto {

    private Long id;
    private ExerciseType exerciseType;
    private IntensityLevel intensityLevel;
    private Integer durationMinutes;
    private LocalDateTime loggedAt;
    private String notes;

    // How many points this exercise adds to the hypo risk score (0–25)
    private int hypoRiskContribution;

    // Clinical warning about overnight delayed hypoglycemia — null if no risk
    private String delayedHypoWarning;

    // Minutes since the exercise was logged — used by frontend formatAgo()
    private long minutesAgo;
}
