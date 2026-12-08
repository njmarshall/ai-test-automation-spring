package com.njmarshall.aitest.shared.evaluation;

import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.ArrayList;
import java.util.List;

/**
 * The "before merge" gate. Runs the two deterministic checks and the LLM-as-judge, applies the
 * thresholds, and returns a pass or fail with reasons. This is the single entry point a caller uses
 * to decide whether a batch of AI-generated tests is trustworthy enough to keep.
 *
 * <p>Order matters for cost: the cheap deterministic checks run first, and the judge (the only part
 * that costs an LLM call) is skipped entirely when there is nothing to judge.
 */
public class EvaluationGate {

    private final CoverageAnalyzer coverageAnalyzer;
    private final HallucinationDetector hallucinationDetector;
    private final TestQualityJudge qualityJudge;
    private final EvaluationThresholds thresholds;

    public EvaluationGate(CoverageAnalyzer coverageAnalyzer,
                          HallucinationDetector hallucinationDetector,
                          TestQualityJudge qualityJudge,
                          EvaluationThresholds thresholds) {
        this.coverageAnalyzer = coverageAnalyzer;
        this.hallucinationDetector = hallucinationDetector;
        this.qualityJudge = qualityJudge;
        this.thresholds = thresholds;
    }

    public EvaluationResult evaluate(List<ApiOperation> operations, List<GeneratedTestCase> cases) {
        CoverageReport coverage = coverageAnalyzer.analyze(operations, cases);
        HallucinationReport hallucination = hallucinationDetector.detect(operations, cases);

        // Nothing to judge: fail closed without spending an LLM call.
        if (cases.isEmpty()) {
            QualityScore none = new QualityScore(0.0, "no generated tests to evaluate");
            return new EvaluationResult(coverage, hallucination, none, false,
                    List.of("no generated tests to evaluate"));
        }

        QualityScore quality = qualityJudge.judge(operations, cases);

        List<String> failures = new ArrayList<>();
        if (coverage.coverageRatio() < thresholds.minCoverageRatio()) {
            failures.add(String.format("coverage %.2f below minimum %.2f",
                    coverage.coverageRatio(), thresholds.minCoverageRatio()));
        }
        if (hallucination.hallucinationRatio() > thresholds.maxHallucinationRatio()) {
            failures.add(String.format("hallucination %.2f above maximum %.2f",
                    hallucination.hallucinationRatio(), thresholds.maxHallucinationRatio()));
        }
        if (quality.score() < thresholds.minQualityScore()) {
            failures.add(String.format("quality %.2f below minimum %.2f",
                    quality.score(), thresholds.minQualityScore()));
        }

        return new EvaluationResult(coverage, hallucination, quality, failures.isEmpty(), failures);
    }
}
