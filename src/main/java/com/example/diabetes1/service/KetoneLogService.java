package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.KetoneLogRequestDto;
import com.example.diabetes1.dto.KetoneLogResponseDto;
import com.example.diabetes1.entity.KetoneReading;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.KetoneReadingRepository;
import com.example.diabetes1.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class KetoneLogService {

    private final UserRepository userRepository;
    private final KetoneReadingRepository ketoneReadingRepository;

    @Transactional
    public KetoneLogResponseDto log(KetoneLogRequestDto request) {
        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found: " + request.getUserId()));

        KetoneReading reading = KetoneReading.builder()
                .user(user)
                .ketoneValue(request.getKetoneValue())
                .recordedAt(LocalDateTime.now())
                .notes(request.getNotes())
                .build();

        return toDto(ketoneReadingRepository.save(reading));
    }

    public Optional<KetoneLogResponseDto> getLatest(Long userId) {
        return ketoneReadingRepository.findTopByUserIdOrderByRecordedAtDesc(userId)
                .map(this::toDto);
    }

    private KetoneLogResponseDto toDto(KetoneReading r) {
        double v = r.getKetoneValue();
        String level;
        String advice;

        if (v < 0.6) {
            level  = "NORMAL";
            advice = "Ketones are normal. No action needed.";
        } else if (v < 1.5) {
            level  = "SLIGHTLY_ELEVATED";
            advice = "Slightly elevated. Drink water and check again in 2 hours. Monitor glucose closely.";
        } else if (v < 3.0) {
            level  = "ELEVATED";
            advice = "Elevated ketones. If glucose is also above 14 mmol/L, contact your diabetes team. Drink water and rest.";
        } else {
            level  = "DKA_RISK";
            advice = "HIGH KETONES — DKA risk. If glucose is also high and you feel unwell, seek medical attention immediately.";
        }

        return KetoneLogResponseDto.builder()
                .id(r.getId())
                .ketoneValue(r.getKetoneValue())
                .recordedAt(r.getRecordedAt())
                .notes(r.getNotes())
                .level(level)
                .advice(advice)
                .build();
    }
}
