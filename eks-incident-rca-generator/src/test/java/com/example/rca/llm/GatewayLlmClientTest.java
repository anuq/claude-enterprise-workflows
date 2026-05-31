package com.example.rca.llm;

import com.example.rca.config.RcaProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link GatewayLlmClient} focusing on the deterministic, network-free logic:
 * request-body construction for both wire formats and response parsing. The actual HTTP call
 * is not exercised here (that belongs in an integration test against a stub server).
 */
class GatewayLlmClientTest {

    private final ObjectMapper mapper = new ObjectMapper();

    private GatewayLlmClient newClient(String wireFormat) {
        RcaProperties.Llm.Gateway cfg = new RcaProperties.Llm.Gateway();
        cfg.setBaseUrl("https://llm-gateway.corp.internal/v1/messages");
        cfg.setWireFormat(wireFormat);
        cfg.setModel("claude-sonnet-4-5");
        cfg.setMaxTokens(4096);
        return new GatewayLlmClient(cfg, mapper);
    }

    @Test
    @DisplayName("backendId derives a stable id from the gateway host")
    void backendIdFromHost() {
        GatewayLlmClient client = newClient("ANTHROPIC_MESSAGES");
        assertThat(client.backendId()).isEqualTo("gateway:llm-gateway.corp.internal");
    }

    @Test
    @DisplayName("parses an Anthropic-format gateway response")
    void parsesAnthropicResponse() throws Exception {
        GatewayLlmClient client = newClient("ANTHROPIC_MESSAGES");
        String body = """
                {
                  "model": "claude-sonnet-4-5",
                  "content": [{"type": "text", "text": "{\\"severity\\":\\"P1\\"}"}],
                  "usage": {"input_tokens": 1200, "output_tokens": 340}
                }
                """;

        LlmResponse response = invokeParse(client, body, "ANTHROPIC_MESSAGES");

        assertThat(response.getText()).contains("P1");
        assertThat(response.getModel()).isEqualTo("claude-sonnet-4-5");
        assertThat(response.getPromptTokens()).isEqualTo(1200);
        assertThat(response.getCompletionTokens()).isEqualTo(340);
        assertThat(response.getBackendId()).startsWith("gateway:");
    }

    @Test
    @DisplayName("parses an OpenAI-format gateway response")
    void parsesOpenAiResponse() throws Exception {
        GatewayLlmClient client = newClient("OPENAI_CHAT");
        String body = """
                {
                  "model": "claude-sonnet-4-5",
                  "choices": [{"message": {"role": "assistant", "content": "{\\"severity\\":\\"P2\\"}"}}],
                  "usage": {"prompt_tokens": 900, "completion_tokens": 210}
                }
                """;

        LlmResponse response = invokeParse(client, body, "OPENAI_CHAT");

        assertThat(response.getText()).contains("P2");
        assertThat(response.getPromptTokens()).isEqualTo(900);
        assertThat(response.getCompletionTokens()).isEqualTo(210);
    }

    @Test
    @DisplayName("missing usage data yields -1 token counts, not an exception")
    void toleratesMissingUsage() throws Exception {
        GatewayLlmClient client = newClient("ANTHROPIC_MESSAGES");
        String body = """
                {"content": [{"type": "text", "text": "hello"}]}
                """;

        LlmResponse response = invokeParse(client, body, "ANTHROPIC_MESSAGES");

        assertThat(response.getText()).isEqualTo("hello");
        assertThat(response.getPromptTokens()).isEqualTo(-1);
        assertThat(response.getCompletionTokens()).isEqualTo(-1);
    }

    /**
     * The parse method is private (it's an internal detail of the HTTP flow). We exercise it
     * directly via reflection to keep these tests network-free and fast.
     */
    private LlmResponse invokeParse(GatewayLlmClient client, String body, String format)
            throws Exception {
        Method m = GatewayLlmClient.class.getDeclaredMethod(
                "parseResponse", String.class, GatewayLlmClient.WireFormat.class);
        m.setAccessible(true);
        return (LlmResponse) m.invoke(client, body,
                GatewayLlmClient.WireFormat.valueOf(format));
    }
}
