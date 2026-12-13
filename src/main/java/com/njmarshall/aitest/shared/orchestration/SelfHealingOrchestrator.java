package com.njmarshall.aitest.shared.orchestration;

import com.njmarshall.aitest.shared.evaluation.EvaluationGate;
import com.njmarshall.aitest.shared.evaluation.EvaluationResult;
import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.List;

/**
 * ORCHESTRATION, the agentic self-healing loop.
 *
 * <p>This is the Spring counterpart of the Python framework's SelfHealingAgent. It ties the other
 * pillars into one closed loop: generate a batch of tests, score it at the {@link EvaluationGate},
 * and if the gate rejects it, feed the specific failure reasons back into generation and try again,
 * up to an attempt budget. Generation already runs through the PHI guards and the observing decorator,
 * so every loop iteration is scrubbed and measured without this class doing anything extra.
 *
 * <p>The loop is deterministic and bounded: it never retries forever, and it reports exactly how
 * many attempts it took and why it stopped. That boundedness is the difference between an agent you
 * can put in CI and one you cannot.
 */
public class SelfHealingOrchestrator {

    private final TestCaseSource source;
    private final EvaluationGate gate;
    private final int maxAttempts;

    public SelfHealingOrchestrator(TestCaseSource source, EvaluationGate gate, int maxAttempts) {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be >= 1");
        }
        this.source = source;
        this.gate = gate;
        this.maxAttempts = maxAttempts;
    }

    /**
     * Generate and score until the batch passes the gate or the attempt budget runs out. On each
     * failed attempt the gate's failure reasons become the feedback for the next generation.
     */
    public HealingResult run(List<ApiOperation> operations) {
        List<String> feedback = List.of();
        List<GeneratedTestCase> lastCases = List.of();
        EvaluationResult lastEvaluation = null;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            List<GeneratedTestCase> cases = source.generate(operations, feedback);
            EvaluationResult evaluation = gate.evaluate(operations, cases);

            lastCases = cases;
            lastEvaluation = evaluation;

            if (evaluation.passed()) {
                return new HealingResult(true, cases, evaluation, attempt);
            }
            // Heal: hand the specific reasons back so the next attempt can address them.
            feedback = evaluation.failures();
        }

        return new HealingResult(false, lastCases, lastEvaluation, maxAttempts);
    }
}
