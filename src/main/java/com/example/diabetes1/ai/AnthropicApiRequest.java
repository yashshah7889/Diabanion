package com.example.diabetes1.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AnthropicApiRequest {

    // Model to use — Haiku is the cheapest and fastest
    private String model;

    // Maximum tokens the AI can write in its response
    @JsonProperty("max_tokens")
    private int maxTokens;

    // The system prompt — defines the AI's role and rules
    private String system;

    // The conversation — for a single-turn Q&A this is just one user message
    private List<AnthropicMessage> messages;
}
