package com.example.rca.collector;

import com.example.rca.model.IncidentBundle;
import io.fabric8.kubernetes.api.model.Event;
import io.fabric8.kubernetes.api.model.Pod;
import io.fabric8.kubernetes.api.model.autoscaling.v2.HorizontalPodAutoscaler;
import io.fabric8.kubernetes.client.KubernetesClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Collects incident signals from Kubernetes/EKS:
 * <ul>
 *   <li>Pod events: OOMKilled, CrashLoopBackOff, Evicted, BackOff</li>
 *   <li>Pod logs: ERROR and WARN level lines within the time window</li>
 *   <li>HPA scaling events and current replica counts</li>
 * </ul>
 *
 * <p>Requires a valid kubeconfig or in-cluster service account with the following RBAC:
 * <pre>
 *   - pods: get, list
 *   - pods/log: get
 *   - events: list
 *   - horizontalpodautoscalers: list
 * </pre>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KubernetesCollector {

    private static final List<String> CRITICAL_EVENT_REASONS = List.of(
            "OOMKilled", "CrashLoopBackOff", "Evicted", "BackOff",
            "FailedScheduling", "Killing", "Unhealthy"
    );

    private static final int MAX_LOG_LINES_PER_POD = 500;
    private static final int MAX_PODS_TO_SAMPLE    = 20;

    private final KubernetesClient k8sClient;

    /**
     * Populates the builder with Kubernetes signals for the given namespace and time window.
     */
    public void collect(IncidentBundle.IncidentBundleBuilder builder,
                        String namespace,
                        Instant startTime,
                        Instant endTime) {

        log.info("Collecting Kubernetes signals for namespace={} window=[{} -> {}]",
                namespace, startTime, endTime);

        builder.podEvents(collectPodEvents(namespace, startTime, endTime));
        builder.podLogs(collectPodLogs(namespace, startTime, endTime));
        builder.hpaEvents(collectHpaEvents(namespace));
    }

    // ── Pod Events ──────────────────────────────────────────────────────────

    private List collectPodEvents(String namespace, Instant start, Instant end) {
        log.debug("Fetching pod events in namespace={}", namespace);

        List<Event> events = k8sClient.v1().events()
                .inNamespace(namespace)
                .list()
                .getItems();

        return events.stream()
                .filter(e -> isWithinWindow(e.getLastTimestamp(), start, end))
                .filter(e -> CRITICAL_EVENT_REASONS.contains(e.getReason()))
                .map(this::mapPodEvent)
                .collect(Collectors.toList());
    }

    private Object mapPodEvent(Event e) {
        // Map Fabric8 Event -> our PodEvent model
        // Real implementation would call PodEvent.builder()...build()
        log.debug("Mapping event: reason={} pod={}",
                e.getReason(), e.getInvolvedObject().getName());
        return e; // placeholder — wire to PodEvent.builder() in full impl
    }

    // ── Pod Logs ────────────────────────────────────────────────────────────

    private List collectPodLogs(String namespace, Instant start, Instant end) {
        log.debug("Fetching pod logs in namespace={}", namespace);

        List<Pod> pods = k8sClient.pods()
                .inNamespace(namespace)
                .list()
                .getItems();

        // Limit sampling to avoid token overload to Claude
        List<Pod> sampledPods = pods.stream()
                .limit(MAX_PODS_TO_SAMPLE)
                .collect(Collectors.toList());

        List<Object> allLogs = new ArrayList<>();

        for (Pod pod : sampledPods) {
            String podName = pod.getMetadata().getName();
            try {
                String logs = k8sClient.pods()
                        .inNamespace(namespace)
                        .withName(podName)
                        .tailingLines(MAX_LOG_LINES_PER_POD)
                        .getLog();

                List<Object> podLogEntries = parseLogLines(logs, podName, start, end);
                allLogs.addAll(podLogEntries);

            } catch (Exception ex) {
                log.warn("Failed to retrieve logs for pod={}: {}", podName, ex.getMessage());
            }
        }

        return allLogs;
    }

    private List<Object> parseLogLines(String rawLogs, String podName,
                                        Instant start, Instant end) {
        // Parse log lines, extract timestamp/level/message/traceId
        // Filter to ERROR and WARN within the incident window
        // In a real implementation, parse structured JSON logs (ECS/logback format)
        return rawLogs.lines()
                .filter(line -> line.contains("ERROR") || line.contains("WARN"))
                .limit(200)
                .map(line -> (Object) line) // placeholder for PodLogEntry.builder()
                .collect(Collectors.toList());
    }

    // ── HPA Events ──────────────────────────────────────────────────────────

    private List collectHpaEvents(String namespace) {
        log.debug("Fetching HPA status in namespace={}", namespace);

        List<HorizontalPodAutoscaler> hpas = k8sClient.autoscaling().v2()
                .horizontalPodAutoscalers()
                .inNamespace(namespace)
                .list()
                .getItems();

        return hpas.stream()
                .map(this::mapHpaToEvent)
                .collect(Collectors.toList());
    }

    private Object mapHpaToEvent(HorizontalPodAutoscaler hpa) {
        // Map Fabric8 HPA -> our HpaEvent model
        log.debug("Mapping HPA: name={} currentReplicas={} desiredReplicas={}",
                hpa.getMetadata().getName(),
                hpa.getStatus().getCurrentReplicas(),
                hpa.getStatus().getDesiredReplicas());
        return hpa; // placeholder — wire to HpaEvent.builder() in full impl
    }

    // ── Utilities ────────────────────────────────────────────────────────────

    private boolean isWithinWindow(String k8sTimestamp, Instant start, Instant end) {
        if (k8sTimestamp == null) return false;
        try {
            Instant ts = Instant.from(DateTimeFormatter.ISO_OFFSET_DATE_TIME
                    .parse(k8sTimestamp));
            return !ts.isBefore(start) && !ts.isAfter(end);
        } catch (Exception e) {
            return false;
        }
    }
}
