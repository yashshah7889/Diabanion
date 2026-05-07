package com.example.diabetes1.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

@Data
public class AnthropicUsage {

    // Anthropic's JSON uses snake_case — @JsonProperty maps the JSON key to this field
    @JsonProperty("input_tokens")
    private int inputTokens;

    @JsonProperty("output_tokens")
    private int outputTokens;
}
