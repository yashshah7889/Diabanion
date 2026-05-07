package com.example.diabetes1.ai;

import lombok.Data;

import java.util.List;

@Data
public class AnthropicApiResponse {

    // Anthropic returns an array of content blocks.
    // For text responses there is always exactly one block with type="text".
    private List<AnthropicContent> content;

    private AnthropicUsage usage;

    // Convenience method — pulls the text out of the first content block
    public String getResponseText() {
        if (content == null || content.isEmpty()) return "";
        return content.get(0).getText();
    }
}
