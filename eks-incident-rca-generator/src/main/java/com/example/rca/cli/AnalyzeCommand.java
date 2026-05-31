package com.example.rca.cli;

import org.springframework.stereotype.Component;

import com.example.rca.analyzer.ClaudeRcaAnalyzer;
import com.example.rca.model.IncidentBundle;
import com.example.rca.model.RcaReport;
import com.example.rca.report.MarkdownReportGenerator;
import com.example.rca.service.BundleStore;
import com.example.rca.service.RcaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import picocli.CommandLine;
import picocli.CommandLine.Command;
import picocli.CommandLine.Option;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.Callable;

/**
 * {@code analyze} — turns a previously-collected bundle file into an RCA report.
 *
 * <p>Two paths:
 * <ul>
 *   <li><b>Online</b> (default): calls the configured LLM backend (gateway/anthropic).</li>
 *   <li><b>From-response</b>: if {@code --from-response} is supplied, skips the LLM call and
 *       parses an already-produced model response (e.g. from offline manual paste). Combine
 *       with the {@code offline} backend, which writes the prompt for you to paste.</li>
 * </ul>
 *
 * <pre>
 *   # Online via gateway
 *   rca-generator analyze --bundle incident-bundle.json --output rca-report.md
 *
 *   # Offline: parse a response you obtained manually
 *   rca-generator analyze --bundle incident-bundle.json \
 *       --from-response claude-reply.json --output rca-report.md
 * </pre>
 */
@Slf4j
@Component
@Command(name = "analyze", mixinStandardHelpOptions = true,
        description = "Analyze a collected bundle into an RCA report via the LLM backend.")
@RequiredArgsConstructor
public class AnalyzeCommand implements Callable<Integer> {

    private final RcaService rcaService;
    private final BundleStore bundleStore;
    private final ClaudeRcaAnalyzer analyzer;
    private final MarkdownReportGenerator markdownGenerator;

    @Option(names = {"-b", "--bundle"}, required = true,
            description = "Path to a bundle file produced by 'collect'")
    private String bundlePath;

    @Option(names = {"-o", "--output"}, defaultValue = "rca-report.md",
            description = "Output Markdown report path (default: ${DEFAULT-VALUE})")
    private String output;

    @Option(names = {"--from-response"},
            description = "Skip the LLM call; parse this raw model-response file instead "
                    + "(for offline/manual workflows)")
    private String fromResponse;

    @Override
    public Integer call() throws Exception {
        IncidentBundle bundle = bundleStore.read(Path.of(bundlePath));

        RcaReport report;
        if (fromResponse != null) {
            String raw = Files.readString(Path.of(fromResponse));
            report = analyzer.analyzeFromRawResponse(raw, bundle);
        } else {
            report = rcaService.analyzeBundle(bundle);
        }

        // Offline backend marker: no report was generated, a prompt file was written instead.
        if ("PENDING".equals(report.getSeverity())) {
            System.out.println();
            System.out.println("ℹ️  Offline mode: " + report.getExecutiveSummary());
            System.out.println();
            return CommandLine.ExitCode.OK;
        }

        String markdown = markdownGenerator.generate(report);
        Files.writeString(Path.of(output), markdown);

        System.out.println();
        System.out.println("✅ RCA report generated: " + Path.of(output).toAbsolutePath());
        System.out.println("   Severity: " + report.getSeverity());
        System.out.println("   Backend: " + report.getModelUsed());
        System.out.println();
        return CommandLine.ExitCode.OK;
    }
}
