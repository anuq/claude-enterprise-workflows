# EKS Incident RCA Generator — Design Diagram

> This application implements four of Anthropic's five canonical agentic workflow patterns
> from [Building Effective AI Agents](https://www.anthropic.com/research/building-effective-agents):
> **Prompt Chaining**, **Routing**, **Parallelization**, and **Orchestrator-Workers**.

---

## Workflow Patterns Map

```mermaid
flowchart TB
    subgraph PATTERN1["PATTERN: Prompt Chaining — sequential steps, each output feeds the next"]
        direction LR
        P1A["1. Collect signals"] --> P1B["2. Compute metadata"] --> P1C["3. Build prompt"] --> P1D["4. Call LLM"] --> P1E["5. Parse response"] --> P1F["6. Render Markdown"]
    end

    subgraph PATTERN2["PATTERN: Parallelization — independent collectors, results aggregated"]
        direction LR
        P2SRC["Incident window\nnamespace + time range"]
        P2K8S["KubernetesCollector\npod events · logs · HPA"]
        P2KFK["KafkaCollector\nconsumer lag"]
        P2ORA["OracleCollector\nV$SQL slow queries"]
        P2OUT["IncidentBundle\n(aggregated JSON)"]
        P2SRC --> P2K8S & P2KFK & P2ORA --> P2OUT
    end

    subgraph PATTERN3["PATTERN: Orchestrator-Workers — RcaService drives the collectors"]
        direction LR
        P3ORC["RcaService\n(orchestrator)"]
        P3W1["KubernetesCollector"]
        P3W2["KafkaCollector"]
        P3W3["OracleCollector"]
        P3ORC -->|collectQuietly| P3W1 & P3W2 & P3W3
        P3W1 & P3W2 & P3W3 -->|partial bundle OK| P3ORC
    end

    subgraph PATTERN4["PATTERN: Routing — LlmClientFactory selects backend from config"]
        direction LR
        P4IN["rca.llm.backend\nconfig"]
        P4GW["GatewayLlmClient\n(enterprise default)"]
        P4ANT["AnthropicApiLlmClient\n(direct API)"]
        P4OFF["OfflineLlmClient\n(air-gapped)"]
        P4GW2["Wire format routing\nANTHROPIC_MESSAGES\nor OPENAI_CHAT"]
        P4IN -->|gateway| P4GW -->|format routing| P4GW2
        P4IN -->|anthropic| P4ANT
        P4IN -->|offline| P4OFF
    end
```

---

## System Architecture

```mermaid
flowchart TB
    subgraph CLI["CLI Layer  ·  Picocli  ·  3 commands"]
        ROOT["rca-generator"]
        ROOT --> CMD_RCA["rca\none-shot: collect + analyze"]
        ROOT --> CMD_COL["collect\nsignals only — no LLM call\nsafe on air-gapped hosts"]
        ROOT --> CMD_ANA["analyze\nLLM analysis from bundle file"]
    end

    subgraph INFRA["Infrastructure Sources"]
        EKS["AWS EKS\nFabric8 k8s client"]
        MSK["Apache Kafka\nAdminClient API"]
        DB["Oracle DB\nJDBC · V$SQL"]
        CW["CloudWatch\nAWS SDK v2"]
    end

    subgraph COLLECT["Collection Phase  ·  ORCHESTRATOR-WORKERS + PARALLELIZATION"]
        K8S["KubernetesCollector\npod events: OOMKilled, CrashLoopBackOff\npod logs: ERROR / WARN\nHPA scaling history"]
        KFK["KafkaCollector\nconsumer lag per topic / partition\nAdminClient.listOffsets"]
        ORA["OracleCollector\nV$SQL slow queries  ·  blocking sessions"]
        META["IncidentMetadataComputer\nderives: P1 / P2 / P3 severity\ncounts: OOM, crashloop, errors\nlist: affected service names"]
    end

    subgraph BUNDLE["IncidentBundle  ·  portable JSON  ·  enables split workflow"]
        B["namespace · startTime · endTime\nList of PodEvent\nList of PodLogEntry\nList of HpaEvent\nList of KafkaLagSnapshot\nList of OracleSlowQuery\nList of CloudWatchAlarm\nIncidentMetadata"]
    end

    subgraph STORE["BundleStore  ·  enables air-gap transfer"]
        WRITE["write() — incident-bundle.json"]
        READ["read() — incident-bundle.json"]
    end

    subgraph ANALYZE["Analysis Phase  ·  PROMPT CHAINING"]
        PB["PromptBuilder\nAssembles domain-rich SRE prompt\nfrom all bundle signals"]
        LLM_F["LlmClientFactory  ·  ROUTING\nSelects backend: gateway / anthropic / offline"]
    end

    subgraph BACKENDS["LLM Backends  ·  ROUTING"]
        GW["GatewayLlmClient\ninternal proxy — no direct vendor egress\nAnthropic Messages or OpenAI Chat wire format\ncustom auth headers · honors HTTP_PROXY"]
        ANT["AnthropicApiLlmClient\ndirect api.anthropic.com\nAnthropic Java SDK\nreads ANTHROPIC_API_KEY"]
        OFF["OfflineLlmClient\nwrites prompt to file\nno network call\nfor fully air-gapped hosts"]
    end

    subgraph PARSE["Response Processing  ·  PROMPT CHAINING step 5"]
        RP["RcaResponseParser\nstrips markdown code fences\nparses Claude JSON into RcaReport\nfallback report on parse failure"]
    end

    subgraph OUTPUT["Output  ·  PROMPT CHAINING step 6"]
        REPORT["RcaReport\ntitle · severity · namespace\nexecutiveSummary · timeline\nrootCause · contributingFactors\nblastRadius · customerImpact\nkeyEvidence\nimmediateActions · shortTermActions · longTermActions\nmttr · mttd · modelUsed · tokenCounts"]
        MD["MarkdownReportGenerator\nrca-report.md"]
    end

    EKS --> K8S
    MSK --> KFK
    DB  --> ORA
    CW  --> K8S

    K8S & KFK & ORA --> B
    B   --> META
    META --> B

    CMD_RCA --> COLLECT
    CMD_COL --> COLLECT
    COLLECT --> WRITE
    WRITE -->|incident-bundle.json| READ

    CMD_RCA --> ANALYZE
    CMD_ANA --> READ
    READ --> ANALYZE

    B    --> PB
    PB   -->|system + user prompt| LLM_F
    LLM_F --> GW & ANT & OFF

    GW & ANT -->|LlmResponse| RP
    OFF      -->|prompt file written| MD

    RP     --> REPORT
    REPORT --> MD
```

---

## Split Collect / Analyze Workflow  ·  Enterprise Air-Gap Pattern

> **Why this matters:** In regulated enterprises the host with EKS / Kafka / Oracle credentials
> has no outbound internet. The host with LLM gateway access has no infra credentials.
> The `IncidentBundle` JSON file is the hand-off artefact between the two.

```mermaid
sequenceDiagram
    participant SRE as SRE / Operator
    participant HostA as Host A (infra access, no internet)
    participant File as incident-bundle.json
    participant HostB as Host B (LLM gateway, no infra creds)

    SRE->>HostA: rca-generator collect --namespace payments --start T1 --end T2

    activate HostA
    note over HostA: PARALLELIZATION — collectors run independently
    HostA->>HostA: KubernetesCollector (pod events, logs, HPA)
    HostA->>HostA: KafkaCollector (consumer lag per partition)
    HostA->>HostA: OracleCollector (V$SQL slow queries)
    note over HostA: PROMPT CHAINING step 2
    HostA->>HostA: IncidentMetadataComputer (severity, counts, services)
    HostA->>File: BundleStore.write() — pretty-printed JSON
    deactivate HostA

    SRE->>SRE: Transfer bundle (S3 / secure copy / USB)

    SRE->>HostB: rca-generator analyze --bundle incident-bundle.json --output rca-report.md

    activate HostB
    HostB->>HostB: BundleStore.read()
    note over HostB: PROMPT CHAINING steps 3-6
    HostB->>HostB: PromptBuilder (assemble domain-rich SRE prompt)
    note over HostB: ROUTING — select LLM backend from config
    HostB->>HostB: LlmClient.complete() (gateway / anthropic / offline)
    HostB->>HostB: RcaResponseParser (JSON to RcaReport)
    HostB->>HostB: MarkdownReportGenerator (RcaReport to .md)
    HostB-->>SRE: rca-report.md
    deactivate HostB
```

---

## LLM Backend Routing

```mermaid
flowchart LR
    CFG["rca.llm.backend\napplication.yml or env var"]

    CFG -->|gateway — default| GW
    CFG -->|anthropic| ANT
    CFG -->|offline| OFF

    subgraph GW["GatewayLlmClient — enterprise default"]
        direction TB
        GW1["Base URL: rca.llm.gateway.base-url\ne.g. https://llm-gateway.corp.internal/v1/messages"]
        GW2["Wire format:\nANTHROPIC_MESSAGES or OPENAI_CHAT"]
        GW3["Auth scheme: bearer / x-api-key / header\nToken read from env var at startup"]
        GW4["Extra headers: tenant-id, cost-center, etc."]
        GW1 --- GW2 --- GW3 --- GW4
    end

    subgraph ANT["AnthropicApiLlmClient — direct / dev / POC"]
        direction TB
        ANT1["AnthropicOkHttpClient.fromEnv()"]
        ANT2["ANTHROPIC_API_KEY env var"]
        ANT1 --- ANT2
    end

    subgraph OFF["OfflineLlmClient — fully air-gapped"]
        direction TB
        OFF1["Writes system + user prompt to file"]
        OFF2["Human pastes into approved Claude UI"]
        OFF3["rca-generator analyze --from-response to parse reply"]
        OFF1 --> OFF2 --> OFF3
    end
```

---

## Data Model

```mermaid
classDiagram
    class IncidentBundle {
        +String namespace
        +Instant startTime
        +Instant endTime
        +List~PodEvent~ podEvents
        +List~PodLogEntry~ podLogs
        +List~HpaEvent~ hpaEvents
        +List~KafkaLagSnapshot~ kafkaLagSnapshots
        +List~OracleSlowQuery~ oracleSlowQueries
        +List~CloudWatchAlarm~ cloudWatchAlarms
        +IncidentMetadata metadata
    }

    class IncidentMetadata {
        +int totalPodRestarts
        +int oomKilledCount
        +int crashLoopCount
        +long maxKafkaLagObserved
        +int errorLogCount
        +String affectedServices
        +String incidentSeverity
    }

    class RcaReport {
        +String incidentId
        +String title
        +String severity
        +String namespace
        +String executiveSummary
        +List~TimelineEntry~ timeline
        +String rootCause
        +List~String~ contributingFactors
        +String blastRadius
        +String customerImpact
        +List~EvidenceItem~ keyEvidence
        +List~Recommendation~ immediateActions
        +List~Recommendation~ shortTermActions
        +List~Recommendation~ longTermActions
        +String mttr
        +String mttd
        +String modelUsed
        +int promptTokens
        +int completionTokens
    }

    class LlmResponse {
        +String text
        +String model
        +int promptTokens
        +int completionTokens
        +String backendId
    }

    IncidentBundle "1" --> "1" IncidentMetadata
    IncidentBundle ..> RcaReport : analyzed into
    LlmResponse ..> RcaReport : parsed into
```
