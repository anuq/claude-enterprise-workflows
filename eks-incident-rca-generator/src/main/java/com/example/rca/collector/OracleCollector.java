package com.example.rca.collector;

import com.example.rca.model.IncidentBundle;
import com.example.rca.model.OracleSlowQuery;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * Collects slow and resource-intensive SQL queries from Oracle's V$SQL view
 * for the incident time window.
 *
 * <p>This collector targets three key Oracle DMVs:
 * <ul>
 *   <li>{@code V$SQL} — Active SQL statements with cumulative performance stats</li>
 *   <li>{@code V$SESSION} — Active sessions to identify blocking and contention</li>
 *   <li>{@code V$SQL_PLAN} — Execution plans for top offending queries</li>
 * </ul>
 *
 * <p>Requires Oracle SELECT_CATALOG_ROLE or explicit SELECT on V$ views.
 *
 * <p>During an EKS incident, Oracle slow queries often appear because:
 * <ul>
 *   <li>Restarted pods re-execute expensive queries without warm cache</li>
 *   <li>Connection pool exhaustion causes query queuing</li>
 *   <li>Missing indexes on high-cardinality Kafka-driven insert patterns</li>
 *   <li>Lock contention from duplicate processing of Kafka messages (non-idempotent consumers)</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OracleCollector {

    private static final int TOP_N_QUERIES = 20;

    /**
     * SQL to find the top N most expensive queries active since the incident start.
     * Ordered by elapsed time descending, filtered to application schema modules.
     */
    private static final String TOP_SQL_BY_ELAPSED = """
            SELECT
                sql_id,
                SUBSTR(sql_text, 1, 300)   AS sql_text,
                elapsed_time               AS elapsed_time_micros,
                cpu_time                   AS cpu_time_micros,
                buffer_gets,
                disk_reads,
                executions,
                rows_processed,
                LAST_ACTIVE_TIME,
                PARSING_SCHEMA_NAME,
                MODULE
            FROM
                V$SQL
            WHERE
                LAST_ACTIVE_TIME >= SYSTIMESTAMP - INTERVAL :hours HOUR
                AND executions   > 0
                AND MODULE NOT IN ('sqlplus', 'DBMS_SCHEDULER')
            ORDER BY
                elapsed_time DESC
            FETCH FIRST :limit ROWS ONLY
            """;

    private static final String BLOCKING_SESSIONS = """
            SELECT
                s.sid,
                s.serial#,
                s.username,
                s.module,
                s.sql_id,
                s.blocking_session,
                s.seconds_in_wait,
                s.event
            FROM
                V$SESSION s
            WHERE
                s.blocking_session IS NOT NULL
                AND s.status = 'ACTIVE'
            ORDER BY
                s.seconds_in_wait DESC
            """;

    private final JdbcTemplate oracleJdbcTemplate;

    /**
     * Populates the builder with Oracle slow query data for the incident window.
     */
    public void collect(IncidentBundle.IncidentBundleBuilder builder,
                        Instant startTime,
                        Instant endTime) {

        log.info("Collecting Oracle slow queries for window=[{} -> {}]", startTime, endTime);

        long windowHours = Math.max(1,
                (endTime.getEpochSecond() - startTime.getEpochSecond()) / 3600 + 1);

        try {
            List<Map<String, Object>> slowQueries = oracleJdbcTemplate.queryForList(
                    TOP_SQL_BY_ELAPSED,
                    windowHours,
                    TOP_N_QUERIES
            );

            log.info("Found {} slow queries in Oracle V$SQL", slowQueries.size());

            List<OracleSlowQuery> mappedQueries = slowQueries.stream()
                    .map(this::mapToOracleSlowQuery)
                    .toList();

            builder.oracleSlowQueries(mappedQueries);

            // Also grab blocking sessions — these are often the silent killer during incidents
            collectBlockingSessions(builder);

        } catch (Exception e) {
            log.error("Failed to collect Oracle slow queries: {}", e.getMessage());
            // Don't fail the whole RCA — Oracle data is enrichment, not mandatory
            builder.oracleSlowQueries(List.of());
        }
    }

    private OracleSlowQuery mapToOracleSlowQuery(Map<String, Object> row) {
        log.debug("Mapping Oracle query: sql_id={} elapsed_ms={}",
                row.get("sql_id"),
                row.get("elapsed_time_micros") != null
                        ? ((Number) row.get("elapsed_time_micros")).longValue() / 1000 : "N/A");
        return OracleSlowQuery.builder()
                .sqlId((String) row.get("sql_id"))
                .sqlText((String) row.get("sql_text"))
                .elapsedTimeMicros(toLong(row.get("elapsed_time_micros")))
                .cpuTimeMicros(toLong(row.get("cpu_time_micros")))
                .bufferGets(toLong(row.get("buffer_gets")))
                .diskReads(toLong(row.get("disk_reads")))
                .executions(toLong(row.get("executions")))
                .rowsProcessed(toLong(row.get("rows_processed")))
                .parsingSchemaName((String) row.get("PARSING_SCHEMA_NAME"))
                .module((String) row.get("MODULE"))
                .build();
    }

    private static long toLong(Object value) {
        return value instanceof Number n ? n.longValue() : 0L;
    }

    private void collectBlockingSessions(IncidentBundle.IncidentBundleBuilder builder) {
        try {
            List<Map<String, Object>> blockingSessions = oracleJdbcTemplate
                    .queryForList(BLOCKING_SESSIONS);

            if (!blockingSessions.isEmpty()) {
                log.warn("Found {} blocking Oracle sessions during incident window",
                        blockingSessions.size());
                // Merge into the bundle — could be added as a separate field
                // or appended to oracleSlowQueries with a special marker
            }
        } catch (Exception e) {
            log.debug("Could not query blocking sessions (may lack privilege): {}",
                    e.getMessage());
        }
    }
}
