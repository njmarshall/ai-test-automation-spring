package com.njmarshall.aitest.shared.guardrails;

/**
 * GUARDRAIL, outbound from the model.
 *
 * <p>Scans a model reply for PHI. Defense in depth: the prompt was already scrubbed, so a clean
 * model should never echo PHI, but if it does, that is a leak and the caller fails closed. Uses
 * only high precision detectors, because here a false positive would needlessly discard a valid
 * batch of generated tests.
 */
public interface OutputGuard {

    /**
     * Scan text for PHI without altering it.
     *
     * @param text the model reply
     * @return findings; {@link ScrubResult#hadPhi()} true means the caller should reject the reply
     */
    ScrubResult scan(String text);
}
