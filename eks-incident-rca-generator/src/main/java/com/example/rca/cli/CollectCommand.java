package com.example.rca.cli;

import org.springframework.stereotype.Component;

import com.example.rca.model.IncidentBundle;
import com.example.rca.service.BundleStore;
import com.example.rca.service.RcaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Path;
import java.time.Instant;
import java.util.concurrent.Callable;

/**
 * {@code collect} — gathers incident signals into a bundle file. Makes <b>no LLM call</b>,
 * so it is safe to run on a host that has cluster/Kafka/Oracle access but no outbound internet.
 *
 * <pre>
 *   rca-generator collect \
 *       --namespace payments \
 *       --start 2024-11-01T14:00:00Z \
 *       --end   2024-11-01T16:00:00Z \
 *       --kafka-topic payment-events \
 *       --bundle incident-bundle.json
 * </pre>
 */
@Slf4j
@Component
@Command(name = "collect", mixinStandardHelpOptions = true,
        description = "Collect incident signals into a bundle file (no LLM call).")
@RequiredArgsConstructor
public class CollectCommand implements Callable<Integer> {

    private final RcaService rcaService;
    private final BundleStore bundleStore;

    @Option(names = {"-n", "--namespace"}, required = true,
            description = "Kubernetes namespace to investigate")
    private String namespace;

    @Option(names = {"-s", "--start"}, required = true,
            description = "Incident window start (ISO-8601)")
    private String start;

    @Option(names = {"-e", "--end"}, required = true,
            description = "Incident window end (ISO-8601)")
    private String end;

    @Option(names = {"-t", "--kafka-topic"},
            description = "Optional Kafka topic to focus consumer-lag collection")
    private String kafkaTopic;

    @Option(names = {"-b", "--bundle"}, defaultValue = "incident-bundle.json",
            description = "Output path for the collected bundle (default: ${DEFAULT-VALUE})")
    private String bundlePath;

    @Override
    public Integer call() {
        Instant startTime = Instant.parse(start);
        Instant endTime = Instant.parse(end);

        if (endTime.isBefore(startTime)) {
            System.err.println("Error: --end must be after --start");
            return CommandLine.ExitCode.USAGE;
        }

        IncidentBundle bundle = rcaService.collectSignals(
                namespace, startTime, endTime, kafkaTopic);
        bundleStore.write(bundle, Path.of(bundlePath));

        System.out.println();
        System.out.println("✅ Signals collected: " + Path.of(bundlePath).toAbsolutePath());
        System.out.println("   Next: run 'analyze --bundle " + bundlePath
                + "' on a host with LLM access.");
        System.out.println();
        return CommandLine.ExitCode.OK;
    }
}
