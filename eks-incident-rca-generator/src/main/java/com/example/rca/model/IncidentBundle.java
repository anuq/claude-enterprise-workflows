package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;
import java.util.List;

/**
 * Aggregated snapshot of all incident signals collected from EKS, Kafka, and Oracle.
 * This is the primary input handed to Claude for RCA analysis.
 *
 * <p>{@code @Jacksonized} makes the Lombok builder usable for JSON deserialization, which is
 * required for the split collect/analyze workflow where the bundle is persisted to disk.
 */
@Data
@Builder
@Jacksonized
public class IncidentBundle {

    /** The Kubernetes namespace under investigation */
    private String namespace;

    /** Incident time window */
    private Instant startTime;
    private Instant endTime;

    /** Kubernetes pod events (OOMKilled, CrashLoopBackOff, Evicted, etc.) */
    private List<PodEvent> podEvents;

    /** Raw log lines collected from pods during the incident window */
    private List<PodLogEntry> podLogs;

    /** HPA scaling decisions and metrics during the window */
    private List<HpaEvent> hpaEvents;

    /** Kafka consumer group lag snapshots per group/topic/partition */
    private List<KafkaLagSnapshot> kafkaLagSnapshots;

    /** Oracle slow queries captured via V$SQL during the window */
    private List<OracleSlowQuery> oracleSlowQueries;

    /** Optional: AWS CloudWatch alarms that fired during the window */
    private List<CloudWatchAlarm> cloudWatchAlarms;

    /** Summary metadata computed before sending to Claude */
    private IncidentMetadata metadata;
}
