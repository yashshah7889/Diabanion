package com.example.diabetes1.dto;

import lombok.AllArgsConstructor;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@AllArgsConstructor
public class ErrorResponseDto {
    private String error;
    private int status;
    private LocalDateTime timestamp;
}
