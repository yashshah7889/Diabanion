package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.Instant;

@Entity
@Table(name = "cgm_readings",
       uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "recorded_at"}))
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class CgmReading {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false)
    private Long userId;

    @Column(nullable = false)
    private double glucoseMmol;

    private String direction;

    @Column(name = "recorded_at", nullable = false)
    private Instant recordedAt;
}
