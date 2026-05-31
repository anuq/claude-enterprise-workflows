package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;

@Data
@Builder
@Jacksonized
public class PodEvent {
    private String podName;
    private String containerName;
    private String reason;
    private String message;
    private Instant timestamp;
    private int restartCount;
    private String nodeName;
    private Long memoryLimitBytes;
    private Long memoryUsageBytes;
}
