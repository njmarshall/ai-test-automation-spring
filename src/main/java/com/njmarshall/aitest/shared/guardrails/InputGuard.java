package com.njmarshall.aitest.shared.guardrails;

/**
 * GUARDRAIL, inbound to the model.
 *
 * <p>Scrubs PHI out of text before it is sent to an external LLM. The TestGenerator runs every
 * prompt through this, so no protected health information can leave the process in a prompt. Kept
 * as an interface so a stricter or looser policy can be swapped in without touching the generator.
 */
public interface InputGuard {

    /**
     * Replace every detected PHI identifier with its category token.
     *
     * @param text the raw text about to be sent to the model
     * @return the scrubbed text plus a safe summary of what was redacted
     */
    ScrubResult scrub(String text);
}
