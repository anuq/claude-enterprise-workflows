package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;

@Data
@Builder
@Jacksonized
public class CloudWatchAlarm {
    private String alarmName;
    private String alarmDescription;
    private String state;
    private String previousState;
    private Instant stateChangedAt;
    private String metricName;
    private String namespace;
    private double threshold;
    private double actualValue;
}
