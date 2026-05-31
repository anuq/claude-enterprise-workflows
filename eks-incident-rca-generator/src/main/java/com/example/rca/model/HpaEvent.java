package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;
import java.util.Map;

@Data
@Builder
@Jacksonized
public class HpaEvent {
    private String hpaName;
    private String targetDeployment;
    private Instant timestamp;
    private int previousReplicas;
    private int desiredReplicas;
    private int currentReplicas;
    private String scaleReason;
    private Map<String, String> metrics;
}
