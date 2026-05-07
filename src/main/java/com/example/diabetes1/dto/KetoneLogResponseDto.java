package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KetoneLogResponseDto {

    private Long id;
    private Double ketoneValue;
    private LocalDateTime recordedAt;
    private String notes;

    // interpreted severity level
    private String level;   // NORMAL | SLIGHTLY_ELEVATED | ELEVATED | DKA_RISK

    // what to do based on the level
    private String advice;
}
