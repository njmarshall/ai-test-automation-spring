package com.njmarshall.aitest.shared.evaluation;

import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Computes how well a batch of generated tests covers the spec's operations. Pure and deterministic,
 * so it is trivially unit-testable and never costs an LLM call.
 */
public class CoverageAnalyzer {

    public CoverageReport analyze(List<ApiOperation> operations, List<GeneratedTestCase> cases) {
        Set<String> caseKeys = new HashSet<>();
        Map<String, Integer> categoryCounts = new LinkedHashMap<>();
        for (GeneratedTestCase c : cases) {
            caseKeys.add(OperationKey.of(c.method(), c.path()));
            String category = c.category() == null ? "unknown" : c.category();
            categoryCounts.merge(category, 1, Integer::sum);
        }

        int covered = 0;
        List<String> uncovered = new ArrayList<>();
        for (ApiOperation op : operations) {
            String key = OperationKey.of(op.method(), op.path());
            if (caseKeys.contains(key)) {
                covered++;
            } else {
                uncovered.add(key);
            }
        }

        return new CoverageReport(operations.size(), covered, uncovered, categoryCounts);
    }
}
