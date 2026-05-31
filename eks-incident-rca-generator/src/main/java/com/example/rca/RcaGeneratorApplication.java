package com.example.rca;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * EKS Incident RCA Generator — Entry Point
 *
 * <p>A Claude-powered CLI tool that aggregates incident signals from multiple sources
 * (EKS pod logs, OOMKilled events, HPA history, Kafka consumer lag, Oracle slow queries)
 * and produces a structured Root Cause Analysis document using Anthropic's Claude API.
 *
 * <p>Usage:
 * <pre>
 *   java -jar eks-rca-generator.jar rca \
 *     --namespace payments \
 *     --start "2024-11-01T14:00:00Z" \
 *     --end   "2024-11-01T16:00:00Z" \
 *     --kafka-topic payment-events \
 *     --output rca-report.md
 * </pre>
 */
@SpringBootApplication
public class RcaGeneratorApplication {

    public static void main(String[] args) {
        SpringApplication.run(RcaGeneratorApplication.class, args);
    }
}
