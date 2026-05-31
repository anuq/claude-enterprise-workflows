package com.example.rca.cli;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.stereotype.Component;
import picocli.CommandLine;
import picocli.CommandLine.IFactory;

/**
 * Bridges Spring Boot startup to the picocli command, using Spring as the picocli
 * factory so commands can have their dependencies injected.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CliRunner implements CommandLineRunner, ExitCodeGenerator {

    private final RootCommand rootCommand;
    private final IFactory picocliFactory; // provided by picocli-spring-boot-starter
    private final ConfigurableApplicationContext applicationContext;

    private int exitCode;

    @Override
    public void run(String... args) {
        // If no args provided, print usage instead of attempting a run
        if (args.length == 0) {
            new CommandLine(rootCommand, picocliFactory).usage(System.out);
            exitCode = 0;
            return;
        }
        exitCode = new CommandLine(rootCommand, picocliFactory).execute(args);
    }

    @Override
    public int getExitCode() {
        return exitCode;
    }
}
