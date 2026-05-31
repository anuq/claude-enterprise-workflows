package com.example.rca.llm;

import com.anthropic.sdk.Anthropic;
import com.anthropic.sdk.models.Message;
import com.anthropic.sdk.models.MessageCreateParams;
import com.example.rca.config.RcaProperties;
import lombok.extern.slf4j.Slf4j;

/**
 * Direct Anthropic Messages API backend, using the official Anthropic Java SDK.
 *
 * <p>Use this only in environments that permit outbound access to {@code api.anthropic.com}.
 * Most enterprises will use {@link GatewayLlmClient} instead. This client is retained for
 * local development, POCs, and the minority of environments with direct egress.
 *
 * <p>The API key is read from the {@code ANTHROPIC_API_KEY} environment variable by the SDK.
 */
@Slf4j
public class AnthropicApiLlmClient implements LlmClient {

    private final Anthropic client;
    private final RcaProperties.Llm.Anthropic config;

    public AnthropicApiLlmClient(Anthropic client, RcaProperties.Llm.Anthropic config) {
        this.client = client;
        this.config = config;
    }

    @Override
    public LlmResponse complete(String systemPrompt, String userPrompt) {
        try {
            log.info("Calling Anthropic API directly (model={})", config.getModel());

            MessageCreateParams params = MessageCreateParams.builder()
                    .model(config.getModel())
                    .maxTokens(config.getMaxTokens())
                    .system(systemPrompt)
                    .addUserMessage(userPrompt)
                    .build();

            Message response = client.messages().create(params);

            String text = response.content().stream()
                    .filter(block -> block.type().toString().equals("text"))
                    .map(block -> block.text().orElse(""))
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
