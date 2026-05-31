# Claude Enterprise Workflows

A collection of practical, production-minded workflows that apply **Claude** to the daily realities of enterprise Java engineering — Spring Boot microservices, Apache Kafka, Oracle, and AWS EKS.

Each workflow is a self-contained module solving a real problem an experienced engineer faces in build, support, and on-call work. They're designed to be genuinely runnable, not toy demos.

## Workflows

| Workflow | Status | What it does |
|---|---|---|
| [**eks-incident-rca-generator**](eks-incident-rca-generator/) | ✅ Available | Aggregates EKS pod events, logs, HPA history, Kafka lag, and Oracle slow queries, then uses Claude to produce a structured Root Cause Analysis document. |
| oracle-explain-plan-advisor | 🔜 Planned | Interprets Oracle execution plans, flags full table scans / missing indexes, and recommends SQL tuning. |
| kafka-dlq-analyst | 🔜 Planned | Reads a Dead Letter Queue, classifies failure reasons, and suggests remediation + replay strategy. |
| spring-pr-reviewer | 🔜 Planned | GitHub Actions workflow that reviews Spring Boot PRs for transaction, thread-safety, and Kafka consumer pitfalls. |
| kafka-schema-impact-analyzer | 🔜 Planned | Analyzes Avro/Protobuf schema diffs for breaking changes and downstream consumer impact. |

> The first workflow is fully built out as the flagship example. The rest are planned modules — this repo is structured as a monorepo so they can be added over time without restructuring.

## Repository structure

```
claude-enterprise-workflows/
├── README.md                        # you are here
├── CLAUDE.md                        # guidance for working in this repo with Claude Code
├── LICENSE
├── .github/workflows/ci.yml         # CI builds & tests each module
└── eks-incident-rca-generator/      # flagship workflow (Java 21 + Spring Boot)
    ├── README.md
    ├── pom.xml
    ├── src/
    ├── docs/examples/
    └── scripts/
```

## Design principles

These workflows share a common philosophy:

1. **Domain context over generic prompting.** Claude is given senior-engineer system prompts with real Spring/Kafka/Oracle/EKS failure patterns, so its reasoning reflects the stack — not generic advice.
2. **Works in locked-down enterprises.** The LLM backend is pluggable (internal gateway/proxy, direct API, or fully offline), and signal collection is decoupled from analysis so a host with infrastructure access never needs outbound internet.
3. **Best-effort signal collection.** A missing data source degrades gracefully rather than failing the whole run.
4. **Structured output contracts.** Claude is asked for strict JSON, parsed defensively so a slightly off response still yields a usable result.
5. **Human-in-the-loop.** Every output is a *draft* for an engineer to review — these tools accelerate judgment, they don't replace it.
6. **Secrets stay in the environment.** No API keys, gateway tokens, or DB passwords in config files.

## Tech stack

- Java 21, Spring Boot 3.2
- [Anthropic Java SDK](https://github.com/anthropics/anthropic-sdk-java)
- Fabric8 Kubernetes client, Kafka AdminClient, Oracle JDBC
- picocli for CLI, FreeMarker for templating

## Getting started

Each module has its own README with build and run instructions. Start with the flagship:

```bash
cd eks-incident-rca-generator
mvn clean package
cat README.md
```

## Contributing a new workflow

1. Create a new top-level module directory.
2. Add it to the workflow table above.
3. Add a build job to `.github/workflows/ci.yml`.
4. Include a module `README.md` and a `docs/examples/` folder with sample input/output.

## License

See [LICENSE](LICENSE).
