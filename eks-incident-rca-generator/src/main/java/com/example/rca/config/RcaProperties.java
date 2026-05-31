package com.example.rca.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Type-safe configuration for the RCA generator, bound from {@code application.yml}
 * under the {@code rca.*} prefix.
 */
@Data
@Component
@ConfigurationProperties(prefix = "rca")
public class RcaProperties {

    private final Llm llm = new Llm();
    private final Kafka kafka = new Kafka();
    private final Kubernetes kubernetes = new Kubernetes();
    private final Oracle oracle = new Oracle();

    /**
     * LLM backend configuration. The {@code backend} field selects which implementation is
     * used; only the matching sub-block needs to be populated.
     */
    @Data
    public static class Llm {
        /** Which backend to use: gateway (default), anthropic, or offline. */
        private String backend = "gateway";

        private final Gateway gateway = new Gateway();
        private final Anthropic anthropic = new Anthropic();
        private final Offline offline = new Offline();

        /**
         * Internal LLM gateway / proxy — the primary enterprise backend.
         */
        @Data
        public static class Gateway {
            /** Full gateway endpoint URL, e.g. https://llm-gateway.corp.internal/v1/messages */
            private String baseUrl;
            /** Wire format the gateway expects: ANTHROPIC_MESSAGES or OPENAI_CHAT. */
            private String wireFormat = "ANTHROPIC_MESSAGES";
            /** Model identifier as recognized by the gateway. */
            private String model = "claude-sonnet-4-5";
            private int maxTokens = 8192;
            /** Auth scheme: bearer | x-api-key | header. */
            private String authScheme = "bearer";
            /** Header name when authScheme=header (ignored otherwise). */
            private String authHeaderName = "Authorization";
            /** Env var that holds the gateway auth token. */
            private String authTokenEnv = "LLM_GATEWAY_TOKEN";
            /** Arbitrary extra headers the gateway requires (e.g. tenant id, cost center). */
            private Map<String, String> extraHeaders;
            private int connectTimeoutSeconds = 10;
            private int requestTimeoutSeconds = 120;
        }

        /**
         * Direct Anthropic API — for environments with outbound egress.
         */
        @Data
        public static class Anthropic {
            /** API key is read from ANTHROPIC_API_KEY by the SDK; not stored here. */
            private String model = "claude-sonnet-4-5";
            private int maxTokens = 8192;
        }

        /**
         * Offline mode — writes the assembled prompt to a file for manual paste.
         */
        @Data
        public static class Offline {
            private String promptOutputPath = "rca-prompt.txt";
        }
    }

    @Data
    public static class Kafka {
        /** Bootstrap servers, e.g. b-1.msk.amazonaws.com:9098 */
        private String bootstrapServers = "localhost:9092";
        /** Security protocol — SASL_SSL for AWS MSK with IAM */
        private String securityProtocol = "PLAINTEXT";
        /** Admin client request timeout in ms */
        private int requestTimeoutMs = 30000;
    }

    @Data
    public static class Kubernetes {
        /** Path to kubeconfig — null means in-cluster or default ~/.kube/config */
        private String kubeconfigPath;
        /** Default namespace if none provided on CLI */
        private String defaultNamespace = "default";
    }

    @Data
    public static class Oracle {
        /** Whether Oracle collection is enabled (graceful if false) */
        private boolean enabled = true;
        private String jdbcUrl;
        private String username;
        // NOTE: password is intentionally NOT stored here — supplied via env/secret at runtime
    }
}
