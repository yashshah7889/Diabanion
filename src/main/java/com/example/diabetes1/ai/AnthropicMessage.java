package com.example.diabetes1.ai;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class AnthropicMessage {
    private String role;    // "user" or "assistant"
    private String content; // the text of the message
}
