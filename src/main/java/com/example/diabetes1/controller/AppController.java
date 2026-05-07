package com.example.diabetes1.controller;

import com.example.diabetes1.dto.*;
import com.example.diabetes1.service.*;
import com.example.diabetes1.repository.BedtimeAutoAdviceRepository;

import java.util.List;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
public class AppController {

    private final GlucoseReadingService glucoseReadingService;
    private final InsulinDoseService insulinDoseService;
    private final MealLogService mealLogService;
    private final UserService userService;
    private final AiSuggestionService aiSuggestionService;
    private final FoodPreferenceService foodPreferenceService;
    private final BedtimeService bedtimeService;
    private final DashboardService dashboardService;
    private final NightscoutSyncService nightscoutSyncService;
    private final BedtimeAutoAdviceRepository bedtimeAutoAdviceRepository;
    private final CurrentGlucoseService currentGlucoseService;
    private final GlucoseStatsService glucoseStatsService;
    private final KetoneLogService ketoneLogService;
    private final ExerciseLogService exerciseLogService;
    private final WeeklyReportService weeklyReportService;
    private final OvernightCgmService overnightCgmService;

    @GetMapping("/app")
    public String appHome() {
        return "Diabetes AI Agent — API is running.";
    }

    // ── Dashboard ────────────────────────────────────────────────────────────

    @GetMapping("/dashboard/{userId}")
    public ResponseEntity<DashboardResponseDto> dashboard(@PathVariable Long userId) {
        return ResponseEntity.ok(dashboardService.getDashboard(userId));
    }

    // ── User ─────────────────────────────────────────────────────────────────

    @PostMapping("/users")
    public ResponseEntity<UserResponseDto> createUser(@Valid @RequestBody UserRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.create(request));
    }

    @GetMapping("/users/{id}")
    public ResponseEntity<UserResponseDto> getUser(@PathVariable Long id) {
        return ResponseEntity.ok(userService.getById(id));
    }

    // ── Food Preferences ─────────────────────────────────────────────────────

    /**
     * Set or update food preferences for a specific meal type.
     * Can be called at any time — not just at account creation.
     * Calling again for the same meal type overwrites the previous preference.
     */
    @PostMapping("/users/{userId}/food-preferences")
    public ResponseEntity<FoodPreferenceResponseDto> upsertFoodPreference(
            @PathVariable Long userId,
            @Valid @RequestBody FoodPreferenceRequestDto request) {
        return ResponseEntity.ok(foodPreferenceService.upsert(userId, request));
    }

    @GetMapping("/users/{userId}/food-preferences")
    public ResponseEntity<List<FoodPreferenceResponseDto>> getFoodPreferences(@PathVariable Long userId) {
        return ResponseEntity.ok(foodPreferenceService.getAllForUser(userId));
    }

    // ── Overnight CGM Summary ─────────────────────────────────────────────────

    @GetMapping("/overnight-summary/{userId}")
    public ResponseEntity<OvernightSummaryResponseDto> overnightSummary(@PathVariable Long userId) {
        OvernightCgmService.OvernightSummary s = overnightCgmService.getLastNightSummary(userId);
        OvernightSummaryResponseDto dto = OvernightSummaryResponseDto.builder()
                .nightDate(java.time.LocalDate.now().minusDays(1))
                .windowDescription("10:00 PM → 7:30 AM")
                .hasCgmData(s.hasCgmData())
                .readingCount(s.readingCount())
                .wakeUpGlucose(s.wakeUpGlucose())
                .hadNightLow(s.hadNightLow())
                .nightLowValue(s.nightLowValue())
                .hadNightHigh(s.hadNightHigh())
                .nightHighValue(s.nightHighValue())
                .build();
        return ResponseEntity.ok(dto);
    }

    // ── Glucose Readings ─────────────────────────────────────────────────────

    @PostMapping("/glucose-readings")
    public ResponseEntity<GlucoseReadingResponseDto> glucoseCreate(@Valid @RequestBody GlucoseReadingRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(glucoseReadingService.create(request));
    }

    @GetMapping("/glucose-readings/latest/{userId}")
    public ResponseEntity<GlucoseReadingResponseDto> latestGlucose(@PathVariable Long userId) {
        return glucoseReadingService.getLatest(userId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    // ── Insulin Doses ────────────────────────────────────────────────────────

    @PostMapping("/insulin-doses")
    public ResponseEntity<InsulinDoseResponseDto> insulinCreate(@Valid @RequestBody InsulinDoseRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(insulinDoseService.create(request));
    }

    // ── Meal Logs ────────────────────────────────────────────────────────────

    @PostMapping("/meals")
    public ResponseEntity<MealLogResponseDto> mealCreate(@Valid @RequestBody MealLogRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(mealLogService.create(request));
    }

    @GetMapping("/meals/today/{userId}/{mealType}")
    public ResponseEntity<MealLogResponseDto> todayMeal(@PathVariable Long userId, @PathVariable String mealType) {
        return mealLogService.getTodayMeal(userId, mealType)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // ── AI Suggestion ─────────────────────────────────────────────────────────

    @PostMapping("/ai-suggest")
    public ResponseEntity<AiSuggestResponseDto> aiSuggest(@Valid @RequestBody AiSuggestRequestDto request) {
        return ResponseEntity.ok(aiSuggestionService.suggest(request));
    }

    // ── Glucose Stats (TIR, HbA1c, CV%) ─────────────────────────────────────

    @GetMapping("/stats/{userId}")
    public ResponseEntity<GlucoseStatsResponseDto> glucoseStats(@PathVariable Long userId) {
        return ResponseEntity.ok(glucoseStatsService.computeStats(userId));
    }

    // ── Ketone Readings ───────────────────────────────────────────────────────

    @PostMapping("/ketones")
    public ResponseEntity<KetoneLogResponseDto> logKetone(@Valid @RequestBody KetoneLogRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(ketoneLogService.log(request));
    }

    @GetMapping("/ketones/latest/{userId}")
    public ResponseEntity<KetoneLogResponseDto> latestKetone(@PathVariable Long userId) {
        return ketoneLogService.getLatest(userId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // ── Exercise Log ─────────────────────────────────────────────────────────

    @PostMapping("/exercise-log")
    public ResponseEntity<ExerciseLogResponseDto> logExercise(@Valid @RequestBody ExerciseLogRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(exerciseLogService.log(request));
    }

    @GetMapping("/exercise-log/latest/{userId}")
    public ResponseEntity<ExerciseLogResponseDto> latestExercise(@PathVariable Long userId) {
        return exerciseLogService.getLatest(userId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    // ── Weekly Doctor Report ──────────────────────────────────────────────────

    @GetMapping("/report/weekly/{userId}")
    public ResponseEntity<WeeklyReportResponseDto> weeklyReport(@PathVariable Long userId) {
        return ResponseEntity.ok(weeklyReportService.generate(userId));
    }

    // ── CGM / Nightscout ─────────────────────────────────────────────────────

    @GetMapping("/cgm/sync/{userId}")
    public ResponseEntity<CgmSyncResponseDto> cgmSync(@PathVariable Long userId) {
        return ResponseEntity.ok(nightscoutSyncService.syncAndGetHourly(userId));
    }

    @GetMapping("/cgm/latest/{userId}")
    public ResponseEntity<Double> cgmLatest(@PathVariable Long userId) {
        return currentGlucoseService.findLatest(userId)
                .map(p -> ResponseEntity.ok(p.value()))
                .orElse(ResponseEntity.noContent().build());
    }

    // ── Auto Bedtime Advice ───────────────────────────────────────────────────

    @GetMapping("/auto-bedtime/latest/{userId}")
    public ResponseEntity<BedtimeAutoAdviceDto> latestAutoAdvice(@PathVariable Long userId) {
        return bedtimeAutoAdviceRepository.findTopByUserIdOrderByGeneratedAtDesc(userId)
                .map(a -> BedtimeAutoAdviceDto.builder()
                        .advice(a.getAdvice())
                        .bedtimeGlucose(a.getBedtimeGlucose())
                        .hypoRiskScore(a.getHypoRiskScore())
                        .hypoRiskLevel(a.getHypoRiskLevel())
                        .generatedAt(a.getGeneratedAt())
                        .build())
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    // ── Bedtime Logs ─────────────────────────────────────────────────────────

    @PostMapping("/bedtime-log")
    public ResponseEntity<BedtimeLogResponseDto> bedtimeLog(@Valid @RequestBody BedtimeLogRequestDto request) {
        return ResponseEntity.ok(bedtimeService.upsert(request));
    }

    @GetMapping("/bedtime-log/latest/{userId}")
    public ResponseEntity<BedtimeLogResponseDto> latestBedtimeLog(@PathVariable Long userId) {
        return bedtimeService.getLatest(userId)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }
}
