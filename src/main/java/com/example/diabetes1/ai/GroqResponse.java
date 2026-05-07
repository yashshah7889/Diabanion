package com.example.diabetes1.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
public class GroqResponse {

    private List<GroqChoice> choices;
    private GroqUsage usage;

    public String getResponseText() {
        if (choices == null || choices.isEmpty()) return "";
        return choices.get(0).getMessage().getContent();
    }

    @Data
    public static class GroqChoice {
        private GroqMessage message;
    }

    @Data
    public static class GroqUsage {
        @JsonProperty("prompt_tokens")
        private int promptTokens;

        @JsonProperty("completion_tokens")
        private int completionTokens;
    }
}
