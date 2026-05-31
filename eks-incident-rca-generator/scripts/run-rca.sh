#!/usr/bin/env bash
#
# run-rca.sh — Convenience wrapper for the EKS Incident RCA Generator.
#
# Supports all three modes:
#   collect   — gather signals into a bundle file (no LLM call)
#   analyze   — turn a bundle into an RCA report via the configured LLM backend
#   rca       — collect + analyze in one step (single-host)
#
# Usage:
#   ./scripts/run-rca.sh rca     <namespace> <start> <end> [topic]
#   ./scripts/run-rca.sh collect <namespace> <start> <end> [topic]
#   ./scripts/run-rca.sh analyze <bundle-file> [output-file]
#
# LLM backend is selected by LLM_BACKEND (gateway | anthropic | offline), default gateway.
#
# Common environment variables:
#   LLM_BACKEND             — gateway | anthropic | offline   (default gateway)
#   LLM_GATEWAY_URL         — internal gateway endpoint        (gateway backend)
#   LLM_GATEWAY_TOKEN       — gateway auth token               (gateway backend)
#   LLM_WIRE_FORMAT         — ANTHROPIC_MESSAGES | OPENAI_CHAT (gateway backend)
#   ANTHROPIC_API_KEY       — only for the 'anthropic' backend
#   KAFKA_BOOTSTRAP_SERVERS — Kafka/MSK bootstrap servers
#   KUBECONFIG_PATH         — EKS kubeconfig (or in-cluster)
#   ORACLE_JDBC_URL / ORACLE_USERNAME / ORACLE_PASSWORD — Oracle (set ORACLE_ENABLED=false to skip)

set -euo pipefail

JAR="target/eks-incident-rca-generator-1.1.0-SNAPSHOT.jar"
MODE="${1:?Usage: run-rca.sh <collect|analyze|rca> ...}"
shift

# Build if the jar is missing
if [[ ! -f "$JAR" ]]; then
  echo "==> Building (jar not found)..."
  mvn -q -B clean package -DskipTests
fi

case "$MODE" in
  collect)
    NS="${1:?namespace}"; START="${2:?start}"; END="${3:?end}"; TOPIC="${4:-}"
    BUNDLE="incident-bundle-${NS}-$(date +%Y%m%d-%H%M%S).json"
    ARGS=(collect --namespace "$NS" --start "$START" --end "$END" --bundle "$BUNDLE")
    [[ -n "$TOPIC" ]] && ARGS+=(--kafka-topic "$TOPIC")
    java -jar "$JAR" "${ARGS[@]}"
    ;;
  analyze)
    BUNDLE="${1:?bundle file}"; OUT="${2:-rca-report-$(date +%Y%m%d-%H%M%S).md}"
    java -jar "$JAR" analyze --bundle "$BUNDLE" --output "$OUT"
    ;;
  rca)
    NS="${1:?namespace}"; START="${2:?start}"; END="${3:?end}"; TOPIC="${4:-}"
    OUT="rca-report-${NS}-$(date +%Y%m%d-%H%M%S).md"
    ARGS=(rca --namespace "$NS" --start "$START" --end "$END" --output "$OUT")
    [[ -n "$TOPIC" ]] && ARGS+=(--kafka-topic "$TOPIC")
    java -jar "$JAR" "${ARGS[@]}"
    ;;
  *)
    echo "Unknown mode '$MODE'. Use: collect | analyze | rca" >&2
    exit 1
    ;;
esac
