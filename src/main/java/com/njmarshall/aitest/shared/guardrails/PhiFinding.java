package com.njmarshall.aitest.shared.guardrails;

/**
 * A count of how many times one PHI category was found. Deliberately carries only the category and
 * the count, never the matched text. Logging the actual PHI value would defeat the purpose of the
 * guardrail, so findings are safe to log, surface in CI, and attach to observability.
 *
 * @param category the kind of PHI
 * @param count    how many matches were found
 */
public record PhiFinding(PhiCategory category, int count) {
}
