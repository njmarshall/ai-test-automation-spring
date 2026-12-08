package com.njmarshall.aitest.shared.evaluation;

import java.util.List;
import java.util.Map;

/**
 * Deterministic coverage result: how many spec operations got at least one generated test, which
 * ones were missed, and how the tests break down by category. No LLM is involved, because this is
 * objectively checkable from the spec and the generated cases.
 *
 * @param operationsTotal    number of operations in the spec
 * @param operationsCovered  how many have at least one matching test
 * @param uncovered          the "METHOD path" keys with no test
 * @param categoryCounts     test count per category (happy-path, validation, ...)
 */
public record CoverageReport(
        int operationsTotal,
        int operationsCovered,
        List<String> uncovered,
        Map<String, Integer> categoryCounts) {

    public CoverageReport {
        uncovered = List.copyOf(uncovered);
        categoryCounts = Map.copyOf(categoryCounts);
    }

    /** Fraction of operations covered, 1.0 when the spec has no operations. */
    public double coverageRatio() {
        if (operationsTotal == 0) {
            return 1.0;
        }
        return (double) operationsCovered / operationsTotal;
    }
}
