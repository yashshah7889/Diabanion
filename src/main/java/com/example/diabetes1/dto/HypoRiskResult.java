package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

@Data
@AllArgsConstructor
public class HypoRiskResult {
    private int score;
    private String level;             // LOW | MODERATE | HIGH | VERY_HIGH
    private List<String> factors;     // human-readable contributing factors
    private Double currentGlucose;   // latest reading in mmol/L (null if none)
    // non-null only when glucose is falling fast enough to reach 4.0 within 2 hours
    // e.g. "Glucose falling — may reach 4.0 mmol/L in ~38 min based on current trend"
    private String hypoPrediction;
}
