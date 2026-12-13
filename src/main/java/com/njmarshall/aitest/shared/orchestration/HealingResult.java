package com.njmarshall.aitest.shared.orchestration;

import com.njmarshall.aitest.shared.evaluation.EvaluationResult;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.List;

/**
 * The outcome of a self-healing run: whether a batch finally passed the gate, the cases from the
 * final attempt, the final evaluation, and how many attempts it took. This is what a CI step acts
 * on, keep the batch if healed, otherwise fail the job with the evaluation reasons.
 *
 * @param healed      true if a batch passed the gate within the attempt budget
 * @param finalCases  the cases from the last attempt (the passing batch when healed)
 * @param evaluation  the evaluation of the last attempt
 * @param attempts    how many generate-and-score cycles ran
 */
public record HealingResult(
        boolean healed,
        List<GeneratedTestCase> finalCases,
        EvaluationResult evaluation,
        int attempts) {

    public HealingResult {
        finalCases = List.copyOf(finalCases);
    }

    /** One-line, log-friendly summary. */
    public String summary() {
        return String.format("self-healing %s after %d attempt(s) | %s",
                healed ? "HEALED" : "GAVE UP", attempts, evaluation.summary());
    }
}
