package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "insulin_doses")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class InsulinDose {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private Double units;

    private LocalDateTime doseTime;

    @Enumerated(EnumType.STRING)
    private InsulinType insulinType;

    private String notes;

    @ManyToOne
    @JoinColumn(name = "user_id")
    private User user;
}