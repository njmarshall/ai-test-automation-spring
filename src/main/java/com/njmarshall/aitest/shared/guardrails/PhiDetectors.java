package com.njmarshall.aitest.shared.guardrails;

import java.util.List;
import java.util.regex.Pattern;

/**
 * The detector library. {@link #all()} is the full set used when scrubbing outbound prompts, where
 * catching more is safer. {@link #highPrecisionOnly()} is the subset used when scanning a model
 * reply, where a false positive would wrongly fail generation.
 *
 * <p>These patterns are intentionally conservative and documented. They catch structured
 * identifiers, which is what regex does well. They do not attempt free text names, street
 * addresses, or clinical narrative, which need an NER model. That boundary is stated plainly so no
 * one mistakes this for complete de identification.
 */
public final class PhiDetectors {

    private static final List<PhiDetector> ALL = List.of(
            // US Social Security number: 123-45-6789
            PhiDetector.of(PhiCategory.SSN, "\\b\\d{3}-\\d{2}-\\d{4}\\b"),

            // Email address
            PhiDetector.of(PhiCategory.EMAIL, "\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b"),

            // Medical record number, label driven: MRN: 00123456 (MRN, MRN#, MR No, etc.)
            PhiDetector.of(PhiCategory.MRN, "(?i)\\bMR[N]?\\s*(?:no\\.?|number|#|:)?\\s*\\d{5,}\\b"),

            // Member or policy id, label driven: Member ID: ABC12345
            PhiDetector.of(PhiCategory.MEMBER_ID,
                    "(?i)\\b(?:member|policy|subscriber)\\s*(?:id|no\\.?|number|#)?\\s*[:#]?\\s*[A-Z0-9]{6,}\\b"),

            // US phone number, with or without separators and country code
            PhiDetector.of(PhiCategory.PHONE,
                    "\\b(?:\\+?1[-.\\s]?)?\\(?\\d{3}\\)?[-.\\s]?\\d{3}[-.\\s]?\\d{4}\\b"),

            // Dates: 01/02/2026, 1-2-26, and ISO 2026-01-02
            PhiDetector.of(PhiCategory.DATE,
                    "\\b(?:\\d{1,2}[/-]\\d{1,2}[/-]\\d{2,4}|\\d{4}-\\d{2}-\\d{2})\\b"),

            // IPv4 address
            PhiDetector.of(PhiCategory.IP_ADDRESS, "\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b")
    );

    private static final List<PhiDetector> HIGH_PRECISION = ALL.stream()
            .filter(d -> d.category().isHighPrecision())
            .toList();

    private PhiDetectors() {
    }

    public static List<PhiDetector> all() {
        return ALL;
    }

    public static List<PhiDetector> highPrecisionOnly() {
        return HIGH_PRECISION;
    }

    /** Exposed for tests that want to assert against the compiled pattern directly. */
    static Pattern patternFor(PhiCategory category) {
        return ALL.stream()
                .filter(d -> d.category() == category)
                .map(PhiDetector::pattern)
                .findFirst()
                .orElseThrow();
    }
}
