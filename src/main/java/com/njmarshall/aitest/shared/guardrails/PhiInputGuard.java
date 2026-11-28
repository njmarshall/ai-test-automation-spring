package com.njmarshall.aitest.shared.guardrails;

/**
 * Default {@link InputGuard}. Scrubs with the full detector set, because on the outbound path
 * catching too much is the safe failure. A redacted token in a prompt costs nothing; a leaked
 * identifier is the thing we are preventing.
 */
public class PhiInputGuard implements InputGuard {

    @Override
    public ScrubResult scrub(String text) {
        return PhiScanner.run(text, PhiDetectors.all());
    }
}
