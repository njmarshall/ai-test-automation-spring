package com.njmarshall.aitest.shared.guardrails;

import java.util.List;

/**
 * The outcome of running a guard over some text: the cleaned text, plus a safe summary of what was
 * found. Used both ways. On the outbound path the {@link #scrubbedText()} is what gets sent to the
 * model. On the inbound path the text is ignored and only the {@link #findings()} matter, because
 * finding any PHI in a model reply is a fail closed condition.
 *
 * @param scrubbedText the text with every detected PHI match replaced by its category token
 * @param findings     per category counts, never the raw values
 */
public record ScrubResult(String scrubbedText, List<PhiFinding> findings) {

    public ScrubResult {
        findings = List.copyOf(findings);
    }

    /** True when at least one PHI match was found. */
    public boolean hadPhi() {
        return !findings.isEmpty();
    }

    /** Total matches across all categories. */
    public int totalMatches() {
        return findings.stream().mapToInt(PhiFinding::count).sum();
    }

    /** A short, PHI-free description for logs and error messages, e.g. "SSN x1, EMAIL x2". */
    public String summary() {
        if (findings.isEmpty()) {
            return "no PHI detected";
        }
        return findings.stream()
                .map(f -> f.category() + " x" + f.count())
                .reduce((a, b) -> a + ", " + b)
                .orElse("no PHI detected");
    }
}
