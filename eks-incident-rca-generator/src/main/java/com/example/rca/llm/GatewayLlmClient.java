package com.example.rca.llm;

import com.example.rca.config.RcaProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.extern.slf4j.Slf4j;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Map;

/**
 * Primary enterprise backend: talks to an <b>internal LLM gateway / proxy</b> over plain HTTP
 * using the JDK {@link HttpClient} (no vendor SDK, no dependency on {@code api.anthropic.com}).
 *
 * <p>Most regulated enterprises block direct egress to public LLM APIs and instead expose an
 * internal gateway that handles authentication, logging, data-loss prevention, and routing to
 * the actual model provider (Bedrock, Anthropic, Azure, etc.). This client is built for that
 * reality:
 *
 * <ul>
 *   <li><b>Configurable base URL</b> — point at your gateway, not a hard-coded vendor host.</li>
 *   <li><b>Custom auth headers</b> — gateways authenticate in many ways (bearer token, API key
 *       header, mTLS at the proxy layer). Arbitrary headers can be supplied via config.</li>
 *   <li><b>Two wire formats</b> — supports both the Anthropic Messages schema and the
 *       OpenAI-style chat-completions schema, since gateways normalize to one or the other.</li>
 *   <li><b>Honors standard proxy env</b> — {@code HTTP_PROXY}/{@code HTTPS_PROXY} via the JDK
 *       client's default {@link java.net.ProxySelector}.</li>
 * </ul>
 *
 * <p>No secrets are baked in; the auth token is read from an environment variable named by
 * config ({@code rca.llm.gateway.auth-token-env}, default {@code LLM_GATEWAY_TOKEN}).
 */
@Slf4j
public class GatewayLlmClient implements LlmClient {

    /** Wire format the gateway expects. */
    public enum WireFormat { ANTHROPIC_MESSAGES, OPENAI_CHAT }

    private final RcaProperties.Llm.Gateway config;
    private final ObjectMapper mapper;
    private final HttpClient httpClient;
    private final String authToken;

    public GatewayLlmClient(RcaProperties.Llm.Gateway config, ObjectMapper mapper) {
        this.config = config;
        this.mapper = mapper;
        this.authToken = resolveAuthToken(config);
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(config.getConnectTimeoutSeconds()))
                .proxy(java.net.ProxySelector.getDefault()) // honor HTTP(S)_PROXY
                .build();
    }

    @Override
    public LlmResponse complete(String systemPrompt, String userPrompt) {
        WireFormat format = WireFormat.valueOf(config.getWireFormat());
        String requestBody = switch (format) {
            case ANTHROPIC_MESSAGES -> buildAnthropicBody(systemPrompt, userPrompt);
            case OPENAI_CHAT        -> buildOpenAiBody(systemPrompt, userPrompt);
        };

        HttpRequest.Builder reqBuilder = HttpRequest.newBuilder()
                .uri(URI.create(config.getBaseUrl()))
                .timeout(Duration.ofSeconds(config.getRequestTimeoutSeconds()))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(requestBody));

        applyAuth(reqBuilder);
        applyCustomHeaders(reqBuilder);

        try {
            log.info("Calling internal LLM gateway (url={}, format={}, model={})",
                    config.getBaseUrl(), format, config.getModel());

            HttpResponse<String> response = httpClient.send(
                    reqBuilder.build(), HttpResponse.BodyHandlers.ofString());

            if (response.statusCode() / 100 != 2) {
                throw new LlmException("Gateway returned HTTP " + response.statusCode()
                        + ": " + truncate(response.body(), 500));
            }

            return parseResponse(response.body(), format);

        } catch (LlmException e) {
            throw e;
        } catch (java.io.IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            throw new LlmException("Failed to reach LLM gateway at " + config.getBaseUrl()
                    + ". Check connectivity, proxy settings, and credentials.", e);
        }
    }

    @Override
    public String backendId() {
        return "gateway:" + safeHost(config.getBaseUrl());
    }

    // ── Request builders ──────────────────────────────────────────────────────

    private String buildAnthropicBody(String system, String user) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", config.getModel());
        root.put("max_tokens", config.getMaxTokens());
        root.put("system", system);
        ArrayNode messages = root.putArray("messages");
        ObjectNode msg = messages.addObject();
        msg.put("role", "user");
        msg.put("content", user);
        return root.toString();
    }

    private String buildOpenAiBody(String system, String user) {
        ObjectNode root = mapper.createObjectNode();
        root.put("model", config.getModel());
        root.put("max_tokens", config.getMaxTokens());
        ArrayNode messages = root.putArray("messages");
        ObjectNode sys = messages.addObject();
        sys.put("role", "system");
        sys.put("content", system);
        ObjectNode usr = messages.addObject();
        usr.put("role", "user");
        usr.put("content", user);
        return root.toString();
    }

    // ── Response parsing ────────────────────────────────────────────────────────

    private LlmResponse parseResponse(String body, WireFormat format) {
        try {
            JsonNode root = mapper.readTree(body);
            String text;
            int promptTokens = -1;
            int completionTokens = -1;

            if (format == WireFormat.ANTHROPIC_MESSAGES) {
                // { "content": [ { "type":"text", "text":"..." } ], "usage": {...}, "model": "..." }
                JsonNode content = root.path("content");
                StringBuilder sb = new StringBuilder();
                if (content.isArray()) {
                    for (JsonNode block : content) {
                        if ("text".equals(block.path("type").asText())) {
                            sb.append(block.path("text").asText());
                        }
                    }
                }
                text = sb.toString();
                promptTokens = root.path("usage").path("input_tokens").asInt(-1);
                completionTokens = root.path("usage").path("output_tokens").asInt(-1);
            } else {
                // { "choices": [ { "message": { "content":"..." } } ], "usage": {...} }
                text = root.path("choices").path(0).path("message").path("content").asText("");
                promptTokens = root.path("usage").path("prompt_tokens").asInt(-1);
                completionTokens = root.path("usage").path("completion_tokens").asInt(-1);
            }

            String reportedModel = root.path("model").asText(config.getModel());

            log.info("Gateway response received (model={}, promptTokens={}, completionTokens={})",
                    reportedModel, promptTokens, completionTokens);

            return LlmResponse.builder()
                    .text(text)
                    .model(reportedModel)
                    .promptTokens(promptTokens)
                    .completionTokens(completionTokens)
                    .backendId(backendId())
                    .build();

        } catch (Exception e) {
            throw new LlmException("Could not parse gateway response: " + e.getMessage(), e);
        }
    }

    // ── Auth & headers ────────────────────────────────────────────────────────

    private void applyAuth(HttpRequest.Builder builder) {
        if (authToken == null || authToken.isBlank()) {
            log.warn("No gateway auth token resolved; sending request without Authorization. "
                    + "If your gateway requires auth this will fail.");
            return;
        }
        switch (config.getAuthScheme()) {
            case "bearer" -> builder.header("Authorization", "Bearer " + authToken);
            case "x-api-key" -> builder.header("x-api-key", authToken);
            case "header" -> builder.header(config.getAuthHeaderName(), authToken);
            default -> builder.header("Authorization", "Bearer " + authToken);
        }
    }

    private void applyCustomHeaders(HttpRequest.Builder builder) {
        Map<String, String> headers = config.getExtraHeaders();
        if (headers != null) {
            headers.forEach(builder::header);
        }
    }

    // ── Utilities ─────────────────────────────────────────────────────────────

    private static String resolveAuthToken(RcaProperties.Llm.Gateway config) {
        String envName = config.getAuthTokenEnv();
        if (envName == null || envName.isBlank()) return null;
        return System.getenv(envName);
    }

    private static String safeHost(String url) {
        try {
            return URI.create(url).getHost();
        } catch (Exception e) {
            return "gateway";
        }
    }

    private static String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "…";
    }
}
