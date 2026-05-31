package com.example.rca.analyzer;

import com.example.rca.model.IncidentBundle;
import com.example.rca.model.RcaReport;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Parses Claude's JSON RCA response into a strongly-typed {@link RcaReport}.
 *
 * <p>Defensive parsing: Claude is instructed to return raw JSON, but we strip any
 * stray markdown fences and tolerate missing optional fields so a slightly malformed
 * response still yields a usable report rather than throwing.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RcaResponseParser {

    private final ObjectMapper objectMapper;

    public RcaReport parse(String rawResponse, IncidentBundle bundle) {
        String cleaned = stripCodeFences(rawResponse);

        try {
            JsonNode root = objectMapper.readTree(cleaned);

            return RcaReport.builder()
                    .incidentId(UUID.randomUUID().toString())
                    .title(text(root, "title"))
                    .severity(text(root, "severity"))
                    .namespace(bundle.getNamespace())
                    .incidentStart(bundle.getStartTime())
                    .incidentEnd(bundle.getEndTime())
                    .affectedServices(bundle.getMetadata() != null
                            ? bundle.getMetadata().toString() : null)
                    .reportGeneratedAt(Instant.now())
                    .executiveSummary(text(root, "executiveSummary"))
                    .timeline(parseTimeline(root.path("timeline")))
                    .rootCause(text(root, "rootCause"))
                    .contributingFactors(parseStringList(root.path("contributingFactors")))
                    .blastRadius(text(root, "blastRadius"))
                    .customerImpact(text(root, "customerImpact"))
                    .keyEvidence(parseEvidence(root.path("keyEvidence")))
                    .immediateActions(parseRecommendations(root.path("immediateActions")))
                    .shortTermActions(parseRecommendations(root.path("shortTermActions")))
                    .longTermActions(parseRecommendations(root.path("longTermActions")))
                    .mttr(text(root, "mttr"))
                    .mttd(text(root, "mttd"))
                    .rawClaudeResponse(rawResponse)
                    .build();

        } catch (Exception e) {
            log.error("Failed to parse Claude RCA response as JSON: {}", e.getMessage());
            // Fallback: return a minimal report wrapping the raw text so nothing is lost
            return RcaReport.builder()
                    .incidentId(UUID.randomUUID().toString())
                    .title("RCA (unstructured — parse failed)")
                    .severity("UNKNOWN")
                    .namespace(bundle.getNamespace())
                    .incidentStart(bundle.getStartTime())
                    .incidentEnd(bundle.getEndTime())
                    .reportGeneratedAt(Instant.now())
                    .executiveSummary("Claude response could not be parsed as structured JSON. "
                            + "See raw response below.")
                    .rawClaudeResponse(rawResponse)
                    .build();
        }
    }

    // ── Field Parsers ──────────────────────────────────────────────────────

    private List<RcaReport.TimelineEntry> parseTimeline(JsonNode node) {
        List<RcaReport.TimelineEntry> entries = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode n : node) {
                entries.add(RcaReport.TimelineEntry.builder()
                        .timestamp(parseInstant(text(n, "timestamp")))
                        .event(text(n, "event"))
                        .source(text(n, "source"))
                        .significance(text(n, "significance"))
                        .build());
            }
        }
        return entries;
    }

    private List<RcaReport.EvidenceItem> parseEvidence(JsonNode node) {
        List<RcaReport.EvidenceItem> items = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode n : node) {
                items.add(RcaReport.EvidenceItem.builder()
                        .source(text(n, "source"))
                        .finding(text(n, "finding"))
                        .relevance(text(n, "relevance"))
                        .build());
            }
        }
        return items;
    }

    private List<RcaReport.Recommendation> parseRecommendations(JsonNode node) {
        List<RcaReport.Recommendation> recs = new ArrayList<>();
        if (node.isArray()) {
            for (JsonNode n : node) {
                recs.add(RcaReport.Recommendation.builder()
                        .action(text(n, "action"))
                        .rationale(text(n, "rationale"))
                        .owner(text(n, "owner"))
                        .priority(text(n, "priority"))
                        .component(text(n, "component"))
                        .build());
            }
        }
        return recs;
    }

    private List<String> parseStringList(JsonNode node) {
        List<String> list = new ArrayList<>();
        if (node.isArray()) {
            node.forEach(n -> list.add(n.asText()));
        }
        return list;
    }

    // ── Utilities ────────────────────────────────────────────────────────────

    private String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isMissingNode() || value.isNull() ? null : value.asText();
    }

    private Instant parseInstant(String value) {
        if (value == null) return null;
        try {
            return Instant.parse(value);
        } catch (Exception e) {
            log.debug("Could not parse timestamp '{}', leaving null", value);
            return null;
        }
    }

    /**
     * Claude is told not to use code fences, but strip them defensively just in case.
     */
    private String stripCodeFences(String raw) {
        if (raw == null) return "{}";
        String trimmed = raw.trim();
        if (trimmed.startsWith("```")) {
            int firstNewline = trimmed.indexOf('\n');
            if (firstNewline > 0) trimmed = trimmed.substring(firstNewline + 1);
            if (trimmed.endsWith("```")) {
                trimmed = trimmed.substring(0, trimmed.length() - 3);
            }
        }
        return trimmed.trim();
    }
}
