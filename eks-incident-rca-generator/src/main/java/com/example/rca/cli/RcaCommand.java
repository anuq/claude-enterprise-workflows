package com.example.rca.cli;

import org.springframework.stereotype.Component;

import com.example.rca.model.RcaReport;
import com.example.rca.report.MarkdownReportGenerator;
import com.example.rca.service.RcaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.Callable;

/**
 * {@code rca} — combined collect + analyze in one step. Use this when a single host can reach
 * both the infrastructure (EKS/Kafka/Oracle) and the LLM backend.
 *
 * <p>Example:
 * <pre>
 *   rca-generator rca \
 *       --namespace payments \
 *       --start 2024-11-01T14:00:00Z \
 *       --end   2024-11-01T16:00:00Z \
 *       --kafka-topic payment-events \
 *       --output rca-report.md
 * </pre>
 */
@Slf4j
@Component
@Command(
        name = "rca",
        mixinStandardHelpOptions = true,
        description = "Collect signals and generate an RCA in one step (single-host mode)."
)
@RequiredArgsConstructor
public class RcaCommand implements Callable<Integer> {

    private final RcaService rcaService;
    private final MarkdownReportGenerator markdownGenerator;

    @Option(names = {"-n", "--namespace"}, required = true,
            description = "Kubernetes namespace to investigate")
    private String namespace;

    @Option(names = {"-s", "--start"}, required = true,
            description = "Incident window start (ISO-8601, e.g. 2024-11-01T14:00:00Z)")
    private String start;

    @Option(names = {"-e", "--end"}, required = true,
            description = "Incident window end (ISO-8601)")
    private String end;

    @Option(names = {"-t", "--kafka-topic"},
            description = "Optional Kafka topic to focus consumer-lag collection")
    private String kafkaTopic;

    @Option(names = {"-o", "--output"}, defaultValue = "rca-report.md",
            description = "Output file path for the Markdown report (default: ${DEFAULT-VALUE})")
    private String output;

    @Override
    public Integer call() throws Exception {
        Instant startTime = Instant.parse(start);
        Instant endTime = Instant.parse(end);

        if (endTime.isBefore(startTime)) {
            System.err.println("Error: --end must be after --start");
            return CommandLine.ExitCode.USAGE;
        }

        log.info("Generating RCA for namespace='{}' window=[{} -> {}]",
                namespace, startTime, endTime);

        RcaReport report = rcaService.generateRca(namespace, startTime, endTime, kafkaTopic);

        String markdown = markdownGenerator.generate(report);
        Path outputPath = Path.of(output);
        Files.writeString(outputPath, markdown);

        System.out.println();
        System.out.println("✅ RCA report generated: " + outputPath.toAbsolutePath());
        System.out.println("   Severity: " + report.getSeverity());
        System.out.println("   Incident ID: " + report.getIncidentId());
        System.out.println();

        return CommandLine.ExitCode.OK;
    }
}
