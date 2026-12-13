package com.njmarshall.aitest.shared;

import com.njmarshall.aitest.shared.evaluation.CoverageAnalyzer;
import com.njmarshall.aitest.shared.evaluation.EvaluationGate;
import com.njmarshall.aitest.shared.evaluation.EvaluationThresholds;
import com.njmarshall.aitest.shared.evaluation.HallucinationDetector;
import com.njmarshall.aitest.shared.evaluation.QualityScore;
import com.njmarshall.aitest.shared.orchestration.HealingResult;
import com.njmarshall.aitest.shared.orchestration.SelfHealingOrchestrator;
import com.njmarshall.aitest.shared.orchestration.TestCaseSource;
import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the agentic self-healing loop: generate, score, and on failure feed the reasons back and
 * retry. Uses a real {@link EvaluationGate} (so coverage genuinely decides pass/fail) and a scripted
 * generator, so the loop is exercised end to end with no LLM.
 */
class SelfHealingOrchestratorTest {

    private static final List<ApiOperation> OPS = List.of(
            op("POST", "/claims"), op("GET", "/claims/{id}"));

    // Covers only 1 of 2 operations -> below the 0.80 coverage bar -> gate fails.
    private static final List<GeneratedTestCase> WEAK = List.of(tc("POST", "/claims"));
    // Covers both -> passes.
    private static final List<GeneratedTestCase> STRONG = List.of(
            tc("POST", "/claims"), tc("GET", "/claims/{id}"));

    private static ApiOperation op(String method, String path) {
        return new ApiOperation(method, path, null, null, List.of(), false);
    }

    private static GeneratedTestCase tc(String method, String path) {
        return new GeneratedTestCase("t", method, path, "happy-path", "desc", 200);
    }

    /** Real gate; quality is stubbed high so coverage is what decides the outcome. */
    private EvaluationGate gate() {
        return new EvaluationGate(
                new CoverageAnalyzer(),
                new HallucinationDetector(),
                (o, c) -> new QualityScore(0.9, "good"),
                new EvaluationThresholds(0.80, 0.0, 0.70));
    }

    /** Returns each scripted batch in turn, repeating the last, and records the feedback it saw. */
    private static final class ScriptedSource implements TestCaseSource {
        private final Deque<List<GeneratedTestCase>> batches;
        final List<List<String>> feedbackSeen = new ArrayList<>();

        ScriptedSource(List<List<GeneratedTestCase>> sequence) {
            this.batches = new ArrayDeque<>(sequence);
        }

        @Override
        public List<GeneratedTestCase> generate(List<ApiOperation> operations, List<String> feedback) {
            feedbackSeen.add(feedback);
            return batches.size() > 1 ? batches.poll() : batches.peek();
        }
    }

    @Test
    void healsOnRetryUsingTheGatesFeedback() {
        ScriptedSource source = new ScriptedSource(List.of(WEAK, STRONG));
        SelfHealingOrchestrator orchestrator = new SelfHealingOrchestrator(source, gate(), 3);

        HealingResult result = orchestrator.run(OPS);

        assertThat(result.healed()).isTrue();
        assertThat(result.attempts()).isEqualTo(2);
        assertThat(result.finalCases()).isEqualTo(STRONG);

        // First attempt had no feedback; the retry was handed the coverage failure to fix.
        assertThat(source.feedbackSeen.get(0)).isEmpty();
        assertThat(source.feedbackSeen.get(1)).anySatisfy(f -> assertThat(f).contains("coverage"));
    }

    @Test
    void passesOnTheFirstAttemptWhenTheBatchIsGood() {
        ScriptedSource source = new ScriptedSource(List.of(STRONG));
        SelfHealingOrchestrator orchestrator = new SelfHealingOrchestrator(source, gate(), 3);

        HealingResult result = orchestrator.run(OPS);

        assertThat(result.healed()).isTrue();
        assertThat(result.attempts()).isEqualTo(1);
        assertThat(source.feedbackSeen).hasSize(1);
        assertThat(source.feedbackSeen.get(0)).isEmpty();
    }

    @Test
    void givesUpAfterTheAttemptBudgetWhenItNeverPasses() {
        ScriptedSource source = new ScriptedSource(List.of(WEAK)); // always weak
        SelfHealingOrchestrator orchestrator = new SelfHealingOrchestrator(source, gate(), 2);

        HealingResult result = orchestrator.run(OPS);

        assertThat(result.healed()).isFalse();
        assertThat(result.attempts()).isEqualTo(2);
        assertThat(result.evaluation().passed()).isFalse();
    }

    @Test
    void rejectsANonsenseAttemptBudget() {
        assertThatThrownBy(() -> new SelfHealingOrchestrator(new ScriptedSource(List.of(STRONG)), gate(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
