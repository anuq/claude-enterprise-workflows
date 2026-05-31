package com.example.rca.service;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link IncidentMetadataComputer}, focusing on the severity heuristics
 * and pod-name → service-name extraction logic.
 */
class IncidentMetadataComputerTest {

    private final IncidentMetadataComputer computer = new IncidentMetadataComputer();

    @Test
    @DisplayName("OOM kill + high Kafka lag escalates to P1")
    void p1WhenOomAndHighLag() {
        String severity = computer.deriveSeverity(2, 0, 150_000, 30);
        assertThat(severity).isEqualTo("P1");
    }

    @Test
    @DisplayName("OOM kill alone is at least P2")
    void p2WhenOomOnly() {
        String severity = computer.deriveSeverity(1, 0, 1_000, 10);
        assertThat(severity).isEqualTo("P2");
    }

    @Test
    @DisplayName("repeated crash loops escalate to P2")
    void p2WhenMultipleCrashLoops() {
        String severity = computer.deriveSeverity(0, 3, 0, 5);
        assertThat(severity).isEqualTo("P2");
    }

    @Test
    @DisplayName("elevated error logs only is P3")
    void p3WhenErrorsOnly() {
        String severity = computer.deriveSeverity(0, 0, 0, 100);
        assertThat(severity).isEqualTo("P3");
    }

    @Test
    @DisplayName("extracts service name by stripping replicaset and pod hashes")
    void extractsServiceName() {
        String services = computer.extractAffectedServices(List.of(
                "payment-service-7d9f6b8c4-xk2lp",
                "payment-service-7d9f6b8c4-aa11b",
                "order-service-5c8d7f9a2-bb22c"
        ));

        assertThat(services).isEqualTo("order-service, payment-service");
    }

    @Test
    @DisplayName("handles short or unusual pod names gracefully")
    void handlesUnusualPodNames() {
        String services = computer.extractAffectedServices(List.of("standalone", "x-y"));
        assertThat(services).contains("standalone");
    }
}
