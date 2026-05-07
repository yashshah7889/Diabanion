package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "glucose_readings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class GlucoseReading {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Double glucoseValue;

    private LocalDateTime readingTime;

    @Enumerated(EnumType.STRING)
    private ReadingTag readingTag;

    @Enumerated(EnumType.STRING)
    private GlucoseStatus glucoseStatus;

    private String notes;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;
}