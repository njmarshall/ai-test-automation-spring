package com.njmarshall.aitest.shared.evaluation;

import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Flags generated cases that reference a method and path not present in the spec. Pure and
 * deterministic: an invented endpoint has an exact, checkable answer, so no LLM is used.
 */
public class HallucinationDetector {

    public HallucinationReport detect(List<ApiOperation> operations, List<GeneratedTestCase> cases) {
        Set<String> operationKeys = new HashSet<>();
        for (ApiOperation op : operations) {
            operationKeys.add(OperationKey.of(op.method(), op.path()));
        }

        List<GeneratedTestCase> hallucinated = cases.stream()
                .filter(c -> !operationKeys.contains(OperationKey.of(c.method(), c.path())))
                .toList();

        return new HallucinationReport(cases.size(), hallucinated);
    }
}
