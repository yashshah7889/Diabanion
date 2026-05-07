package com.example.diabetes1.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GlucoseReadingRequestDto {

    @NotNull
    private Long userId;

    @NotNull
    @DecimalMin(value = "1.5", message = "Glucose value must be at least 1.5 mmol/L")
    @DecimalMax(value = "33.3", message = "Glucose value cannot exceed 33.3 mmol/L")
    private Double glucoseValue;

    @NotNull
    private String readingTag;

    // Optional — if null, the service defaults to now().
    // Send ISO-8601 string: "2024-06-15T14:30:00"
    private LocalDateTime readingTime;

    private String notes;
}
