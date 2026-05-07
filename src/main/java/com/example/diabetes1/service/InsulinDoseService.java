package com.example.diabetes1.service;

import com.example.diabetes1.config.AppException;
import com.example.diabetes1.dto.InsulinDoseRequestDto;
import com.example.diabetes1.dto.InsulinDoseResponseDto;
import com.example.diabetes1.entity.InsulinDose;
import com.example.diabetes1.entity.InsulinType;
import com.example.diabetes1.entity.User;
import com.example.diabetes1.repository.InsulinDoseRepository;
import com.example.diabetes1.repository.UserRepository;
import jakarta.validation.Valid;
import lombok.AllArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Service
@AllArgsConstructor
public class InsulinDoseService {

    private final UserRepository userRepository;
    private final InsulinDoseRepository insulinDoseRepository;

    @Transactional
    public InsulinDoseResponseDto create(@Valid InsulinDoseRequestDto request) {
        User user = userRepository.findById(request.getUserId())
                .orElseThrow(() -> new AppException("User not found"));

        InsulinType insulin = InsulinType.valueOf(request.getInsulinType());

        LocalDateTime doseTime = request.getDoseTime() != null
                ? request.getDoseTime()
                : LocalDateTime.now();

        InsulinDose entity = InsulinDose.builder()
                .insulinType(insulin)
                .units(request.getUnits())
                .doseTime(doseTime)
                .notes(request.getNotes())
                .user(user)
                .build();

        InsulinDose saved = insulinDoseRepository.save(entity);

        return new InsulinDoseResponseDto(
                saved.getId(),
                saved.getUnits(),
                saved.getDoseTime(),
                insulin,
                saved.getNotes()
        );
    }
}
