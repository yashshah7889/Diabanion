package com.example.diabetes1.dto;

import lombok.*;
import java.time.Instant;

@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BedtimeAutoAdviceDto {
    private String advice;
    private Double bedtimeGlucose;
    private Integer hypoRiskScore;
    private String hypoRiskLevel;
    private Instant generatedAt;
}
