package com.njmarshall.aitest.shared.guardrails;

/**
 * Default {@link OutputGuard}. Scans with the high precision detector set only, because here a
 * false positive would wrongly discard a valid batch of generated tests. SSN, email, and a labeled
 * medical record number essentially never appear by accident in API test JSON, so a hit is a real
 * signal that something leaked.
 */
public class PhiOutputGuard implements OutputGuard {

    @Override
    public ScrubResult scan(String text) {
        return PhiScanner.run(text, PhiDetectors.highPrecisionOnly());
    }
}
