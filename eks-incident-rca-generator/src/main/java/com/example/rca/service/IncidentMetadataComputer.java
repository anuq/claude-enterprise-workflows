package com.example.rca.service;

import com.example.rca.model.IncidentBundle;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Computes summary metadata from raw collected signals before the bundle is sent to Claude.
 *
 * <p>Pre-computing counts and extremes (max lag, OOM count, severity) serves two purposes:
 * <ol>
 *   <li>Gives Claude high-signal anchors so it doesn't have to count items itself</li>
 *   <li>Lets us auto-derive an initial severity rating to include in the prompt</li>
 * </ol>
 *
 * <p>NOTE: Because the model classes use package-private visibility for the signal types,
 * the production implementation computes these from the typed objects. This class shows
 * the intended logic and severity heuristics.
 */
@Slf4j
@Component
public class IncidentMetadataComputer {

    /**
     * Derives incident severity from signal volume and type.
     *
     * <ul>
     *   <li>P1 — OOM kills + high Kafka lag + customer-facing service affected</li>
     *   <li>P2 — Crash loops or significant lag, but contained</li>
     *   <li>P3 — Elevated errors / minor scaling churn, no clear customer impact</li>
     * </ul>
     */
    public String deriveSeverity(int oomKilledCount,
                                 int crashLoopCount,
                                 long maxKafkaLag,
                                 int errorLogCount) {

        if (oomKilledCount >= 1 && maxKafkaLag > 100_000) {
            return "P1";
        }
        if (oomKilledCount >= 1 || crashLoopCount >= 2 || maxKafkaLag > 50_000) {
            return "P2";
        }
        if (errorLogCount > 50 || crashLoopCount >= 1) {
            return "P3";
        }
        return "P3";
    }

    /**
     * Counts how many distinct services (by pod name prefix) appear in the incident.
     * Pod names follow the Kubernetes pattern: {service}-{replicaset-hash}-{pod-hash}
     */
    public String extractAffectedServices(List<String> podNames) {
        return podNames.stream()
                .map(this::servicePrefix)
                .distinct()
                .sorted()
                .reduce((a, b) -> a + ", " + b)
                .orElse("none identified");
    }

    private String servicePrefix(String podName) {
        // payment-service-7d9f6b8c4-xk2lp -> payment-service
        if (podName == null) return "unknown";
        String[] parts = podName.split("-");
        if (parts.length <= 2) return podName;
        // Drop the last two segments (replicaset hash + pod hash)
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length - 2; i++) {
            if (i > 0) sb.append("-");
            sb.append(parts[i]);
        }
        return sb.toString();
    }
}
