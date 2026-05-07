package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@AllArgsConstructor
@NoArgsConstructor
public class DailyStatusResponseDto {

    private LocalDate today;

    // true if the user has already submitted their morning night-log for today
    private boolean nightLogDone;

    // human-readable next step
    private String nextStep;
}
