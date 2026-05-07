package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.ExerciseLogRequestDto;
import com.example.diabetes1.dto.ExerciseLogResponseDto;
import com.example.diabetes1.entity.ExerciseLog;
import com.example.diabetes1.entity.ExerciseType;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.ExerciseLogRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class ExerciseLogService {

    private final ExerciseLogRepository exerciseLogRepository;
    private final UserRepository userRepository;

    public ExerciseLogResponseDto log(ExerciseLogRequestDto request) {
        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found: " + request.getUserId()));

        ExerciseLog log = ExerciseLog.builder()
                .user(user)
                .exerciseType(request.getExerciseType())
                .intensityLevel(request.getIntensityLevel())
                .durationMinutes(request.getDurationMinutes())
                .loggedAt(request.getLoggedAt() != null ? request.getLoggedAt() : LocalDateTime.now())
                .notes(request.getNotes())
                .build();

        return toDto(exerciseLogRepository.save(log));
    }

    public Optional<ExerciseLogResponseDto> getLatest(Long userId) {
        return exerciseLogRepository.findTopByUserIdOrderByLoggedAtDesc(userId)
                .map(this::toDto);
    }

    /**
     * Returns the total hypo risk points from exercise logged in the last 24 hours.
     * Called by HypoRiskService as Factor 6.
     */
    public int computeRiskContribution(Long userId) {
        List<ExerciseLog> recent = exerciseLogRepository
                .findByUserIdAndLoggedAtAfterOrderByLoggedAtDesc(userId, LocalDateTime.now().minusHours(24));
        if (recent.isEmpty()) return 0;
        return scoreExercise(recent.get(0));
    }

    /**
     * Returns a description of the most recent exercise for the hypo risk factors list.
     * Returns null if no exercise in the last 24h.
     */
    public String riskFactorDescription(Long userId) {
        List<ExerciseLog> recent = exerciseLogRepository
                .findByUserIdAndLoggedAtAfterOrderByLoggedAtDesc(userId, LocalDateTime.now().minusHours(24));
        if (recent.isEmpty()) return null;
        ExerciseLog ex = recent.get(0);
        long h = ChronoUnit.HOURS.between(ex.getLoggedAt(), LocalDateTime.now());
        long m = ChronoUnit.MINUTES.between(ex.getLoggedAt(), LocalDateTime.now()) % 60;
        String timeStr = h > 0 ? h + "h" + (m > 0 ? " " + m + "m" : "") + " ago" : m + "m ago";
        String type      = ex.getExerciseType().name().charAt(0)
                         + ex.getExerciseType().name().substring(1).toLowerCase();
        String intensity = ex.getIntensityLevel().name().toLowerCase();
        return intensity + " " + type + " exercise " + timeStr + " (" + ex.getDurationMinutes() + " min)";
    }

    /**
     * Builds the exercise context block injected into the bedtime AI prompt.
     * Returns an empty string if no exercise in the last 24h.
     */
    public String buildBedtimeAiContext(Long userId) {
        List<ExerciseLog> recent = exerciseLogRepository
                .findByUserIdAndLoggedAtAfterOrderByLoggedAtDesc(userId, LocalDateTime.now().minusHours(24));
        if (recent.isEmpty()) return "";

        ExerciseLog ex = recent.get(0);
        long hoursAgo = ChronoUnit.HOURS.between(ex.getLoggedAt(), LocalDateTime.now());
        long minsAgo  = ChronoUnit.MINUTES.between(ex.getLoggedAt(), LocalDateTime.now()) % 60;
        String timeStr = hoursAgo > 0 ? hoursAgo + "h " + (minsAgo > 0 ? minsAgo + "m " : "") + "ago"
                                      : minsAgo + " min ago";

        StringBuilder sb = new StringBuilder("EXERCISE TODAY: ");
        sb.append(ex.getExerciseType()).append(" | ");
        sb.append(ex.getIntensityLevel()).append(" intensity | ");
        sb.append(ex.getDurationMinutes()).append(" min | ").append(timeStr).append("\n");

        switch (ex.getExerciseType()) {
            case AEROBIC -> sb.append(
                "CLINICAL NOTE: Aerobic exercise causes continued muscle glycogen depletion and increased " +
                "insulin sensitivity for up to 24h post-exercise. The peak delayed hypo risk window is " +
                "6–12h after aerobic exercise — often during sleep for evening sessions. Raise the bedtime " +
                "safety threshold by 1–2 mmol/L and recommend a more substantial bedtime snack with " +
                "slow-release carbs + protein.\n");
            case ANAEROBIC -> sb.append(
                "CLINICAL NOTE: Anaerobic exercise initially raises glucose via cortisol and adrenaline " +
                "(catecholamine response), then causes a delayed drop 6–12h later as muscles replenish " +
                "glycogen using circulating glucose. If bedtime glucose appears normal or slightly elevated, " +
                "this may mask an overnight crash. A bedtime snack with protein + slow-release carbs is " +
                "recommended.\n");
            case MIXED -> sb.append(
                "CLINICAL NOTE: Mixed exercise combines aerobic and anaerobic effects. Glucose may look " +
                "acceptable at bedtime but drop overnight due to the aerobic component driving continued " +
                "uptake and the anaerobic component causing delayed glycogen replenishment. Include a " +
                "slow-release bedtime snack with protein.\n");
        }
        return sb.toString();
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private ExerciseLogResponseDto toDto(ExerciseLog ex) {
        long minutesAgo = ChronoUnit.MINUTES.between(ex.getLoggedAt(), LocalDateTime.now());
        int contribution = scoreExercise(ex);
        String warning = buildDelayedHypoWarning(ex);
        return ExerciseLogResponseDto.builder()
                .id(ex.getId())
                .exerciseType(ex.getExerciseType())
                .intensityLevel(ex.getIntensityLevel())
                .durationMinutes(ex.getDurationMinutes())
                .loggedAt(ex.getLoggedAt())
                .notes(ex.getNotes())
                .hypoRiskContribution(contribution)
                .delayedHypoWarning(warning)
                .minutesAgo(minutesAgo)
                .build();
    }

    /**
     * Scores exercise for hypo risk (0–25 pts).
     *
     * AEROBIC: highest risk — aerobic work raises insulin sensitivity for up to 24h.
     *   HIGH intensity → 25 pts (baseline), MODERATE → 15, LOW → 8
     * ANAEROBIC: delayed-crash mechanism — cortisol spike then glycogen replenishment pull.
     *   HIGH → 20, MODERATE → 12, LOW → 5
     * MIXED: intermediate, both mechanisms apply.
     *   HIGH → 22, MODERATE → 13, LOW → 6
     * Duration bonus: sessions > 60 min add 5 pts (more glycogen depleted).
     */
    int scoreExercise(ExerciseLog ex) {
        long hoursAgo = ChronoUnit.HOURS.between(ex.getLoggedAt(), LocalDateTime.now());
        if (hoursAgo >= 24) return 0;

        int base = switch (ex.getExerciseType()) {
            case AEROBIC   -> switch (ex.getIntensityLevel()) {
                case HIGH -> 25; case MODERATE -> 15; case LOW -> 8;
            };
            case ANAEROBIC -> switch (ex.getIntensityLevel()) {
                case HIGH -> 20; case MODERATE -> 12; case LOW -> 5;
            };
            case MIXED     -> switch (ex.getIntensityLevel()) {
                case HIGH -> 22; case MODERATE -> 13; case LOW -> 6;
            };
        };

        if (ex.getDurationMinutes() != null && ex.getDurationMinutes() > 60) {
            base = Math.min(25, base + 5);
        }
        return base;
    }

    /**
     * Returns a warning string if exercise creates a meaningful overnight risk window,
     * or null if the session was low-risk or the window has passed.
     *
     * Warning windows by type and intensity (hours after exercise):
     *   AEROBIC   HIGH → 18h, MODERATE → 14h, LOW → 8h
     *   ANAEROBIC HIGH → 14h, MODERATE → 10h, LOW → 5h
     *   MIXED     HIGH → 16h, MODERATE → 12h, LOW → 6h
     */
    private String buildDelayedHypoWarning(ExerciseLog ex) {
        long hoursAgo = ChronoUnit.HOURS.between(ex.getLoggedAt(), LocalDateTime.now());
        long minsAgo  = ChronoUnit.MINUTES.between(ex.getLoggedAt(), LocalDateTime.now());

        int windowHours = switch (ex.getExerciseType()) {
            case AEROBIC   -> switch (ex.getIntensityLevel()) {
                case HIGH -> 18; case MODERATE -> 14; case LOW -> 8;
            };
            case ANAEROBIC -> switch (ex.getIntensityLevel()) {
                case HIGH -> 14; case MODERATE -> 10; case LOW -> 5;
            };
            case MIXED     -> switch (ex.getIntensityLevel()) {
                case HIGH -> 16; case MODERATE -> 12; case LOW -> 6;
            };
        };

        if (hoursAgo >= windowHours) return null;

        String timeStr = hoursAgo > 0 ? hoursAgo + "h ago" : minsAgo + " min ago";

        return switch (ex.getExerciseType()) {
            case AEROBIC -> "Aerobic exercise " + timeStr + " — muscle glucose uptake continues for up to 24h " +
                "post-exercise. Peak overnight crash risk is 6–12h after finishing. Have a bedtime snack " +
                "with slow-release carbs + protein (e.g. whole-grain crackers + peanut butter, or small roti + " +
                "peanut butter). Do not skip the snack even if glucose looks normal.";
            case ANAEROBIC -> "Anaerobic exercise " + timeStr + " — glucose may have spiked initially, but " +
                "expect a delayed drop 6–12h later as muscles replenish glycogen. Even if bedtime glucose " +
                "looks normal or slightly high, a snack with protein + slow-release carbs is recommended.";
            case MIXED -> "Mixed exercise " + timeStr + " — combines aerobic and anaerobic effects. Glucose " +
                "may drop overnight despite looking fine at bedtime. Include a slow-release bedtime snack " +
                "with protein.";
        };
    }
}
