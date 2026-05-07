package com.example.diabetes1.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class GroqRequest {

    private String model;

    // Groq uses the OpenAI message format — system prompt is just another message
    // with role "system", no special wrapper needed (simpler than Gemini)
    private List<GroqMessage> messages;

    @JsonProperty("max_tokens")
    private int maxTokens;

    private double temperature;
}
