package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class GlucoseReadingResponseDto {

    private Long id;
    private Double glucoseValue;
    private LocalDateTime readingTime;
    private String readingTag;
    private String glucoseStatus;
    private String notes;

}
