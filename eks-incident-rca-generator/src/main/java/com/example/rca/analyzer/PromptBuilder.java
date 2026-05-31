package com.example.rca.analyzer;

import com.example.rca.model.IncidentBundle;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Builds the user prompt sent to Claude for RCA analysis.
 *
 * <p>The prompt strategy:
 * <ol>
 *   <li>Lead with pre-computed metadata so Claude immediately sees the shape of the incident</li>
 *   <li>Provide the raw signals as structured JSON (Claude reasons well over JSON)</li>
 *   <li>End with an explicit output contract (the JSON schema we expect back)</li>
 * </ol>
 *
 * <p>We deliberately keep the most decision-relevant data (metadata, event counts) near the
 * top and bottom of the prompt, where models attend most strongly.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PromptBuilder {

    private static final String OUTPUT_SCHEMA = """
            {
              "title": "<one-line incident title>",
              "severity": "<P1|P2|P3>",
              "executiveSummary": "<3-5 sentences for management>",
              "timeline": [
                {"timestamp": "<ISO-8601>", "event": "<what happened>",
                 "source": "<EKS|Kafka|Oracle|CloudWatch>",
                 "significance": "<TRIGGER|SYMPTOM|RECOVERY>"}
              ],
              "rootCause": "<the single primary root cause>",
              "contributingFactors": ["<factor 1>", "<factor 2>"],
              "blastRadius": "<services/teams/users affected>",
              "customerImpact": "<user-facing impact description>",
              "keyEvidence": [
                {"source": "<where>", "finding": "<what>", "relevance": "<why it matters>"}
              ],
              "immediateActions": [
                {"action": "<do this now>", "rationale": "<why>", "owner": "<team>",
                 "priority": "<HIGH|MEDIUM|LOW>", "component": "<Spring|Kafka|Oracle|EKS|Infra>"}
              ],
              "shortTermActions": [ /* same shape — this sprint */ ],
              "longTermActions": [ /* same shape — roadmap */ ],
              "mttr": "<e.g. 42 minutes>",
              "mttd": "<e.g. 8 minutes>"
            }
            """;

    private final ObjectMapper objectMapper;

    /**
     * Builds the complete analysis prompt for the given incident bundle.
     */
    public String buildAnalysisPrompt(IncidentBundle bundle) {
        StringBuilder prompt = new StringBuilder(8192);

        prompt.append("# INCIDENT DATA BUNDLE\n\n");
        prompt.append("Analyze the following incident and produce a structured RCA.\n\n");

        // ── Section 1: Context ────────────────────────────────────────────────
        prompt.append("## Incident Context\n");
        prompt.append("- Namespace: ").append(bundle.getNamespace()).append("\n");
        prompt.append("- Window start: ").append(bundle.getStartTime()).append("\n");
        prompt.append("- Window end: ").append(bundle.getEndTime()).append("\n\n");

        // ── Section 2: Pre-computed metadata (high-signal, placed early) ──────
        prompt.append("## Pre-Computed Summary\n");
        prompt.append("```json\n");
        prompt.append(toJson(bundle.getMetadata()));
        prompt.append("\n```\n\n");

        // ── Section 3: Raw signals ────────────────────────────────────────────
        appendSection(prompt, "Kubernetes Pod Events", bundle.getPodEvents());
        appendSection(prompt, "Pod Logs (ERROR/WARN)", bundle.getPodLogs());
        appendSection(prompt, "HPA Scaling Events", bundle.getHpaEvents());
        appendSection(prompt, "Kafka Consumer Lag Snapshots", bundle.getKafkaLagSnapshots());
        appendSection(prompt, "Oracle Slow Queries", bundle.getOracleSlowQueries());
        appendSection(prompt, "CloudWatch Alarms", bundle.getCloudWatchAlarms());

        // ── Section 4: Output contract (placed last for strong attention) ─────
        prompt.append("## Required Output\n");
        prompt.append("Respond with ONLY a valid JSON object matching this exact schema. ");
        prompt.append("Do not include markdown code fences or any text outside the JSON:\n\n");
        prompt.append(OUTPUT_SCHEMA);

        return prompt.toString();
    }

    private void appendSection(StringBuilder prompt, String title, Object data) {
        if (data == null) return;
        prompt.append("## ").append(title).append("\n");
        prompt.append("```json\n");
        prompt.append(toJson(data));
        prompt.append("\n```\n\n");
    }

    private String toJson(Object obj) {
        try {
            return objectMapper.writerWithDefaultPrettyPrinter().writeValueAsString(obj);
        } catch (JsonProcessingException e) {
            log.warn("Failed to serialize bundle section to JSON: {}", e.getMessage());
            return "{}";
        }
    }
}
