package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.GlucoseReadingRequestDto;
import com.example.diabetes1.dto.GlucoseReadingResponseDto;
import com.example.diabetes1.entity.GlucoseReading;
import com.example.diabetes1.entity.GlucoseStatus;
import com.example.diabetes1.entity.ReadingTag;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.GlucoseReadingRepository;
import com.example.diabetes1.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Optional;

@Service
@AllArgsConstructor
public class GlucoseReadingService {

    private final UserRepository userRepository;
    private final GlucoseReadingRepository glucoseReadingRepository;
    private final MealOutcomeService mealOutcomeService;

    @Transactional
    public GlucoseReadingResponseDto create(@Valid GlucoseReadingRequestDto request) {

        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found"));

        ReadingTag tag = ReadingTag.valueOf(request.getReadingTag());

        double glucose = request.getGlucoseValue();
        GlucoseStatus status;
        if (glucose < 4.0) {
            status = GlucoseStatus.LOW;
        } else if (glucose > 9.0) {
            status = GlucoseStatus.HIGH;
        } else {
            status = GlucoseStatus.NORMAL;
        }

        LocalDateTime time = (request.getReadingTime() != null)
                ? request.getReadingTime()
                : LocalDateTime.now();

        GlucoseReading entity = GlucoseReading.builder()
                .glucoseValue(glucose)
                .readingTag(tag)
                .readingTime(time)
                .glucoseStatus(status)
                .notes(request.getNotes())
                .user(user)
                .build();

        GlucoseReading saved = glucoseReadingRepository.save(entity);

        // When a POST_MEAL reading is logged, link it back to the most recent AI suggestion
        // within the past 4 hours — this resolves the meal outcome record
        if (tag == ReadingTag.POST_MEAL) {
            mealOutcomeService.recordOutcome(request.getUserId(), glucose);
        }

        return toDto(saved);
    }

    public Optional<GlucoseReadingResponseDto> getLatest(Long userId) {
        return glucoseReadingRepository
                .findTopByUserIdOrderByReadingTimeDesc(userId)
                .map(this::toDto);
    }

    private GlucoseReadingResponseDto toDto(GlucoseReading r) {
        return new GlucoseReadingResponseDto(
                r.getId(),
                r.getGlucoseValue(),
                r.getReadingTime(),
                r.getReadingTag().name(),
                r.getGlucoseStatus().name(),
                r.getNotes()
        );
    }
}
