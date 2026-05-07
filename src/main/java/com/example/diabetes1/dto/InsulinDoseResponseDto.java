package com.example.diabetes1.dto;

import com.example.diabetes1.entity.InsulinType;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class InsulinDoseResponseDto {
    private Long id;
    private Double units;
    private LocalDateTime doseTime;
    @Enumerated(EnumType.STRING)
    private InsulinType insulinType;
    private String notes;
}
