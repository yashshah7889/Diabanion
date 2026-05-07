package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class GlucoseStatsResponseDto {

    private Integer readingsCount30d;

    // Time in Range (last 30 days) — standard T1D metric
    private Double tirPercent;           // % of readings between 3.9–10.0 mmol/L
    private Double timeLowPercent;       // % of readings below 3.9 mmol/L
    private Double timeHighPercent;      // % of readings above 10.0 mmol/L
    private String tirStatus;            // GOOD (≥70%) | NEEDS_WORK (50–70%) | POOR (<50%)

    // Glucose variability (last 30 days)
    private Double cvPercent;            // coefficient of variation = stdDev / mean × 100
    private String cvStatus;             // STABLE (<36%) | VARIABLE (36–50%) | HIGHLY_VARIABLE (>50%)

    // Estimated HbA1c from 90-day average (ADAG formula)
    private Double avgGlucose90d;        // mmol/L
    private Double estimatedHbA1c;       // % — formula: (avgMmol × 1.59) + 2.59

    private boolean insufficientData;    // true when fewer than 7 readings exist
}
