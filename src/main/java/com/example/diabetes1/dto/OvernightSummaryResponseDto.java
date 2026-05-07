package com.example.diabetes1.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;

@Data
@Builder
public class OvernightSummaryResponseDto {
    private LocalDate nightDate;
    private String windowDescription;
    private boolean hasCgmData;
    private int readingCount;
    private Double wakeUpGlucose;
    private boolean hadNightLow;
    private Double nightLowValue;
    private boolean hadNightHigh;
    private Double nightHighValue;
}
