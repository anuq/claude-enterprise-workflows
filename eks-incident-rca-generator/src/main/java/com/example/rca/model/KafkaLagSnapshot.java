package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;

@Data
@Builder
@Jacksonized
public class KafkaLagSnapshot {
    private String consumerGroup;
    private String topic;
    private int partition;
    private long currentOffset;
    private long logEndOffset;
    private long lag;
    private Instant capturedAt;
    private String assignedMemberId;
}
