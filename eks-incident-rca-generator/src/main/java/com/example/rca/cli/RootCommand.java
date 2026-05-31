package com.example.rca.cli;

import org.springframework.stereotype.Component;

import picocli.CommandLine.Command;

/**
 * Top-level command that groups the three execution modes:
 *
 * <ul>
 *   <li>{@code collect} — gather signals into a bundle file (no LLM call; for locked-down hosts)</li>
 *   <li>{@code analyze} — turn a bundle file into an RCA report via the LLM backend</li>
 *   <li>{@code rca}     — collect and analyze in one step (when one host can do both)</li>
 * </ul>
 *
 * <p>Splitting collection from analysis is what lets this tool run in enterprises where the
 * host with infrastructure access has no outbound internet, and the host with LLM gateway
 * access has no infrastructure credentials.
 */
@Component
@Command(
        name = "rca-generator",
        mixinStandardHelpOptions = true,
        version = "EKS Incident RCA Generator 1.1.0",
        description = "Claude-powered Root Cause Analysis for EKS/Spring/Kafka/Oracle incidents.",
        subcommands = {
                CollectCommand.class,
                AnalyzeCommand.class,
                RcaCommand.class
        }
)
public class RootCommand {
    // Subcommands carry the behavior; this class only wires them together.
}
