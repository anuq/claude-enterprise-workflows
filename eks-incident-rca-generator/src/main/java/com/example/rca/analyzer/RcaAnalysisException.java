package com.example.rca.analyzer;

/**
 * Thrown when the Claude-powered RCA analysis fails (API error, parse failure, etc.).
 */
public class RcaAnalysisException extends RuntimeException {

    public RcaAnalysisException(String message) {
        super(message);
    }

    public RcaAnalysisException(String message, Throwable cause) {
        super(message, cause);
    }
}
