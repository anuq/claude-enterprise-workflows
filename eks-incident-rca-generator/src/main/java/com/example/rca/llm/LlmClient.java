package com.example.rca.llm;

/**
 * Abstraction over the LLM backend used to generate the RCA.
 *
 * <p>Enterprises reach Claude in different ways depending on their security posture:
 * <ul>
 *   <li>{@code GatewayLlmClient} — an internal LLM gateway/proxy (the common enterprise case;
 *       outbound traffic to {@code api.anthropic.com} is blocked, but an approved internal
 *       gateway forwards requests). This is the default.</li>
 *   <li>{@code AnthropicApiLlmClient} — the direct Anthropic Messages API, for environments
 *       that permit outbound access.</li>
 *   <li>{@code OfflineLlmClient} — writes the assembled prompt to a file instead of calling
 *       anything, so an engineer can paste it into an approved Claude interface manually.</li>
 * </ul>
 *
 * <p>Keeping this as a narrow interface means the analyzer never knows or cares how Claude
 * is reached — only that it can send a system + user prompt and get text back.
 */
public interface LlmClient {

    /**
     * Sends a system prompt and user prompt to the LLM and returns the text completion.
     *
     * @param systemPrompt the system / role-establishing prompt
     * @param userPrompt   the user prompt (the incident bundle + output contract)
     * @return the model's text response
     * @throws LlmException if the backend fails or is unreachable
     */
    LlmResponse complete(String systemPrompt, String userPrompt);

    /**
     * @return a short identifier of this backend for logging and report provenance,
     *         e.g. "gateway:internal-llm", "anthropic-api", "offline".
     */
    String backendId();

    /**
     * @return whether this backend actually performs a network call. {@code false} for the
     *         offline backend, which lets callers short-circuit and inform the user that a
     *         prompt file was written instead of a report.
     */
    default boolean isOnline() {
        return true;
    }
}
