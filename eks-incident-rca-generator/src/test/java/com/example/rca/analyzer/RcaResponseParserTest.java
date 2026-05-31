package com.example.rca.analyzer;

import com.example.rca.model.IncidentBundle;
import com.example.rca.model.RcaReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link RcaResponseParser}, verifying robust parsing of Claude's
 * JSON output including the defensive fallback paths.
 */
class RcaResponseParserTest {

    private RcaResponseParser parser;
    private IncidentBundle bundle;

    @BeforeEach
    void setUp() {
        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        parser = new RcaResponseParser(mapper);
        bundle = IncidentBundle.builder()
                .namespace("payments")
                .startTime(Instant.parse("2024-11-01T14:00:00Z"))
                .endTime(Instant.parse("2024-11-01T16:00:00Z"))
                .build();
    }

    @Test
    @DisplayName("parses a well-formed Claude JSON response into a complete report")
    void parsesWellFormedJson() {
        String json = """
                {
                  "title": "Payment service OOM cascade",
                  "severity": "P1",
                  "executiveSummary": "A memory leak caused OOM kills and Kafka lag.",
                  "rootCause": "Unbounded in-memory cache in payment-service",
                  "contributingFactors": ["HPA scaled too slowly", "No memory limit headroom"],
                  "blastRadius": "payment-service, order-service",
                  "customerImpact": "Checkout failures for ~12 minutes",
                  "timeline": [
                    {"timestamp": "2024-11-01T14:05:00Z", "event": "First OOMKill",
                     "source": "EKS", "significance": "TRIGGER"}
                  ],
                  "keyEvidence": [
                    {"source": "payment-service pod", "finding": "OOMKilled x4",
                     "relevance": "Confirms memory exhaustion"}
                  ],
                  "immediateActions": [
                    {"action": "Increase memory limit", "rationale": "Stop OOM kills",
                     "owner": "Payments team", "priority": "HIGH", "component": "EKS"}
                  ],
                  "shortTermActions": [],
                  "longTermActions": [],
                  "mttr": "42 minutes",
                  "mttd": "8 minutes"
                }
                """;

        RcaReport report = parser.parse(json, bundle);

        assertThat(report.getTitle()).isEqualTo("Payment service OOM cascade");
        assertThat(report.getSeverity()).isEqualTo("P1");
        assertThat(report.getRootCause()).contains("Unbounded in-memory cache");
        assertThat(report.getContributingFactors()).hasSize(2);
        assertThat(report.getTimeline()).hasSize(1);
        assertThat(report.getTimeline().get(0).getSignificance()).isEqualTo("TRIGGER");
        assertThat(report.getImmediateActions()).hasSize(1);
        assertThat(report.getImmediateActions().get(0).getPriority()).isEqualTo("HIGH");
        assertThat(report.getMttr()).isEqualTo("42 minutes");
        assertThat(report.getIncidentId()).isNotBlank();
        assertThat(report.getNamespace()).isEqualTo("payments");
    }

    @Test
    @DisplayName("strips markdown code fences if Claude wraps the JSON")
    void stripsCodeFences() {
        String fenced = """
                ```json
                {"title": "Test", "severity": "P3", "rootCause": "Something"}
                ```
                """;

        RcaReport report = parser.parse(fenced, bundle);

        assertThat(report.getTitle()).isEqualTo("Test");
        assertThat(report.getSeverity()).isEqualTo("P3");
    }

    @Test
    @DisplayName("returns a fallback report when the response is not valid JSON")
    void fallbackOnInvalidJson() {
        String garbage = "I'm sorry, I couldn't analyze that incident.";

        RcaReport report = parser.parse(garbage, bundle);

        assertThat(report.getSeverity()).isEqualTo("UNKNOWN");
        assertThat(report.getTitle()).contains("parse failed");
        assertThat(report.getRawClaudeResponse()).isEqualTo(garbage);
        assertThat(report.getNamespace()).isEqualTo("payments");
    }

    @Test
    @DisplayName("tolerates missing optional fields without throwing")
    void toleratesMissingFields() {
        String minimal = """
                {"title": "Minimal", "severity": "P2", "rootCause": "Root"}
                """;

        RcaReport report = parser.parse(minimal, bundle);

        assertThat(report.getTitle()).isEqualTo("Minimal");
        assertThat(report.getContributingFactors()).isEmpty();
        assertThat(report.getTimeline()).isEmpty();
        assertThat(report.getImmediateActions()).isEmpty();
    }
}
