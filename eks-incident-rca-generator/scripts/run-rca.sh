#!/usr/bin/env bash
#
# run-rca.sh — Convenience wrapper to build and run the EKS Incident RCA Generator.
#
# Usage:
#   ./scripts/run-rca.sh <namespace> <start-iso> <end-iso> [kafka-topic]
#
# Example:
#   ./scripts/run-rca.sh payments 2024-11-01T14:00:00Z 2024-11-01T16:00:00Z payment-events
#
# Required environment variables:
#   ANTHROPIC_API_KEY       — your Anthropic API key
#   KAFKA_BOOTSTRAP_SERVERS — Kafka/MSK bootstrap servers
#   KUBECONFIG              — path to your EKS kubeconfig (or use in-cluster)
#   ORACLE_JDBC_URL         — Oracle JDBC URL (optional; set ORACLE_ENABLED=false to skip)
#   ORACLE_USERNAME         — Oracle read-only username
#   ORACLE_PASSWORD         — Oracle password

set -euo pipefail

NAMESPACE="${1:?Usage: run-rca.sh <namespace> <start> <end> [topic]}"
START="${2:?start time (ISO-8601) required}"
END="${3:?end time (ISO-8601) required}"
TOPIC="${4:-}"

JAR="target/eks-incident-rca-generator-1.0.0-SNAPSHOT.jar"

if [[ -z "${ANTHROPIC_API_KEY:-}" ]]; then
  echo "ERROR: ANTHROPIC_API_KEY is not set." >&2
  exit 1
fi

# Build if the jar is missing
if [[ ! -f "$JAR" ]]; then
  echo "==> Building (jar not found)..."
  mvn -q -B clean package -DskipTests
fi

OUTPUT="rca-report-${NAMESPACE}-$(date +%Y%m%d-%H%M%S).md"

echo "==> Running RCA for namespace=$NAMESPACE window=[$START -> $END]"

ARGS=(rca --namespace "$NAMESPACE" --start "$START" --end "$END" --output "$OUTPUT")
if [[ -n "$TOPIC" ]]; then
  ARGS+=(--kafka-topic "$TOPIC")
fi

java -jar "$JAR" "${ARGS[@]}"

echo "==> Done. Report written to: $OUTPUT"
