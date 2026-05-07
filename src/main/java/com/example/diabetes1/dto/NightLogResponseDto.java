package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class NightLogResponseDto {

    private Long id;
    private LocalDate logDate;
    private Double wakeUpGlucose;
    private boolean hadNightLow;
    private Double nightLowValue;
    private Integer numberOfWakeUps;
    private boolean hadNightHigh;
    private Double nightHighValue;
    private String notes;
}
