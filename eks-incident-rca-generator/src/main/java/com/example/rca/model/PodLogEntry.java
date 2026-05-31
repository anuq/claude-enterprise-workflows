package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;

@Data
@Builder
@Jacksonized
public class PodLogEntry {
    private String podName;
    private String containerName;
    private Instant timestamp;
    private String level;
    private String message;
    private String traceId;
    private String spanId;
}
