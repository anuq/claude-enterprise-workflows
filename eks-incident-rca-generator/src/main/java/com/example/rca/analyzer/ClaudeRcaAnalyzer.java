package com.example.rca.analyzer;

import com.anthropic.sdk.Anthropic;
import com.anthropic.sdk.models.Message;
import com.anthropic.sdk.models.MessageCreateParams;
import com.anthropic.sdk.models.Model;
import com.example.rca.config.RcaProperties;
import com.example.rca.model.IncidentBundle;
import com.example.rca.model.RcaReport;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.UUID;

/**
 * Core Claude-powered RCA analyzer.
 *
 * <p>Orchestrates the two-phase Claude interaction:
 * <ol>
 *   <li><b>Signal Analysis</b> — Claude identifies patterns, correlations, and anomalies
 *       across all input sources (EKS, Kafka, Oracle, CloudWatch)</li>
 *   <li><b>RCA Synthesis</b> — Claude produces a structured RCA document with timeline,
 *       root cause, blast radius, and prioritized recommendations</li>
 * </ol>
 *
 * <p>The prompt is crafted with deep Spring/Kafka/Oracle/EKS domain context so Claude
 * reasons as a senior SRE with enterprise Java expertise, not as a generic assistant.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ClaudeRcaAnalyzer {

    private static final String SYSTEM_PROMPT = """
            You are a senior Site Reliability Engineer with 15+ years of experience supporting
            enterprise Java applications built on Spring Boot microservices, Apache Kafka,
            Oracle Database, and AWS EKS (Elastic Kubernetes Service).

            Your task is to analyze an incident data bundle and produce a structured Root Cause
            Analysis (RCA) document. The bundle contains:
            - Kubernetes pod events (OOMKilled, CrashLoopBackOff, Evicted, etc.)
            - Pod application logs (ERROR and WARN level) with trace IDs
            - Horizontal Pod Autoscaler (HPA) scaling history
            - Kafka consumer group lag snapshots per topic/partition
            - Oracle slow queries from V$SQL
            - AWS CloudWatch alarms

            When analyzing:
            1. CORRELATE signals across systems — an OOMKilled pod often causes Kafka lag,
               which can cause Oracle connection pool exhaustion downstream.
            2. ESTABLISH a timeline — order events to find the triggering event vs symptoms.
            3. IDENTIFY the root cause vs contributing factors. There is usually one root cause
               and several amplifying conditions.
            4. BE SPECIFIC — reference actual pod names, consumer groups, SQL IDs, metric values
               from the data. Generic advice is not acceptable.
            5. PRIORITIZE recommendations by impact and urgency.

            Common root cause patterns to check:
            - Memory leak in Spring service → OOMKilled → Kafka consumer rebalance storm → lag spike
            - Oracle lock contention from non-idempotent Kafka consumer → duplicate inserts
            - HPA scaling too slow → pod overload → cascading failure
            - Spring connection pool exhaustion (HikariCP) under load after pod restart
            - Missing Kafka consumer max.poll.records tuning → session timeout → rebalance loop
            - JVM GC pressure causing Kafka heartbeat miss → partition reassignment

            Output ONLY valid JSON matching the RcaReportJson schema. No prose outside the JSON.
            """;

    private final Anthropic anthropicClient;
    private final RcaProperties properties;
    private final ObjectMapper objectMapper;
    private final PromptBuilder promptBuilder;
    private final RcaResponseParser responseParser;

    /**
     * Analyzes the incident bundle and returns a structured RCA report.
     *
     * @param bundle aggregated incident signals from all collectors
     * @return fully parsed and structured RCA report
     */
    public RcaReport analyze(IncidentBundle bundle) {
        log.info("Starting Claude RCA analysis for namespace={} window=[{} -> {}]",
                bundle.getNamespace(), bundle.getStartTime(), bundle.getEndTime());

        // Phase 1: Build the analysis prompt
        String userPrompt = promptBuilder.buildAnalysisPrompt(bundle);

        log.debug("Built analysis prompt ({} chars)", userPrompt.length());

        // Phase 2: Call Claude
        String rawResponse = callClaude(userPrompt);

        // Phase 3: Parse structured response into RcaReport
        RcaReport report = responseParser.parse(rawResponse, bundle);

        log.info("RCA analysis complete: severity={} rootCause={}",
                report.getSeverity(),
                report.getRootCause() != null
                        ? report.getRootCause().substring(0, Math.min(80, report.getRootCause().length()))
                        : "not identified");

        return report;
    }

    // ── Claude API Interaction ────────────────────────────────────────────────

    private String callClaude(String userPrompt) {
        log.info("Calling Claude API (model={})", properties.getClaude().getModel());

        try {
            MessageCreateParams params = MessageCreateParams.builder()
                    .model(Model.CLAUDE_SONNET_4_5)
                    .maxTokens(properties.getClaude().getMaxTokens())
                    .system(SYSTEM_PROMPT)
                    .addUserMessage(userPrompt)
                    .build();

            Message response = anthropicClient.messages().create(params);

            String content = response.content().stream()
                    .filter(block -> block.type().toString().equals("text"))
                    .map(block -> block.text().orElse(""))
                    .reduce("", String::concat);

            log.info("Claude response received: inputTokens={} outputTokens={}",
                    response.usage().inputTokens(),
                    response.usage().outputTokens());

            return content;

        } catch (Exception e) {
            log.error("Claude API call failed: {}", e.getMessage(), e);
            throw new RcaAnalysisException("Claude API call failed: " + e.getMessage(), e);
        }
    }
}
