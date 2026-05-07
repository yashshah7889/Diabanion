package com.example.diabetes1.ai;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class GeminiGenerationConfig {
    private int maxOutputTokens;
    private double temperature;
}
