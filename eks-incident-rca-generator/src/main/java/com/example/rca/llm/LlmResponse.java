package com.example.rca.llm;

import lombok.Builder;
import lombok.Value;

/**
 * Backend-agnostic result of an LLM completion. Token counts are optional because not every
 * gateway echoes usage data; collectors of provenance should treat -1 as "unknown".
 */
@Value
@Builder
public class LlmResponse {

    /** The text completion returned by the model. */
    String text;

    /** The model identifier that produced the response (as reported by the backend). */
    String model;

    /** Input/prompt tokens, or -1 if the backend did not report it. */
    @Builder.Default
    int promptTokens = -1;

    /** Output/completion tokens, or -1 if the backend did not report it. */
    @Builder.Default
    int completionTokens = -1;

    /** The backend that produced this response (e.g. "gateway:internal-llm"). */
    String backendId;
}
