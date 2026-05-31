package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;
import java.util.Map;

// ─── Kubernetes Models ────────────────────────────────────────────────────────

/**
 * A Kubernetes pod-level event (OOMKilled, CrashLoopBackOff, Evicted, Pending, etc.)
 */
@Data
@Builder
@Jacksonized
class PodEvent {
    private String podName;
    private String containerName;
    private String reason;          // OOMKilled, CrashLoopBackOff, Evicted, BackOff
    private String message;
    private Instant timestamp;
    private int restartCount;
    private String nodeName;
    private Long memoryLimitBytes;
    private Long memoryUsageBytes;  // at time of OOM, if available
}

/**
 * A single log line from a pod container during the incident window.
 */
@Data
@Builder
@Jacksonized
class PodLogEntry {
    private String podName;
    private String containerName;
    private Instant timestamp;
    private String level;           // ERROR, WARN, INFO
    private String message;
    private String traceId;         // extracted from MDC if present
    private String spanId;
}

/**
 * A Horizontal Pod Autoscaler scaling event.
 */
@Data
@Builder
@Jacksonized
class HpaEvent {
    private String hpaName;
    private String targetDeployment;
    private Instant timestamp;
    private int previousReplicas;
    private int desiredReplicas;
    private int currentReplicas;
    private String scaleReason;     // e.g. "cpu utilization 85% > 70% threshold"
    private Map<String, String> metrics; // metric name -> value at time of scaling
}

// ─── Kafka Models ────────────────────────────────────────────────────────────

/**
 * A point-in-time snapshot of Kafka consumer group lag.
 */
@Data
@Builder
@Jacksonized
class KafkaLagSnapshot {
    private String consumerGroup;
    private String topic;
    private int partition;
    private long currentOffset;
    private long logEndOffset;
    private long lag;               // logEndOffset - currentOffset
    private Instant capturedAt;
    private String assignedMemberId;
}

// ─── Oracle Models ───────────────────────────────────────────────────────────

/**
 * A slow or resource-intensive query captured from Oracle V$SQL.
 */
@Data
@Builder
@Jacksonized
class OracleSlowQuery {
    private String sqlId;
    private String sqlText;         // first 200 chars
    private long elapsedTimeMicros;
    private long cpuTimeMicros;
    private long bufferGets;
    private long diskReads;
    private long executions;
    private long rowsProcessed;
    private Instant lastActiveTime;
    private String parsingSchemaName;
    private String module;          // usually Spring app name from connection pool
}

// ─── AWS Models ──────────────────────────────────────────────────────────────

/**
 * A CloudWatch alarm that fired during the incident window.
 */
@Data
@Builder
@Jacksonized
class CloudWatchAlarm {
    private String alarmName;
    private String alarmDescription;
    private String state;           // ALARM, OK, INSUFFICIENT_DATA
    private String previousState;
    private Instant stateChangedAt;
    private String metricName;
    private String namespace;
    private double threshold;
    private double actualValue;
}

// ─── Metadata ────────────────────────────────────────────────────────────────

/**
 * Pre-computed summary statistics added to the bundle before sending to Claude.
 * Helps Claude focus on the most significant signals without counting itself.
 */
@Data
@Builder
@Jacksonized
class IncidentMetadata {
    private int totalPodRestarts;
    private int oomKilledCount;
    private int crashLoopCount;
    private long maxKafkaLagObserved;
    private String highestLagConsumerGroup;
    private int errorLogCount;
    private int warnLogCount;
    private int scaleOutEvents;
    private int scaleInEvents;
    private int slowQueriesCount;
    private long maxQueryElapsedMs;
    private String affectedServices;   // comma-separated unique service names from pod names
    private String incidentSeverity;   // P1/P2/P3 — auto-derived from signals
}
