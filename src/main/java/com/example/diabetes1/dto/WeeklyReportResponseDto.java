package com.example.diabetes1.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;

@Data
@Builder
public class WeeklyReportResponseDto {

    // ── Report header ─────────────────────────────────────────────────────────
    private String patientName;
    private LocalDate reportFrom;
    private LocalDate reportTo;
    private LocalDate generatedOn;

    // ── Glucose (manual + CGM combined, 7 days) ───────────────────────────────
    private boolean insufficientGlucoseData;
    private Integer totalReadings;
    private Double avgGlucose;
    private Double tirPercent;        // 3.9–10.0 mmol/L
    private Double timeBelowPercent;  // <3.9
    private Double timeAbovePercent;  // >10.0
    private Double cvPercent;
    private String cvStatus;          // STABLE / VARIABLE / HIGHLY_VARIABLE
    private Double lowestGlucose;
    private Double highestGlucose;
    private Integer hypoEvents;       // readings <3.9
    private Integer hyperEvents;      // readings >10.0

    // ── Overnight / night logs (7 days) ──────────────────────────────────────
    private Integer nightLogDaysSubmitted;  // morning check-ins completed out of 7
    private Integer nightLowDays;           // nights reporting a low
    private Integer nightHighDays;          // nights reporting a high
    private Double avgWakeUpGlucose;

    // ── Insulin (7 days) ─────────────────────────────────────────────────────
    private Integer totalInsulinDoses;
    private Double avgDailyRapidUnits;
    private Double avgDailyLongUnits;

    // ── Meals (7 days) ───────────────────────────────────────────────────────
    private Integer totalMealsLogged;
    private Double avgCarbsPerMeal;
    private String mostLoggedMealType;

    // ── Exercise (7 days) ────────────────────────────────────────────────────
    private Integer exerciseSessions;
    private Integer totalExerciseMinutes;
    private String exerciseSummary;    // e.g. "2 aerobic, 1 anaerobic"

    // ── Ketones (7 days) ─────────────────────────────────────────────────────
    private Integer ketoneReadings;
    private Double highestKetone;
    private String highestKetoneLevel; // NORMAL / SLIGHTLY_ELEVATED / ELEVATED / DKA_RISK

    // ── AI narrative for doctor ───────────────────────────────────────────────
    private String aiNarrative;
}
