package com.example.diabetes1.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Data;

import java.util.List;

@Data
public class GeminiResponse {

    private List<GeminiCandidate> candidates;

    @JsonProperty("usageMetadata")
    private GeminiUsageMetadata usageMetadata;

    // Pulls the text from the first candidate's first part
    public String getResponseText() {
        if (candidates == null || candidates.isEmpty()) return "";
        GeminiContent content = candidates.get(0).getContent();
        if (content == null || content.getParts() == null || content.getParts().isEmpty()) return "";
        return content.getParts().get(0).getText();
    }

    @Data
    public static class GeminiCandidate {
        private GeminiContent content;
    }

    @Data
    public static class GeminiUsageMetadata {
        @JsonProperty("promptTokenCount")
        private int promptTokenCount;

        @JsonProperty("candidatesTokenCount")
        private int candidatesTokenCount;

        @JsonProperty("totalTokenCount")
        private int totalTokenCount;
    }
}
