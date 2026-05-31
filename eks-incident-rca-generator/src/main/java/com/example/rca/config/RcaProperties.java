package com.example.rca.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Type-safe configuration for the RCA generator, bound from {@code application.yml}
 * under the {@code rca.*} prefix.
 */
@Data
@Component
@ConfigurationProperties(prefix = "rca")
public class RcaProperties {

    private final Claude claude = new Claude();
    private final Kafka kafka = new Kafka();
    private final Kubernetes kubernetes = new Kubernetes();
    private final Oracle oracle = new Oracle();

    @Data
    public static class Claude {
        /** Anthropic API key — read from ANTHROPIC_API_KEY env var by default */
        private String apiKey;
        /** Model identifier */
        private String model = "claude-sonnet-4-5";
        /** Max tokens for the RCA response */
        private int maxTokens = 8192;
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
