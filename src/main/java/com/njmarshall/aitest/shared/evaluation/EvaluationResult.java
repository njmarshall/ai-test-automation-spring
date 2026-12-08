package com.njmarshall.aitest.shared.evaluation;

import java.util.List;

/**
 * The combined verdict from the {@link EvaluationGate}: the three reports, plus whether the batch
 * passed the thresholds and, if not, the specific reasons. This is the object a CI step or a merge
 * gate would act on.
 *
 * @param coverage      deterministic coverage report
 * @param hallucination deterministic hallucination report
 * @param quality       LLM-as-judge quality score
 * @param passed        true when every threshold was met
 * @param failures      human-readable reasons, empty when passed
 */
public record EvaluationResult(
        CoverageReport coverage,
        HallucinationReport hallucination,
        QualityScore quality,
        boolean passed,
        List<String> failures) {

    public EvaluationResult {
        failures = List.copyOf(failures);
    }

    /** One-line, log-friendly summary. */
    public String summary() {
        return String.format(
                "evaluation %s | coverage=%.0f%% hallucination=%.0f%% quality=%.2f%s",
                passed ? "PASSED" : "FAILED",
                coverage.coverageRatio() * 100,
                hallucination.hallucinationRatio() * 100,
                quality.score(),
                failures.isEmpty() ? "" : " | " + String.join("; ", failures));
    }
}
