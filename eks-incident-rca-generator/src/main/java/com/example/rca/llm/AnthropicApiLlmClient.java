package com.example.rca.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.MessageCreateParams;
import com.example.rca.config.RcaProperties;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class AnthropicApiLlmClient implements LlmClient {

    private final AnthropicClient client;
    private final RcaProperties.Llm.Anthropic config;

    public AnthropicApiLlmClient(AnthropicClient client, RcaProperties.Llm.Anthropic config) {
        this.client = client;
        this.config = config;
    }

    @Override
    public LlmResponse complete(String systemPrompt, String userPrompt) {
        try {
            log.info("Calling Anthropic API directly (model={})", config.getModel());

            MessageCreateParams params = MessageCreateParams.builder()
                    .model(config.getModel())
                    .maxTokens((long) config.getMaxTokens())
                    .addSystemMessage(systemPrompt)
                    .addUserMessage(userPrompt)
                    .build();

            Message response = client.messages().create(params);

            String text = response.content().stream()
                    .map(block -> block.asText().text())
                    .reduce("", String::concat);

            return LlmResponse.builder()
                    .text(text)
                    .model(config.getModel())
                    .promptTokens((int) response.usage().inputTokens())
                    .completionTokens((int) response.usage().outputTokens())
                    .backendId(backendId())
                    .build();

        } catch (Exception e) {
            throw new LlmException("Direct Anthropic API call failed: " + e.getMessage(), e);
        }
    }

    @Override
    public String backendId() {
        return "anthropic-api";
    }
}
