# CLAUDE.md

Guidance for working in this repository with Claude Code.

## Repository overview

This is a **monorepo** of Claude-powered workflows for enterprise Java engineering. Each top-level directory is an independent module. The flagship module is `eks-incident-rca-generator`.

## Modules

- `eks-incident-rca-generator/` — Java 21 / Spring Boot CLI that generates incident RCAs using Claude. This is the only fully-built module; others are planned.

## Build & test

Each module builds independently with Maven:

```bash
cd eks-incident-rca-generator
mvn clean verify          # build + run tests
mvn test                  # tests only
mvn clean package         # produce the runnable jar
```

CI (`.github/workflows/ci.yml`) runs `mvn -B clean verify` per module on push and PR.

## Conventions

- **Java 21**, Spring Boot 3.2, Lombok for boilerplate.
- Package root: `com.example.rca` (rename to your org's package before publishing).
- Collectors live in `collector/`, LLM backends in `llm/`, Claude prompt/parse in `analyzer/`, orchestration in `service/`, output rendering in `report/`, CLI in `cli/`.
- Secrets (`LLM_GATEWAY_TOKEN`, `ANTHROPIC_API_KEY`, `ORACLE_PASSWORD`) are read from the environment — never commit them.

## LLM backends

The analyzer depends on the `LlmClient` interface, never on a vendor SDK directly. Three implementations live in `llm/`:

- `GatewayLlmClient` (default) — plain JDK HTTP to an internal proxy; supports Anthropic-messages and OpenAI-chat wire formats.
- `AnthropicApiLlmClient` — direct Anthropic SDK; only used when `LLM_BACKEND=anthropic`.
- `OfflineLlmClient` — writes the prompt to a file for air-gapped manual analysis.

`LlmClientFactory` selects the implementation from `rca.llm.backend`. When adding a new backend (e.g. a dedicated AWS Bedrock client), implement `LlmClient`, add a case to the factory, and add a config sub-block to `RcaProperties.Llm`.

## Execution modes

Three picocli subcommands under `RootCommand`: `collect` (no LLM call), `analyze` (LLM call or `--from-response`), and `rca` (both). The collect/analyze split exists so a host with infra access but no internet can hand a bundle file to a host with LLM access but no infra credentials.

## Known extension points (good first tasks)

The collectors contain intentional placeholders where raw client objects are mapped to the typed domain models. Search for these markers:

- `KubernetesCollector` — wire Fabric8 `Event`/`Pod`/`HPA` objects to `PodEvent`/`PodLogEntry`/`HpaEvent` builders.
- `KafkaCollector` — replace the `Map.of(...)` placeholder with `KafkaLagSnapshot.builder()`.
- `OracleCollector` — map JDBC rows to `OracleSlowQuery.builder()`.

When fully wiring these, note that the signal model types in `model/IncidentModels.java` are currently package-private; promote them to `public` if collectors in other packages need direct construction, or add factory methods.

## Adding a new workflow module

1. Create a new top-level directory with its own `pom.xml` and `README.md`.
2. Add a `docs/examples/` folder with at least one sample input and output.
3. Register a build job in `.github/workflows/ci.yml`.
4. Add the module to the table in the root `README.md`.

## Testing philosophy

Favor fast unit tests around the deterministic logic (prompt building, response parsing, severity heuristics). The Claude call itself is mocked/stubbed in tests — don't make live API calls in CI.
