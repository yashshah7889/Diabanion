package com.example.diabetes1.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "ketone_readings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class KetoneReading {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "user_id", nullable = false)
    private User user;

    // blood ketone value in mmol/L — measured by a ketone meter
    private Double ketoneValue;

    private LocalDateTime recordedAt;

    private String notes;
}
