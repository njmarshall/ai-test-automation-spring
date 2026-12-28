package com.njmarshall.aitest.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.njmarshall.aitest.projects.healthcare.factory.PriorAuthFactory;
import com.njmarshall.aitest.projects.healthcare.model.PriorAuthStatus;
import com.njmarshall.aitest.projects.insurance.model.ClaimStatus;
import com.njmarshall.aitest.shared.client.ApiResponse;
import com.njmarshall.aitest.shared.client.poll.ExponentialBackoffStrategy;
import com.njmarshall.aitest.shared.evaluation.ClaudeTestQualityJudge;
import com.njmarshall.aitest.shared.evaluation.EvaluationException;
import com.njmarshall.aitest.shared.evaluation.QualityScore;
import com.njmarshall.aitest.shared.guardrails.PhiInputGuard;
import com.njmarshall.aitest.shared.guardrails.ScrubResult;
import com.njmarshall.aitest.shared.observability.DriftDetector;
import com.njmarshall.aitest.shared.observability.DriftSignal;
import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Error-path and edge-case tests. The other suites cover the happy paths; these cover the
 * branches they skip: guard clauses, invalid input, empty input and fallbacks. Each test names
 * the one branch it exists to cover.
 */
class ErrorPathTest {

    // ---- ApiResponse -------------------------------------------------------

    @Test
    void is2xxIsTrueOnlyInsideThe200Range() {
        assertThat(new ApiResponse(200, "").is2xx()).isTrue();
        assertThat(new ApiResponse(299, "").is2xx()).isTrue();
        assertThat(new ApiResponse(199, "").is2xx()).isFalse();
        assertThat(new ApiResponse(300, "").is2xx()).isFalse();
        assertThat(new ApiResponse(404, "").is2xx()).isFalse();
    }

    @Test
    void jsonThrowsWhenTheBodyIsNotJson() {
        ApiResponse response = new ApiResponse(500, "Internal Server Error");

        assertThatThrownBy(response::json)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not valid JSON");
    }

    // ---- ExponentialBackoffStrategy ----------------------------------------

    @Test
    void backoffRejectsNegativeDelayAndZeroAttempts() {
        assertThatThrownBy(() -> new ExponentialBackoffStrategy(-1, 1000, 2.0, 5))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExponentialBackoffStrategy(100, 1000, 2.0, 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void backoffClampsToTheCeilingWhenTheDelayOverflows() {
        // A huge multiplier pushes the raw delay to Infinity; it must clamp, not overflow.
        ExponentialBackoffStrategy strategy = new ExponentialBackoffStrategy(1, 1000, 1e308, 10);

        assertThat(strategy.delayMillisFor(5)).isEqualTo(1000);
    }

    // ---- DriftDetector -----------------------------------------------------

    @Test
    void driftDetectorRejectsNonsenseSettings() {
        assertThatThrownBy(() -> new DriftDetector(0, 0.5, 1))
                .isInstanceOf(IllegalArgumentException.class);   // empty window
        assertThatThrownBy(() -> new DriftDetector(3, 0.5, 4))
                .isInstanceOf(IllegalArgumentException.class);   // minSamples > window
        assertThatThrownBy(() -> new DriftDetector(3, 0.0, 1))
                .isInstanceOf(IllegalArgumentException.class);   // no threshold
    }

    @Test
    void driftDetectorStaysQuietWhenTheBaselineIsZero() {
        // A zero baseline cannot give a relative deviation, so the verdict must be NONE.
        // Feeding more values than the window holds also exercises the eviction branch.
        DriftDetector detector = new DriftDetector(3, 0.5, 3);
        detector.observe(0);
        detector.observe(0);
        detector.observe(0);

        assertThat(detector.observe(100)).isEqualTo(DriftSignal.NONE);
    }

    // ---- PHI guard on empty input ------------------------------------------

    @Test
    void inputGuardHandlesNullAndEmptyText() {
        PhiInputGuard guard = new PhiInputGuard();

        ScrubResult fromNull = guard.scrub(null);
        ScrubResult fromEmpty = guard.scrub("");

        assertThat(fromNull.scrubbedText()).isEmpty();
        assertThat(fromNull.hadPhi()).isFalse();
        assertThat(fromEmpty.scrubbedText()).isEmpty();
        assertThat(fromEmpty.totalMatches()).isZero();
        assertThat(fromEmpty.summary()).isEqualTo("no PHI detected");
    }

    // ---- CRTP factory ------------------------------------------------------

    @Test
    void buildManyRejectsANegativeCountAndAllowsZero() {
        assertThatThrownBy(() -> new PriorAuthFactory().buildMany(-1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new PriorAuthFactory().buildMany(0)).isEmpty();
    }

    // ---- Status helpers on unknown states ----------------------------------

    @Test
    void unknownStatesAreNotTerminal() {
        assertThat(PriorAuthStatus.isTerminalState("")).isFalse();
        assertThat(PriorAuthStatus.isTerminalState("SHIPPED")).isFalse();
        assertThat(ClaimStatus.isTerminalState("")).isFalse();
        assertThat(ClaimStatus.isTerminalState("approved")).isFalse(); // case matters
    }

    @Test
    void nullStateIsNotTerminalAndDoesNotThrow() {
        // Regression test: valueOf(null) throws NullPointerException, which the old code
        // did not catch. Both helpers must now return false instead of crashing.
        assertThat(PriorAuthStatus.isTerminalState(null)).isFalse();
        assertThat(ClaimStatus.isTerminalState(null)).isFalse();
    }

    // ---- LLM judge on incomplete verdicts ----------------------------------

    private static final List<ApiOperation> OPS =
            List.of(new ApiOperation("POST", "/claims", null, null, List.of(), true));
    private static final List<GeneratedTestCase> CASES =
            List.of(new GeneratedTestCase("t", "POST", "/claims", "happy-path", "d", 201));

    @Test
    void judgeRejectsAVerdictWithNoScore() {
        ClaudeTestQualityJudge judge = new ClaudeTestQualityJudge(
                (system, user) -> "{\"rationale\": \"forgot the score\"}", new ObjectMapper());

        assertThatThrownBy(() -> judge.judge(OPS, CASES))
                .isInstanceOf(EvaluationException.class);
    }

    @Test
    void judgeDefaultsAMissingRationaleToEmpty() {
        ClaudeTestQualityJudge judge = new ClaudeTestQualityJudge(
                (system, user) -> "{\"score\": 0.8}", new ObjectMapper());

        QualityScore score = judge.judge(OPS, CASES);

        assertThat(score.score()).isEqualTo(0.8);
        assertThat(score.rationale()).isEmpty();
    }
}
