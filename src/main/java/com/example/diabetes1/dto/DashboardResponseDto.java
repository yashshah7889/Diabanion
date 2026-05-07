package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class DashboardResponseDto {

    private LocalDate today;

    // Current glucose
    private Double currentGlucose;
    private String glucoseStatus;      // LOW | NORMAL | HIGH
    private String glucoseTag;         // FASTING | PRE_MEAL | POST_MEAL | etc.
    private Long glucoseMinutesAgo;

    // Last insulin
    private Double insulinUnits;
    private String insulinType;        // RAPID_ACTING | LONG_ACTING
    private Long insulinMinutesAgo;
    private Double iobUnits;           // Insulin on Board (rapid-acting only, linear decay)

    // Last meal
    private String lastMealName;
    private String lastMealType;       // BREAKFAST | LUNCH | DINNER | SNACK
    private Double lastMealCarbs;
    private Long mealMinutesAgo;

    // Hypo risk
    private Integer hypoRiskScore;     // 0-100
    private String hypoRiskLevel;      // LOW | MODERATE | HIGH | VERY_HIGH
    private List<String> hypoRiskFactors;
    private String hypoPrediction;

    // Last night — derived automatically from CGM readings (no manual entry needed)
    private boolean lastNightCgmAvailable;
    private boolean lastNightHadLow;
    private boolean lastNightHadHigh;
    private Double wakeUpGlucose;
}
