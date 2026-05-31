package com.example.rca.model;

import lombok.Builder;
import lombok.Data;
import lombok.extern.jackson.Jacksonized;

import java.time.Instant;

@Data
@Builder
@Jacksonized
public class OracleSlowQuery {
    private String sqlId;
    private String sqlText;
    private long elapsedTimeMicros;
    private long cpuTimeMicros;
    private long bufferGets;
    private long diskReads;
    private long executions;
    private long rowsProcessed;
    private Instant lastActiveTime;
    private String parsingSchemaName;
    private String module;
}
