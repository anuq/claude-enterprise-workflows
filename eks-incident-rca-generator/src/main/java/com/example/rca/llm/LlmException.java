package com.example.rca.llm;

/**
 * Thrown when an LLM backend call fails or the backend is unreachable.
 */
public class LlmException extends RuntimeException {

    public LlmException(String message) {
        super(message);
    }

    public LlmException(String message, Throwable cause) {
        super(message, cause);
    }
}
