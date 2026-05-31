package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

@Data
@Builder
@Jacksonized
public class IncidentMetadata {
    private int totalPodRestarts;
    private int oomKilledCount;
    private int crashLoopCount;
    private long maxKafkaLagObserved;
    private String highestLagConsumerGroup;
    private int errorLogCount;
    private int warnLogCount;
    private int scaleOutEvents;
    private int scaleInEvents;
    private int slowQueriesCount;
    private long maxQueryElapsedMs;
    private String affectedServices;
    private String incidentSeverity;
}
