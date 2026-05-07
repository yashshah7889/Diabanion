package com.example.diabetes1.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class InsulinDoseRequestDto {

    @NotNull
    private Long userId;

    @NotNull
    @Positive
    private Double units;

    @NotNull
    private String insulinType;

    // Optional — if omitted the service uses LocalDateTime.now()
    private LocalDateTime doseTime;

    private String notes;
}