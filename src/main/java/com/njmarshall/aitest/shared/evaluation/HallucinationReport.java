package com.njmarshall.aitest.shared.evaluation;

import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.List;

/**
 * Deterministic hallucination result: generated cases that reference a method and path the spec does
 * not contain. The model is told not to invent endpoints, and this is the check that catches it when
 * it does. No LLM is involved, because "is this path in the spec" has an exact answer.
 *
 * @param totalCases    how many cases were checked
 * @param hallucinated  the cases that reference an operation not in the spec
 */
public record HallucinationReport(int totalCases, List<GeneratedTestCase> hallucinated) {

    public HallucinationReport {
        hallucinated = List.copyOf(hallucinated);
    }

    public int hallucinationCount() {
        return hallucinated.size();
    }

    /** Fraction of cases that hallucinated, 0.0 when there are no cases. */
    public double hallucinationRatio() {
        if (totalCases == 0) {
            return 0.0;
        }
        return (double) hallucinated.size() / totalCases;
    }
}
