package com.njmarshall.aitest.shared.evaluation;

/**
 * The bar a generated batch must clear to be trusted. Three dials: minimum coverage, maximum
 * tolerated hallucination, and minimum judge quality. Kept as data so a team can tune the gate
 * without touching code.
 *
 * @param minCoverageRatio      lowest acceptable fraction of operations covered
 * @param maxHallucinationRatio highest acceptable fraction of cases that invented an endpoint
 * @param minQualityScore       lowest acceptable judge score
 */
public record EvaluationThresholds(
        double minCoverageRatio,
        double maxHallucinationRatio,
        double minQualityScore) {

    /** Sensible starting bar: 80% coverage, zero hallucination tolerated, 0.7 quality. */
    public static EvaluationThresholds defaults() {
        return new EvaluationThresholds(0.80, 0.0, 0.70);
    }
}
