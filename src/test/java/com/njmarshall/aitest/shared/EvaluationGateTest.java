package com.njmarshall.aitest.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.njmarshall.aitest.shared.evaluation.ClaudeTestQualityJudge;
import com.njmarshall.aitest.shared.evaluation.CoverageAnalyzer;
import com.njmarshall.aitest.shared.evaluation.EvaluationException;
import com.njmarshall.aitest.shared.evaluation.EvaluationGate;
import com.njmarshall.aitest.shared.evaluation.EvaluationResult;
import com.njmarshall.aitest.shared.evaluation.EvaluationThresholds;
import com.njmarshall.aitest.shared.evaluation.HallucinationDetector;
import com.njmarshall.aitest.shared.evaluation.QualityScore;
import com.njmarshall.aitest.shared.evaluation.TestQualityJudge;
import com.njmarshall.aitest.shared.llm.LlmClient;
import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

/** The LLM-as-judge tier and the combined gate. */
class EvaluationGateTest {

    private static final EvaluationThresholds THRESHOLDS = new EvaluationThresholds(0.80, 0.0, 0.70);

    private static ApiOperation op(String method, String path) {
        return new ApiOperation(method, path, null, null, List.of(), false);
    }

    private static GeneratedTestCase testCase(String method, String path) {
        return new GeneratedTestCase("t", method, path, "happy-path", "desc", 200);
    }

    private EvaluationGate gateWithJudge(TestQualityJudge judge) {
        return new EvaluationGate(new CoverageAnalyzer(), new HallucinationDetector(), judge, THRESHOLDS);
    }

    // ---- ClaudeTestQualityJudge (LLM-as-judge) -----------------------------

    @Test
    void judgeParsesScoreAndRationaleFromModelJson() {
        LlmClient stub = (system, user) -> "{\"score\": 0.88, \"rationale\": \"plausible statuses\"}";
        ClaudeTestQualityJudge judge = new ClaudeTestQualityJudge(stub, new ObjectMapper());

        QualityScore score = judge.judge(List.of(op("POST", "/claims")), List.of(testCase("POST", "/claims")));

        assertThat(score.score()).isCloseTo(0.88, within(1e-9));
        assertThat(score.rationale()).isEqualTo("plausible statuses");
    }

    @Test
    void judgeToleratesMarkdownFencesAndClampsScore() {
        LlmClient fenced = (system, user) -> "```json\n{\"score\": 1.4, \"rationale\": \"x\"}\n```";
        ClaudeTestQualityJudge judge = new ClaudeTestQualityJudge(fenced, new ObjectMapper());

        QualityScore score = judge.judge(List.of(op("POST", "/claims")), List.of(testCase("POST", "/claims")));

        assertThat(score.score()).isEqualTo(1.0); // clamped from 1.4
    }

    @Test
    void judgeThrowsOnUnparseableReply() {
        LlmClient garbage = (system, user) -> "not json at all";
        ClaudeTestQualityJudge judge = new ClaudeTestQualityJudge(garbage, new ObjectMapper());

        assertThatThrownBy(() -> judge.judge(List.of(op("POST", "/claims")), List.of(testCase("POST", "/claims"))))
                .isInstanceOf(EvaluationException.class);
    }

    // ---- EvaluationGate ----------------------------------------------------

    @Test
    void passesWhenAllThreeDimensionsClearTheBar() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"), op("GET", "/claims/{id}"));
        List<GeneratedTestCase> cases = List.of(
                testCase("POST", "/claims"), testCase("GET", "/claims/{id}"));
        EvaluationGate gate = gateWithJudge((o, c) -> new QualityScore(0.9, "good"));

        EvaluationResult result = gate.evaluate(ops, cases);

        assertThat(result.passed()).isTrue();
        assertThat(result.failures()).isEmpty();
    }

    @Test
    void failsOnLowCoverage() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"), op("GET", "/claims/{id}"));
        List<GeneratedTestCase> cases = List.of(testCase("POST", "/claims")); // 1 of 2
        EvaluationGate gate = gateWithJudge((o, c) -> new QualityScore(0.9, "good"));

        EvaluationResult result = gate.evaluate(ops, cases);

        assertThat(result.passed()).isFalse();
        assertThat(result.failures()).anySatisfy(f -> assertThat(f).contains("coverage"));
    }

    @Test
    void failsOnHallucination() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"), op("GET", "/claims/{id}"));
        List<GeneratedTestCase> cases = List.of(
                testCase("POST", "/claims"), testCase("GET", "/claims/{id}"), testCase("GET", "/invented"));
        EvaluationGate gate = gateWithJudge((o, c) -> new QualityScore(0.9, "good"));

        EvaluationResult result = gate.evaluate(ops, cases);

        assertThat(result.passed()).isFalse();
        assertThat(result.failures()).anySatisfy(f -> assertThat(f).contains("hallucination"));
    }

    @Test
    void failsOnLowQuality() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"));
        List<GeneratedTestCase> cases = List.of(testCase("POST", "/claims"));
        EvaluationGate gate = gateWithJudge((o, c) -> new QualityScore(0.5, "weak"));

        EvaluationResult result = gate.evaluate(ops, cases);

        assertThat(result.passed()).isFalse();
        assertThat(result.failures()).anySatisfy(f -> assertThat(f).contains("quality"));
    }

    @Test
    void emptyBatchFailsClosedWithoutCallingTheJudge() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"));
        TestQualityJudge judgeThatMustNotRun = (o, c) -> {
            throw new AssertionError("judge must not be called for an empty batch");
        };
        EvaluationGate gate = gateWithJudge(judgeThatMustNotRun);

        EvaluationResult result = gate.evaluate(ops, List.of());

        assertThat(result.passed()).isFalse();
        assertThat(result.failures()).isNotEmpty();
    }
}
