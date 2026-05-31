package com.example.rca.service;

import com.example.rca.analyzer.ClaudeRcaAnalyzer;
import com.example.rca.collector.KafkaCollector;
import com.example.rca.collector.KubernetesCollector;
import com.example.rca.collector.OracleCollector;
import com.example.rca.model.IncidentBundle;
import com.example.rca.model.RcaReport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Instant;

/**
 * Top-level orchestrator for the RCA workflow.
 *
 * <p>Pipeline:
 * <pre>
 *   collect (EKS + Kafka + Oracle)  →  compute metadata  →  analyze with Claude  →  RcaReport
 * </pre>
 *
 * <p>Each collector is best-effort: if one signal source is unavailable (e.g. Oracle
 * unreachable), the pipeline continues with whatever signals it could gather. A partial
 * bundle still produces a useful RCA.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RcaService {

    private final KubernetesCollector kubernetesCollector;
    private final KafkaCollector kafkaCollector;
    private final OracleCollector oracleCollector;
    private final ClaudeRcaAnalyzer claudeAnalyzer;

    /**
     * Runs the full RCA pipeline for an incident window: collect, then analyze.
     *
     * @param namespace   Kubernetes namespace under investigation
     * @param startTime   incident window start
     * @param endTime     incident window end
     * @param kafkaTopic  optional topic to focus Kafka lag collection (null = all)
     * @return structured RCA report ready for rendering
     */
    public RcaReport generateRca(String namespace,
                                 Instant startTime,
                                 Instant endTime,
                                 String kafkaTopic) {

        IncidentBundle bundle = collectSignals(namespace, startTime, endTime, kafkaTopic);
        return analyzeBundle(bundle);
    }

    /**
     * Collection-only phase. Gathers signals from all sources into an {@link IncidentBundle}
     * without making any LLM call. Safe to run on a locked-down host with no outbound internet.
     */
    public IncidentBundle collectSignals(String namespace,
                                         Instant startTime,
                                         Instant endTime,
                                         String kafkaTopic) {

        log.info("════════════════════════════════════════════════════════════");
        log.info(" SIGNAL COLLECTION START");
        log.info("   namespace = {}", namespace);
        log.info("   window    = {} -> {}", startTime, endTime);
        log.info("   kafkaTopic= {}", kafkaTopic != null ? kafkaTopic : "<all>");
        log.info("════════════════════════════════════════════════════════════");

        IncidentBundle.IncidentBundleBuilder builder = IncidentBundle.builder()
                .namespace(namespace)
                .startTime(startTime)
                .endTime(endTime);

        collectQuietly("Kubernetes", () ->
                kubernetesCollector.collect(builder, namespace, startTime, endTime));

        collectQuietly("Kafka", () ->
                kafkaCollector.collect(builder, kafkaTopic));

        collectQuietly("Oracle", () ->
                oracleCollector.collect(builder, startTime, endTime));

        IncidentBundle bundle = builder.build();
        log.info("Signal collection complete for namespace={}", namespace);
        return bundle;
    }

    /**
     * Analysis-only phase. Takes a previously-collected bundle and runs it through the
     * configured LLM backend. Safe to run on a host with LLM gateway access but no infra
     * credentials.
     */
    public RcaReport analyzeBundle(IncidentBundle bundle) {
        log.info("Handing bundle to LLM backend for analysis (namespace={})...",
                bundle.getNamespace());
        RcaReport report = claudeAnalyzer.analyze(bundle);

        log.info("════════════════════════════════════════════════════════════");
        log.info(" RCA ANALYSIS COMPLETE — severity={} incidentId={}",
                report.getSeverity(), report.getIncidentId());
        log.info("════════════════════════════════════════════════════════════");
        return report;
    }

    /**
     * Runs a collector, logging and swallowing any failure so the pipeline continues.
     */
    private void collectQuietly(String sourceName, Runnable collector) {
        try {
            collector.run();
        } catch (Exception e) {
            log.error("Collector '{}' failed (continuing with partial data): {}",
                    sourceName, e.getMessage());
        }
    }
}
