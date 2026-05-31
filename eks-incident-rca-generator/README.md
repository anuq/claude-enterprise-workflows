# EKS Incident RCA Generator

A Claude-powered command-line tool that automatically generates a structured **Root Cause Analysis (RCA)** for incidents in EKS-based Spring Boot microservice environments.

It aggregates incident signals from across your stack — Kubernetes pod events, application logs, HPA scaling history, Kafka consumer lag, and Oracle slow queries — then uses Anthropic's Claude to correlate them, establish a timeline, identify the root cause, and produce prioritized remediation recommendations.

## Built for locked-down enterprises

Not every enterprise allows outbound calls to public LLM APIs, and not every host with infrastructure access is allowed on the internet. This tool is designed for those constraints:

- **Pluggable LLM backend.** Claude is reached through one of three backends, selected by config: an **internal LLM gateway/proxy** (the default — for orgs that route all model traffic through an approved internal endpoint), the **direct Anthropic API** (for environments with egress), or a fully **offline** mode (writes the prompt to a file for manual paste into an approved Claude interface).
- **Split collection from analysis.** Run `collect` on a host that has cluster/Kafka/Oracle access but no internet — it emits a portable bundle file and makes zero LLM calls. Run `analyze` on a separate host that has gateway access but no infrastructure credentials. Or run `rca` to do both at once when a single host can.
- **No secrets in config.** API keys and DB passwords are read from environment variables at runtime; the bundle file is plain JSON so it can be inspected or redacted before analysis.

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
                  │  │  LlmClient     │  │ ──► gateway | anthropic | offline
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

The `LlmClient` interface decouples the analyzer from how Claude is reached. `GatewayLlmClient` (default) speaks plain HTTP to an internal proxy; `AnthropicApiLlmClient` uses the official SDK for direct egress; `OfflineLlmClient` writes the prompt to a file for air-gapped manual analysis. The backend is chosen by `LLM_BACKEND` and constructed by `LlmClientFactory`.

Each collector is **best-effort**: if one source is unavailable (e.g. Oracle unreachable), the pipeline continues with a partial bundle and still produces a useful RCA.

## Prerequisites

- Java 21+
- Maven 3.9+
- One reachable LLM backend: an internal gateway URL+token, an Anthropic API key, or neither (offline mode)
- Access to the target EKS cluster (kubeconfig or in-cluster service account) — on the collection host
- Kafka bootstrap endpoint reachable from the collection host
- (Optional) Oracle read-only credentials with `SELECT` on `V$SQL` / `V$SESSION`

## Configuration

All configuration is via environment variables (see `src/main/resources/application.yml`).

### LLM backend (choose one via `LLM_BACKEND`)

| `LLM_BACKEND` | When to use | Key variables |
|---|---|---|
| `gateway` (default) | Org routes model traffic through an internal proxy | `LLM_GATEWAY_URL`, `LLM_GATEWAY_TOKEN`, `LLM_WIRE_FORMAT` |
| `anthropic` | Direct egress to `api.anthropic.com` is permitted | `ANTHROPIC_API_KEY` |
| `offline` | Air-gapped; no LLM endpoint reachable | `LLM_PROMPT_OUT` (where the prompt is written) |

Gateway specifics:

| Variable | Purpose |
|---|---|
| `LLM_GATEWAY_URL` | Full gateway endpoint, e.g. `https://llm-gateway.corp.internal/v1/messages` |
| `LLM_GATEWAY_TOKEN` | Auth token (env-var name is configurable) |
| `LLM_WIRE_FORMAT` | `ANTHROPIC_MESSAGES` (default) or `OPENAI_CHAT` — match what your gateway expects |
| `LLM_AUTH_SCHEME` | `bearer` (default), `x-api-key`, or `header` |
| `LLM_MODEL` | Model id as recognized by the gateway |

The gateway client uses the plain JDK HTTP client (no vendor SDK on this path) and honors standard `HTTP_PROXY` / `HTTPS_PROXY` environment variables. Extra headers some gateways require (tenant id, cost center, etc.) can be set under `rca.llm.gateway.extra-headers` in `application.yml`.

### Infrastructure sources

| Variable | Purpose |
|---|---|
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka/MSK bootstrap servers |
| `KAFKA_SECURITY_PROTOCOL` | `PLAINTEXT` or `SASL_SSL` (MSK + IAM) |
| `KUBECONFIG_PATH` | Path to kubeconfig (omit for in-cluster) |
| `ORACLE_ENABLED` | `false` to skip Oracle collection |
| `ORACLE_JDBC_URL` | Oracle JDBC URL |
| `ORACLE_USERNAME` / `ORACLE_PASSWORD` | Oracle read-only credentials |

> **Security note:** No secrets are stored in config files. Tokens and passwords are read from the environment at runtime.

## Execution modes

The tool has three subcommands. The split between `collect` and `analyze` is what makes it work across a network boundary.

```
┌─────────────────────┐         bundle.json          ┌─────────────────────┐
│  Collection host    │  ──────────────────────────► │   Analysis host     │
│  (cluster/Kafka/    │   (portable, plain JSON,      │  (LLM gateway       │
│   Oracle access,    │    no secrets if redacted)    │   access, no infra  │
│   NO internet)      │                               │   credentials)      │
│                     │                               │                     │
│  rca-generator      │                               │  rca-generator      │
│    collect          │                               │    analyze          │
└─────────────────────┘                               └─────────────────────┘

         …or, when one host can reach both:  rca-generator rca
```

## Build & Run

```bash
# Build
mvn clean package

# ── Single-host: collect + analyze in one step ──────────────────────────────
LLM_BACKEND=gateway \
LLM_GATEWAY_URL=https://llm-gateway.corp.internal/v1/messages \
LLM_GATEWAY_TOKEN=*** \
java -jar target/eks-incident-rca-generator-1.1.0-SNAPSHOT.jar rca \
    --namespace payments \
    --start 2024-11-01T14:00:00Z \
    --end   2024-11-01T16:00:00Z \
    --kafka-topic payment-events \
    --output rca-report.md

# ── Split mode ──────────────────────────────────────────────────────────────
# On the collection host (no internet needed):
java -jar target/...jar collect \
    --namespace payments \
    --start 2024-11-01T14:00:00Z --end 2024-11-01T16:00:00Z \
    --bundle incident-bundle.json

# Move incident-bundle.json to the analysis host, then:
LLM_BACKEND=gateway LLM_GATEWAY_URL=... LLM_GATEWAY_TOKEN=*** \
java -jar target/...jar analyze \
    --bundle incident-bundle.json \
    --output rca-report.md

# ── Offline / air-gapped ─────────────────────────────────────────────────────
# 1) Collect normally. 2) Generate the prompt file:
LLM_BACKEND=offline java -jar target/...jar analyze \
    --bundle incident-bundle.json
# 3) Paste rca-prompt.txt into an approved Claude interface, save the reply, then:
java -jar target/...jar analyze \
    --bundle incident-bundle.json \
    --from-response claude-reply.json \
    --output rca-report.md

# Or use the helper script
./scripts/run-rca.sh rca     payments 2024-11-01T14:00:00Z 2024-11-01T16:00:00Z payment-events
./scripts/run-rca.sh collect payments 2024-11-01T14:00:00Z 2024-11-01T16:00:00Z
./scripts/run-rca.sh analyze incident-bundle.json rca-report.md
```

## CLI options

`collect` and `rca` share: `-n/--namespace` (required), `-s/--start` (required), `-e/--end` (required), `-t/--kafka-topic` (optional).

- `collect` adds `-b/--bundle` (output bundle path).
- `analyze` takes `-b/--bundle` (input), `-o/--output` (report path), and optional `--from-response` (parse an externally-produced model reply instead of calling the backend).
- `rca` adds `-o/--output` (report path).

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
- The Anthropic Java SDK is only exercised on the `anthropic` backend. Gateway and offline deployments never initialize it (though it remains on the classpath). Verify the SDK artifact version and model id in `pom.xml` / config against current Anthropic releases before publishing.
- Token usage scales with log volume; the Kubernetes collector caps log lines per pod and samples pods to keep prompts bounded.
- The bundle file is plain JSON and may contain log excerpts. If your data-handling policy requires it, redact the bundle between `collect` and `analyze`.
- This produces a **draft** RCA. A human engineer should always review before publishing.
