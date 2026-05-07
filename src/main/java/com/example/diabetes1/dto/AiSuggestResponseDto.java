package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class AiSuggestResponseDto {

    private String advice;

    private int inputTokensUsed;
    private int outputTokensUsed;

    // Hypo risk score calculated before calling the AI
    private int hypoRiskScore;        // 0-100
    private String hypoRiskLevel;     // LOW | MODERATE | HIGH | VERY_HIGH
    private List<String> hypoRiskFactors;

    // Non-null only when exercise is mentioned in notes AND glucose creates a risk
    private String exerciseAlert;

    // Non-null only when glucose is trending down toward 4.0 mmol/L within 2 hours
    // e.g. "Glucose falling — may reach 4.0 mmol/L in ~38 min based on current trend"
    private String hypoPrediction;
}
