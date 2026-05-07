package com.example.diabetes1.ai;

import lombok.Data;

@Data
public class AnthropicContent {
    private String type; // "text"
    private String text; // the actual AI response text
}
