package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "bedtime_auto_advice")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class BedtimeAutoAdvice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(columnDefinition = "TEXT")
    private String advice;

    private Double bedtimeGlucose;
    private Integer hypoRiskScore;
    private String hypoRiskLevel;

    @Column(name = "generated_at")
    private Instant generatedAt;
}
