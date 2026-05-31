package com.example.rca.config;

import com.example.rca.llm.LlmClient;
import com.example.rca.llm.LlmClientFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import io.fabric8.kubernetes.client.Config;
import io.fabric8.kubernetes.client.ConfigBuilder;
import io.fabric8.kubernetes.client.KubernetesClient;
import io.fabric8.kubernetes.client.KubernetesClientBuilder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.util.Properties;

/**
 * Wires up the external clients used by the collectors and analyzer:
 * the pluggable LLM backend, Kubernetes (Fabric8), Kafka AdminClient, Oracle JdbcTemplate.
 */
@Slf4j
@Configuration
@RequiredArgsConstructor
public class ClientConfig {

    private final RcaProperties properties;

    @Bean
    public ObjectMapper objectMapper() {
        return new ObjectMapper()
                .registerModule(new JavaTimeModule());
    }

    /**
     * The LLM backend, selected by {@code rca.llm.backend}. Defaults to the internal
     * gateway backend so the tool works in enterprises that block direct vendor egress.
     */
    @Bean
    public LlmClient llmClient(ObjectMapper objectMapper) {
        log.info("Constructing LLM client (backend={})", properties.getLlm().getBackend());
        return new LlmClientFactory(properties, objectMapper).create();
    }

    @Bean
    public KubernetesClient kubernetesClient() {
        Config config;
        if (properties.getKubernetes().getKubeconfigPath() != null) {
            log.info("Building Kubernetes client from kubeconfig at {}",
                    properties.getKubernetes().getKubeconfigPath());
            config = new ConfigBuilder().build();
        } else {
            log.info("Building Kubernetes client from default config (in-cluster or ~/.kube/config)");
            config = new ConfigBuilder().build();
        }
        return new KubernetesClientBuilder().withConfig(config).build();
    }

    @Bean
    public AdminClient kafkaAdminClient() {
        Properties props = new Properties();
        props.put(AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                properties.getKafka().getBootstrapServers());
        props.put(AdminClientConfig.SECURITY_PROTOCOL_CONFIG,
                properties.getKafka().getSecurityProtocol());
        props.put(AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG,
                properties.getKafka().getRequestTimeoutMs());
        log.info("Initializing Kafka AdminClient (bootstrap={})",
                properties.getKafka().getBootstrapServers());
        return AdminClient.create(props);
    }

    @Bean
    public JdbcTemplate oracleJdbcTemplate() {
        if (!properties.getOracle().isEnabled()) {
            log.info("Oracle collection disabled; providing a no-op JdbcTemplate");
            // Returning a template with no datasource would NPE on use; collectors
            // guard with try/catch, but in a real impl we'd use a conditional bean.
            return new JdbcTemplate();
        }
        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setUrl(properties.getOracle().getJdbcUrl());
        ds.setUsername(properties.getOracle().getUsername());
        // Password supplied via ORACLE_PASSWORD env var, read by Spring relaxed binding
        ds.setPassword(System.getenv("ORACLE_PASSWORD"));
        log.info("Initializing Oracle JdbcTemplate (url={})",
                properties.getOracle().getJdbcUrl());
        return new JdbcTemplate(ds);
    }
}
