package com.example.rca.llm;

import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.example.rca.config.RcaProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

@Slf4j
public class LlmClientFactory {

    private final RcaProperties properties;
    private final ObjectMapper mapper;

    public LlmClientFactory(RcaProperties properties, ObjectMapper mapper) {
        this.properties = properties;
        this.mapper = mapper;
    }

    public LlmClient create() {
        String backend = properties.getLlm().getBackend();
        log.info("Selecting LLM backend: '{}'", backend);

        return switch (backend == null ? "gateway" : backend.toLowerCase()) {
            case "gateway" -> {
                validateGatewayConfig();
                yield new GatewayLlmClient(properties.getLlm().getGateway(), mapper);
            }
            case "anthropic" -> {
                AnthropicClient sdk = AnthropicOkHttpClient.fromEnv();
                yield new AnthropicApiLlmClient(sdk, properties.getLlm().getAnthropic());
            }
            case "offline" -> new OfflineLlmClient(properties.getLlm().getOffline());
            default -> throw new IllegalArgumentException(
                    "Unknown rca.llm.backend '" + backend
                            + "'. Valid values: gateway, anthropic, offline.");
        };
    }

    private void validateGatewayConfig() {
        RcaProperties.Llm.Gateway g = properties.getLlm().getGateway();
        if (g.getBaseUrl() == null || g.getBaseUrl().isBlank()) {
            throw new IllegalArgumentException(
                    "rca.llm.gateway.base-url must be set when using the gateway backend "
                            + "(set the LLM_GATEWAY_URL environment variable).");
        }
    }
}
