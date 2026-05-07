package com.example.diabetes1.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class GeminiRequest {

    // The system prompt — Gemini calls this "system_instruction"
    @JsonProperty("system_instruction")
    private GeminiContent systemInstruction;

    // The conversation messages sent to the model
    private List<GeminiContent> contents;

    // Controls output length and randomness
    @JsonProperty("generationConfig")
    private GeminiGenerationConfig generationConfig;
}
