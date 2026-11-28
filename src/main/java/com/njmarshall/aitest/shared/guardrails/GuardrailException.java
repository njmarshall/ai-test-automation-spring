package com.njmarshall.aitest.shared.guardrails;

/**
 * Thrown when a guardrail fails closed, for example when a model reply contains PHI that should
 * never have come back. The message carries only a PHI-free summary, never the offending text.
 */
public class GuardrailException extends RuntimeException {

    public GuardrailException(String message) {
        super(message);
    }
}
