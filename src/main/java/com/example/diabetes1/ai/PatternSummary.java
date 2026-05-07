package com.example.diabetes1.ai;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class PatternSummary {

    // ── Night patterns — sourced from NightLog morning check-ins ──────────────
    // how many nights had a LOW in the last 30 days (from actual user reports)
    private long nightLowsLast30Days;

    // how many nights had a HIGH in the last 30 days
    private long nightHighsLast30Days;

    // average wake-up glucose across the last 30 morning logs (mmol/L)
    private Double averageWakeUpGlucose;

    // ── Daytime patterns — sourced from live glucose readings ─────────────────
    // hypo and hyper counts for the last 7 days
    private long lowsLast7Days;
    private long highsLast7Days;

    // overall average glucose across the last 7 days
    private Double averageGlucoseLast7Days;

    // direction of the last 5 readings: RISING, FALLING, or STABLE
    private String recentTrend;

    // average glucose by time of day from daytime readings
    private Double morningAvg;    // 06:00–12:00
    private Double afternoonAvg;  // 12:00–18:00
    private Double eveningAvg;    // 18:00–22:00

    // meal type that most often preceded a HIGH reading within 2 hours
    private String highestRiskMealType;

    // true if there is enough history to make meaningful observations
    private boolean hasEnoughData;
}
