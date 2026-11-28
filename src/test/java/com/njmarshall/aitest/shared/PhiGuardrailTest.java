package com.njmarshall.aitest.shared;

import com.njmarshall.aitest.shared.guardrails.PhiCategory;
import com.njmarshall.aitest.shared.guardrails.PhiInputGuard;
import com.njmarshall.aitest.shared.guardrails.PhiOutputGuard;
import com.njmarshall.aitest.shared.guardrails.ScrubResult;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the PHI guards. These pin two things: that the outbound scrubber redacts the
 * structured identifiers, and that the inbound scanner trips only on high precision identifiers so
 * a false positive never breaks generation.
 */
class PhiGuardrailTest {

    private final PhiInputGuard inputGuard = new PhiInputGuard();
    private final PhiOutputGuard outputGuard = new PhiOutputGuard();

    @Test
    void inputGuardRedactsStructuredIdentifiers() {
        String raw = "Patient SSN 123-45-6789, email john.doe@example.com, call 415-555-0137.";

        ScrubResult result = inputGuard.scrub(raw);

        assertThat(result.hadPhi()).isTrue();
        assertThat(result.scrubbedText())
                .contains(PhiCategory.SSN.token())
                .contains(PhiCategory.EMAIL.token())
                .contains(PhiCategory.PHONE.token())
                .doesNotContain("123-45-6789")
                .doesNotContain("john.doe@example.com");
    }

    @Test
    void inputGuardLeavesCleanTextUntouched() {
        String clean = "POST /prior-authorizations submits a request for procedure 27447.";

        ScrubResult result = inputGuard.scrub(clean);

        assertThat(result.hadPhi()).isFalse();
        assertThat(result.scrubbedText()).isEqualTo(clean);
    }

    @Test
    void inputGuardDetectsLabeledMedicalRecordNumber() {
        ScrubResult result = inputGuard.scrub("Reference MRN: 00482913 for the claim.");

        assertThat(result.hadPhi()).isTrue();
        assertThat(result.scrubbedText()).contains(PhiCategory.MRN.token());
    }

    @Test
    void outputGuardTripsOnHighPrecisionPhi() {
        ScrubResult ssn = outputGuard.scan("leaked 123-45-6789 in a description");
        assertThat(ssn.hadPhi()).isTrue();

        ScrubResult email = outputGuard.scan("contact patient@example.com");
        assertThat(email.hadPhi()).isTrue();
    }

    @Test
    void outputGuardIgnoresBareDatesToAvoidFalsePositives() {
        // A generated test case may legitimately mention a date like 2026-01-02. The inbound
        // scanner must not fail the whole batch over that, so dates are excluded here.
        ScrubResult result = outputGuard.scan("expected effectiveDate is 2026-01-02");

        assertThat(result.hadPhi()).isFalse();
    }

    @Test
    void summaryIsPhiFree() {
        ScrubResult result = inputGuard.scrub("SSN 123-45-6789 and 987-65-4321");

        // The summary reports counts, never the values.
        assertThat(result.summary()).contains("SSN x2");
        assertThat(result.summary()).doesNotContain("123-45-6789");
    }
}
