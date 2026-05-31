# EKS Incident RCA Generator

A Claude-powered command-line tool that automatically generates a structured **Root Cause Analysis (RCA)** for incidents in EKS-based Spring Boot microservice environments.

It aggregates incident signals from across your stack — Kubernetes pod events, application logs, HPA scaling history, Kafka consumer lag, and Oracle slow queries — then uses Anthropic's Claude to correlate them, establish a timeline, identify the root cause, and produce prioritized remediation recommendations.

## Why this exists

During a production incident, an on-call engineer spends the first 30–60 minutes manually correlating signals across four or five different consoles: `kubectl`, the Kafka lag dashboard, the Oracle AWR/V$SQL views, CloudWatch, and a wall of pod logs. The hard part isn't reading any single source — it's **correlating them** to find which event was the trigger versus which were downstream symptoms.

This tool does that correlation work. It collects the raw signals, hands them to Claude with senior-SRE domain context, and produces a draft RCA the engineer can refine and attach to the incident ticket.

## What it analyzes

| Source | Signals collected |
|---|---|
| **Kubernetes / EKS** | OOMKilled, CrashLoopBackOff, Evicted events; ERROR/WARN pod logs; HPA scaling history |
| **Kafka** | Consumer group lag per topic/partition (via AdminClient) |
| **Oracle** | Top slow queries from `V$SQL`; blocking sessions from `V$SESSION` |
| **CloudWatch** | Alarms that fired during the incident window |

## Architecture

```
                  ┌─────────────────────┐
                  │      RcaCommand      │  (picocli CLI)
                  └──────────┬──────────┘
                             │
                  ┌──────────▼──────────┐
                  │      RcaService      │  (orchestrator)
                  └──────────┬──────────┘
        ┌────────────────────┼────────────────────┐
        │                    │                    │
┌───────▼───────┐  ┌─────────▼────────┐  ┌────────▼────────┐
│  Kubernetes   │  │      Kafka       │  │     Oracle      │
│   Collector   │  │    Collector     │  │    Collector    │
└───────┬───────┘  └─────────┬────────┘  └────────┬────────┘
        └────────────────────┼────────────────────┘
                             │  IncidentBundle
                  ┌──────────▼──────────┐
                  │  ClaudeRcaAnalyzer   │
                  │  ┌────────────────┐  │
                  │  │  PromptBuilder │  │
                  │  └────────────────┘  │
                  │  ┌────────────────┐  │
                  │  │ Anthropic SDK  │  │ ──► Claude
                  │  └────────────────┘  │
                  │  ┌────────────────┐  │
                  │  │ ResponseParser │  │
                  │  └────────────────┘  │
                  └──────────┬──────────┘
                             │  RcaReport
                  ┌──────────▼──────────┐
                  │  MarkdownGenerator   │ ──► rca-report.md
                  └─────────────────────┘
```

Each collector is **best-effort**: if one source is unavailable (e.g. Oracle unreachable), the pipeline continues with a partial bundle and still produces a useful RCA.

## Prerequisites

- Java 21+
- Maven 3.9+
- An Anthropic API key
- Access to the target EKS cluster (kubeconfig or in-cluster service account)
- Kafka bootstrap endpoint reachable from where you run the tool
- (Optional) Oracle read-only credentials with `SELECT` on `V$SQL` / `V$SESSION`

## Configuration

All configuration is via environment variables (see `src/main/resources/application.yml`):

| Variable | Purpose |
|---|---|
| `ANTHROPIC_API_KEY` | Anthropic API key (required) |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka/MSK bootstrap servers |
| `KAFKA_SECURITY_PROTOCOL` | `PLAINTEXT` or `SASL_SSL` (MSK + IAM) |
| `KUBECONFIG_PATH` | Path to kubeconfig (omit for in-cluster) |
| `ORACLE_ENABLED` | `false` to skip Oracle collection |
| `ORACLE_JDBC_URL` | Oracle JDBC URL |
| `ORACLE_USERNAME` / `ORACLE_PASSWORD` | Oracle read-only credentials |

> **Security note:** No secrets are stored in config files. The Anthropic key and Oracle password are read from the environment at runtime.

## Build & Run

```bash
# Build
mvn clean package

# Run via the jar
java -jar target/eks-incident-rca-generator-1.0.0-SNAPSHOT.jar rca \
    --namespace payments \
    --start 2024-11-01T14:00:00Z \
    --end   2024-11-01T16:00:00Z \
    --kafka-topic payment-events \
    --output rca-report.md

# Or use the helper script
./scripts/run-rca.sh payments 2024-11-01T14:00:00Z 2024-11-01T16:00:00Z payment-events
```

## CLI options

| Option | Description |
|---|---|
| `-n, --namespace` | Kubernetes namespace to investigate (required) |
| `-s, --start` | Incident window start, ISO-8601 (required) |
| `-e, --end` | Incident window end, ISO-8601 (required) |
| `-t, --kafka-topic` | Focus Kafka lag collection on one topic (optional) |
| `-o, --output` | Output Markdown path (default `rca-report.md`) |

## Example

See [`docs/examples/`](docs/examples/) for:
- A synthetic input bundle: [`sample-inputs/incident-bundle-payments.json`](docs/examples/sample-inputs/incident-bundle-payments.json)
- The kind of RCA Claude produces: [`sample-outputs/rca-report-payments.md`](docs/examples/sample-outputs/rca-report-payments.md)

## How Claude is prompted

The analyzer gives Claude a **senior-SRE system prompt** establishing domain expertise across Spring, Kafka, Oracle, and EKS, plus a catalogue of common cross-system failure patterns (memory leak → OOM → rebalance storm → lag spike; non-idempotent consumer → Oracle lock contention; HikariCP exhaustion after pod restart; etc.).

The incident bundle is serialized to JSON with pre-computed metadata placed up front so Claude has high-signal anchors. The output contract is a strict JSON schema, parsed defensively by `RcaResponseParser` (with a fallback path if the model returns anything unexpected).

## Testing

```bash
mvn test
```

Unit tests cover the JSON response parsing (including malformed-response fallback) and the severity-derivation heuristics.

## Limitations & notes

- The collectors include intentional placeholders where mapping raw client objects (Fabric8 `Event`, Kafka offsets, Oracle rows) to the typed models is sketched rather than fully wired. These are marked in-code and are the natural first extension point.
- Token usage scales with log volume; the Kubernetes collector caps log lines per pod and samples pods to keep prompts bounded.
- This produces a **draft** RCA. A human engineer should always review before publishing.
