package com.example.rca.service;

import com.example.rca.model.IncidentBundle;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Persists and loads {@link IncidentBundle} objects as JSON.
 *
 * <p>This is what makes the split {@code collect} / {@code analyze} workflow possible:
 * a locked-down collection host (with cluster/Kafka/Oracle access but no outbound internet)
 * writes a bundle file, which is then carried to an analysis host (with LLM gateway access
 * but no infra credentials) where it is read back and analyzed.
 *
 * <p>The bundle is plain JSON so it can be inspected, redacted, or hand-edited before analysis
 * if an organization's data-handling policy requires scrubbing sensitive log content.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BundleStore {

    private final ObjectMapper objectMapper;

    /**
     * Writes the bundle to the given path as pretty-printed JSON.
     */
    public void write(IncidentBundle bundle, Path path) {
        try {
            String json = objectMapper.writerWithDefaultPrettyPrinter()
                    .writeValueAsString(bundle);
            Files.writeString(path, json);
            log.info("Incident bundle written to {} ({} bytes)",
                    path.toAbsolutePath(), json.length());
        } catch (IOException e) {
            throw new BundlePersistenceException(
                    "Failed to write incident bundle to " + path, e);
        }
    }

    /**
     * Reads a bundle previously written by {@link #write}.
     */
    public IncidentBundle read(Path path) {
        try {
            if (!Files.exists(path)) {
                throw new BundlePersistenceException(
                        "Incident bundle file not found: " + path.toAbsolutePath());
            }
            String json = Files.readString(path);
            IncidentBundle bundle = objectMapper.readValue(json, IncidentBundle.class);
            log.info("Incident bundle loaded from {} (namespace={})",
                    path.toAbsolutePath(), bundle.getNamespace());
            return bundle;
        } catch (IOException e) {
            throw new BundlePersistenceException(
                    "Failed to read incident bundle from " + path, e);
        }
    }

    /** Thrown when a bundle cannot be written or read. */
    public static class BundlePersistenceException extends RuntimeException {
        public BundlePersistenceException(String message) {
            super(message);
        }
        public BundlePersistenceException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
