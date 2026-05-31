package com.example.rca.collector;

import com.example.rca.config.RcaProperties;
import com.example.rca.model.IncidentBundle;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.kafka.clients.admin.AdminClient;
import org.apache.kafka.clients.admin.ConsumerGroupListing;
import org.apache.kafka.clients.admin.ListConsumerGroupOffsetsResult;
import org.apache.kafka.clients.admin.OffsetSpec;
import org.apache.kafka.common.TopicPartition;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.stream.Collectors;

/**
 * Collects Kafka consumer group lag for all groups (or a filtered topic) using the
 * Kafka AdminClient API.
 *
 * <p>Lag = Log End Offset - Consumer Current Offset (per partition)
 *
 * <p>High lag during an incident typically indicates:
 * <ul>
 *   <li>Consumer pods restarted / OOMKilled — fell behind during restart</li>
 *   <li>Producer side spike — sudden message burst overwhelmed consumers</li>
 *   <li>Consumer slowdown — downstream DB (Oracle) or external call latency</li>
 *   <li>Partition rebalance storm — too many pods cycling causing rebalance loops</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class KafkaCollector {

    private final AdminClient kafkaAdminClient;
    private final RcaProperties properties;

    /**
     * Populates the builder with Kafka consumer lag snapshots.
     *
     * @param filterTopic optional topic name to narrow the snapshot (null = all topics)
     */
    public void collect(IncidentBundle.IncidentBundleBuilder builder,
                        String filterTopic) {

        log.info("Collecting Kafka consumer lag snapshots (topic filter={})", filterTopic);

        List<Object> lagSnapshots = new ArrayList<>();

        try {
            Collection<ConsumerGroupListing> groups = kafkaAdminClient
                    .listConsumerGroups()
                    .all()
                    .get();

            for (ConsumerGroupListing group : groups) {
                String groupId = group.groupId();

                // Skip internal Kafka groups
                if (groupId.startsWith("__")) continue;

                try {
                    List<Object> groupLag = collectGroupLag(groupId, filterTopic);
                    lagSnapshots.addAll(groupLag);
                } catch (Exception e) {
                    log.warn("Failed to collect lag for group={}: {}", groupId, e.getMessage());
                }
            }

        } catch (InterruptedException | ExecutionException e) {
            log.error("Failed to list consumer groups from Kafka: {}", e.getMessage());
            Thread.currentThread().interrupt();
        }

        log.info("Collected {} Kafka lag snapshots across all consumer groups",
                lagSnapshots.size());
        builder.kafkaLagSnapshots(lagSnapshots);
    }

    // ── Private Helpers ──────────────────────────────────────────────────────

    private List<Object> collectGroupLag(String groupId, String filterTopic)
            throws ExecutionException, InterruptedException {

        ListConsumerGroupOffsetsResult offsetsResult = kafkaAdminClient
                .listConsumerGroupOffsets(groupId);

        Map<TopicPartition, org.apache.kafka.clients.consumer.OffsetAndMetadata> committedOffsets =
                offsetsResult.partitionsToOffsetAndMetadata().get();

        if (committedOffsets.isEmpty()) {
            return Collections.emptyList();
        }

        // Filter by topic if specified
        Set<TopicPartition> partitions = committedOffsets.keySet().stream()
                .filter(tp -> filterTopic == null || tp.topic().equals(filterTopic))
                .collect(Collectors.toSet());

        if (partitions.isEmpty()) return Collections.emptyList();

        // Get log-end offsets
        Map<TopicPartition, OffsetSpec> latestRequest = partitions.stream()
                .collect(Collectors.toMap(tp -> tp, tp -> OffsetSpec.latest()));

        Map<TopicPartition, org.apache.kafka.clients.admin.ListOffsetsResult.ListOffsetsResultInfo>
                logEndOffsets = kafkaAdminClient.listOffsets(latestRequest).all().get();

        Instant capturedAt = Instant.now();

        return partitions.stream().map(tp -> {
            long committed = committedOffsets.get(tp).offset();
            long logEnd = logEndOffsets.containsKey(tp)
                    ? logEndOffsets.get(tp).offset()
                    : committed;
            long lag = Math.max(0, logEnd - committed);

            if (lag > 0) {
                log.debug("group={} topic={} partition={} lag={}",
                        groupId, tp.topic(), tp.partition(), lag);
            }

            // Return KafkaLagSnapshot.builder()...build() in real implementation
            return (Object) Map.of(
                    "consumerGroup", groupId,
                    "topic", tp.topic(),
                    "partition", tp.partition(),
                    "currentOffset", committed,
                    "logEndOffset", logEnd,
                    "lag", lag,
                    "capturedAt", capturedAt.toString()
            );
        }).collect(Collectors.toList());
    }
}
