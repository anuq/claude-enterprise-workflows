package com.example.rca.model;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

/**
 * Structured RCA report produced by Claude and rendered to Markdown/HTML.
 */
@Data
@Builder
public class RcaReport {

    // ── Header ──────────────────────────────────────────────────────────────
    private String incidentId;          // auto-generated UUID
    private String title;               // Claude-generated one-line title
    private String severity;            // P1 / P2 / P3
    private Instant incidentStart;
    private Instant incidentEnd;
    private String namespace;
    private String affectedServices;
    private Instant reportGeneratedAt;

    // ── Executive Summary ───────────────────────────────────────────────────
    private String executiveSummary;    // 3-5 sentence summary for management

    // ── Timeline ────────────────────────────────────────────────────────────
    private List<TimelineEntry> timeline;

    // ── Root Cause Analysis ─────────────────────────────────────────────────
    private String rootCause;           // primary root cause identified
    private List<String> contributingFactors;

    // ── Impact Assessment ───────────────────────────────────────────────────
    private String blastRadius;         // services/teams/users affected
    private String customerImpact;

    // ── Evidence ────────────────────────────────────────────────────────────
    private List<EvidenceItem> keyEvidence;

    // ── Recommendations ─────────────────────────────────────────────────────
    private List<Recommendation> immediateActions;      // fix now
    private List<Recommendation> shortTermActions;      // this sprint
    private List<Recommendation> longTermActions;       // roadmap items

    // ── Metrics ─────────────────────────────────────────────────────────────
    private String mttr;                // Mean Time to Resolve
    private String mttd;                // Mean Time to Detect

    // ── Raw Claude output (for debugging / audit) ────────────────────────────
    private String rawClaudeResponse;
    private String modelUsed;
    private int promptTokens;
    private int completionTokens;

    @Data
    @Builder
    public static class TimelineEntry {
        private Instant timestamp;
        private String event;
        private String source;       // "EKS", "Kafka", "Oracle", "CloudWatch"
        private String significance; // "TRIGGER", "SYMPTOM", "RECOVERY"
    }

    @Data
    @Builder
    public static class EvidenceItem {
        private String source;       // e.g. "Pod payment-service-7d9f6 logs"
        private String finding;      // what was found
        private String relevance;    // why it matters for the RCA
    }

    @Data
    @Builder
    public static class Recommendation {
        private String action;
        private String rationale;
        private String owner;        // team/role responsible
        private String priority;     // HIGH / MEDIUM / LOW
        private String component;    // Spring config / Kafka / Oracle / EKS / Infra
    }
}
