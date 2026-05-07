package com.example.diabetes1.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class GroqMessage {
    private String role;    // "system", "user", or "assistant"
    private String content;
}
