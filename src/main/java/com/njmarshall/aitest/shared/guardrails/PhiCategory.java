package com.njmarshall.aitest.shared.guardrails;

/**
 * The kinds of protected health information (PHI) this framework detects. These map to several of
 * the 18 HIPAA identifiers that can appear as structured text. Free text names are deliberately
 * not here: names are not reliably detectable by regex and need a named entity model, which is a
 * known limitation called out rather than faked.
 *
 * <p>Each category carries two things: the token its matches are replaced with when scrubbing, and
 * whether it is high precision. High precision categories almost never match anything that is not
 * truly PHI, so they are safe to use when scanning a model's reply, where a false positive would
 * needlessly fail generation. Lower precision categories (dates, bare phone or member numbers) are
 * used only on the outbound path, where over redaction is the safe direction.
 */
public enum PhiCategory {

    SSN("[REDACTED-SSN]", true),
    EMAIL("[REDACTED-EMAIL]", true),
    MRN("[REDACTED-MRN]", true),
    PHONE("[REDACTED-PHONE]", false),
    MEMBER_ID("[REDACTED-MEMBER-ID]", false),
    DATE("[REDACTED-DATE]", false),
    IP_ADDRESS("[REDACTED-IP]", false);

    private final String token;
    private final boolean highPrecision;

    PhiCategory(String token, boolean highPrecision) {
        this.token = token;
        this.highPrecision = highPrecision;
    }

    /** The placeholder that replaces a match of this category when scrubbing. */
    public String token() {
        return token;
    }

    /** True when matches are unambiguous enough to scan a model reply without false positives. */
    public boolean isHighPrecision() {
        return highPrecision;
    }
}
