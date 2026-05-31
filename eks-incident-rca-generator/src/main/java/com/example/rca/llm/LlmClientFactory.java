package com.example.rca.llm;

import com.anthropic.sdk.Anthropic;
import com.example.rca.config.RcaProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;

/**
 * Selects and constructs the appropriate {@link LlmClient} based on configuration.
 *
 * <p>Backend selection is driven by {@code rca.llm.backend}:
 * <ul>
 *   <li>{@code gateway} (default) — internal LLM gateway/proxy</li>
 *   <li>{@code anthropic} — direct Anthropic API</li>
 *   <li>{@code offline} — write prompt to file, no network call</li>
 * </ul>
 *
 * <p>The factory is deliberately lazy about constructing the Anthropic SDK client: in gateway
 * or offline deployments the SDK may be present on the classpath but never initialized, and we
 * don't want to require {@code ANTHROPIC_API_KEY} in those environments.
 */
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
                Anthropic sdk = Anthropic.builder().build(); // reads ANTHROPIC_API_KEY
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
