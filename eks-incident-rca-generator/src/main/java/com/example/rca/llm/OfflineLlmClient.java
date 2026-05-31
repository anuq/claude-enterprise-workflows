package com.example.rca.llm;

import com.example.rca.config.RcaProperties;
import lombok.extern.slf4j.Slf4j;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Fully offline backend for air-gapped environments where no LLM endpoint is reachable
 * from the host at all.
 *
 * <p>Instead of calling a model, it writes the fully-assembled system + user prompt to a file.
 * An engineer can then paste that prompt into an approved Claude interface (the web app on a
 * separate network, a workstation with gateway access, etc.) and feed the response back via
 * the {@code analyze --from-response} path.
 *
 * <p>This guarantees the tool is useful even in the most locked-down environments: the heavy
 * lifting (multi-source signal collection and prompt assembly) still happens automatically;
 * only the model call is performed by a human out-of-band.
 */
@Slf4j
public class OfflineLlmClient implements LlmClient {

    private final RcaProperties.Llm.Offline config;

    public OfflineLlmClient(RcaProperties.Llm.Offline config) {
        this.config = config;
    }

    @Override
    public LlmResponse complete(String systemPrompt, String userPrompt) {
        Path promptPath = Path.of(config.getPromptOutputPath());
        String contents = """
                ===== SYSTEM PROMPT =====
                %s

                ===== USER PROMPT =====
                %s
                """.formatted(systemPrompt, userPrompt);

        try {
            Files.writeString(promptPath, contents);
            log.info("Offline mode: prompt written to {}", promptPath.toAbsolutePath());
        } catch (IOException e) {
            throw new LlmException("Failed to write offline prompt file to " + promptPath, e);
        }

        // Return an empty text response; callers check isOnline() and short-circuit before
        // attempting to parse this into a report.
        return LlmResponse.builder()
                .text("")
                .model("offline")
                .backendId(backendId())
                .build();
    }

    @Override
    public String backendId() {
        return "offline";
    }

    @Override
    public boolean isOnline() {
        return false;
    }

    /** Where the assembled prompt was written, for user messaging. */
    public String promptOutputPath() {
        return config.getPromptOutputPath();
    }
}
