package com.njmarshall.aitest.shared.orchestration;

import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.List;

/**
 * The generation seam the self-healing loop drives. It is a generator that can also take feedback:
 * on a retry, the orchestrator hands back the reasons the previous batch was rejected so the next
 * attempt can address them.
 *
 * <p>Keeping this as an interface lets the orchestrator loop be unit-tested with a simple stub that
 * returns a weak batch first and a strong one once it has seen feedback, which is exactly how you
 * prove self-healing without an LLM. {@code TestGenerator} is the production implementation.
 */
public interface TestCaseSource {

    /**
     * @param operations the operations to generate tests for
     * @param feedback   reasons the previous attempt failed; empty on the first attempt
     * @return the generated test cases
     */
    List<GeneratedTestCase> generate(List<ApiOperation> operations, List<String> feedback);
}
