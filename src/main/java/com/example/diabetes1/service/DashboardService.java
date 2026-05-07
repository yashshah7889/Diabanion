package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.DashboardResponseDto;
import com.example.diabetes1.dto.HypoRiskResult;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.InsulinDoseRepository;
import com.example.diabetes1.repository.MealLogRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class DashboardService {

    private final UserRepository userRepository;
    private final CurrentGlucoseService currentGlucoseService;
    private final InsulinDoseRepository insulinDoseRepository;
    private final MealLogRepository mealLogRepository;
    private final OvernightCgmService overnightCgmService;
    private final HypoRiskService hypoRiskService;
    private final IobService iobService;

    public DashboardResponseDto getDashboard(Long userId) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new AppException("User not found: " + userId));

        DashboardResponseDto.DashboardResponseDtoBuilder b = DashboardResponseDto.builder()
                .today(LocalDate.now());

        currentGlucoseService.findLatest(userId).ifPresent(p -> {
            b.currentGlucose(p.value());
            b.glucoseStatus(CurrentGlucoseService.computeStatus(p.value()));
            b.glucoseTag("CGM".equals(p.source()) ? "CGM LIVE" : "MANUAL");
            b.glucoseMinutesAgo(Duration.between(p.timestamp(), Instant.now()).toMinutes());
        });

        insulinDoseRepository.findTopByUserIdOrderByDoseTimeDesc(userId).ifPresent(d -> {
            b.insulinUnits(d.getUnits());
            b.insulinType(d.getInsulinType().name());
            b.insulinMinutesAgo(Duration.between(d.getDoseTime(), LocalDateTime.now()).toMinutes());
        });

        double iob = iobService.calculateTotalIob(userId);
        if (iob > 0) b.iobUnits(Math.round(iob * 10.0) / 10.0);

        mealLogRepository.findTopByUserIdOrderByMealTimeDesc(userId).ifPresent(m -> {
            b.lastMealName(m.getMealName());
            b.lastMealType(m.getMealType() != null ? m.getMealType().name() : null);
            b.lastMealCarbs(m.getCarbsGrams());
            b.mealMinutesAgo(Duration.between(m.getMealTime(), LocalDateTime.now()).toMinutes());
        });

        HypoRiskResult risk = hypoRiskService.calculate(user);
        b.hypoRiskScore(risk.getScore());
        b.hypoRiskLevel(risk.getLevel());
        b.hypoRiskFactors(risk.getFactors());
        b.hypoPrediction(risk.getHypoPrediction());

        OvernightCgmService.OvernightSummary lastNight = overnightCgmService.getLastNightSummary(userId);
        b.lastNightCgmAvailable(lastNight.hasCgmData());
        b.lastNightHadLow(lastNight.hadNightLow());
        b.lastNightHadHigh(lastNight.hadNightHigh());
        if (lastNight.wakeUpGlucose() != null) b.wakeUpGlucose(lastNight.wakeUpGlucose());

        return b.build();
    }
}
