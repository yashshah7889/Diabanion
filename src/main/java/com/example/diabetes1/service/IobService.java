package com.example.diabetes1.service;

import com.example.diabetes1.entity.InsulinType;
import com.example.diabetes1.repository.InsulinDoseRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Calculates Insulin on Board (IOB) — how much rapid-acting insulin is still active.
 *
 * Model: linear decay over 240 min (4h duration of action).
 *   IOB(t) = dose × max(0, (240 - t) / 240)
 *
 * Sums contributions from all rapid-acting doses taken in the last 4 hours.
 * Long-acting insulin is excluded — it provides flat basal coverage, not bolus IOB.
 */
@Service
@RequiredArgsConstructor
public class IobService {

    private static final int DIA_MINUTES = 240; // Duration of Insulin Action for rapid-acting

    private final InsulinDoseRepository insulinDoseRepository;

    public double calculateTotalIob(Long userId) {
        LocalDateTime cutoff = LocalDateTime.now().minusMinutes(DIA_MINUTES);
        return insulinDoseRepository
                .findByUserIdAndInsulinTypeAndDoseTimeAfter(userId, InsulinType.RAPID_ACTING, cutoff)
                .stream()
                .mapToDouble(d -> {
                    long mins = ChronoUnit.MINUTES.between(d.getDoseTime(), LocalDateTime.now());
                    return calcIob(d.getUnits(), mins);
                })
                .sum();
    }

    private double calcIob(double dose, long minutesElapsed) {
        if (minutesElapsed >= DIA_MINUTES || minutesElapsed < 0) return 0.0;
        double fraction = (DIA_MINUTES - minutesElapsed) / (double) DIA_MINUTES;
        return Math.round(dose * fraction * 10.0) / 10.0;
    }
}
