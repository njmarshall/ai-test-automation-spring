package com.njmarshall.aitest.shared.guardrails;

import java.util.regex.Pattern;

/**
 * One PHI category paired with the compiled pattern that finds it. Patterns are compiled once and
 * reused, which matters because the guards are singletons shared across the whole suite.
 *
 * @param category the kind of PHI this detector finds
 * @param pattern  the compiled regular expression that matches it
 */
public record PhiDetector(PhiCategory category, Pattern pattern) {

    static PhiDetector of(PhiCategory category, String regex) {
        return new PhiDetector(category, Pattern.compile(regex));
    }

    static PhiDetector of(PhiCategory category, String regex, int flags) {
        return new PhiDetector(category, Pattern.compile(regex, flags));
    }
}
