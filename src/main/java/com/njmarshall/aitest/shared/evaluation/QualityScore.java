package com.njmarshall.aitest.shared.evaluation;

/**
 * The subjective quality verdict from the LLM-as-judge: a 0..1 score and a short rationale. This is
 * the one dimension that genuinely needs a model, because "are these tests realistic and correct"
 * is a judgment call, not a lookup.
 *
 * @param score     0.0 (poor) to 1.0 (excellent)
 * @param rationale one or two sentences explaining the score
 */
public record QualityScore(double score, String rationale) {
}
