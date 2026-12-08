package com.njmarshall.aitest.shared;

import com.njmarshall.aitest.shared.evaluation.CoverageAnalyzer;
import com.njmarshall.aitest.shared.evaluation.CoverageReport;
import com.njmarshall.aitest.shared.evaluation.HallucinationDetector;
import com.njmarshall.aitest.shared.evaluation.HallucinationReport;
import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** The deterministic tier of the evaluation pillar: coverage and hallucination, no LLM involved. */
class CoverageAndHallucinationTest {

    private final CoverageAnalyzer coverage = new CoverageAnalyzer();
    private final HallucinationDetector hallucination = new HallucinationDetector();

    private static ApiOperation op(String method, String path) {
        return new ApiOperation(method, path, null, null, List.of(), false);
    }

    private static GeneratedTestCase testCase(String method, String path, String category) {
        return new GeneratedTestCase("t", method, path, category, "desc", 200);
    }

    @Test
    void fullCoverageWhenEveryOperationHasATest() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"), op("GET", "/claims/{id}"));
        List<GeneratedTestCase> cases = List.of(
                testCase("POST", "/claims", "happy-path"),
                testCase("GET", "/claims/{id}", "happy-path"));

        CoverageReport report = coverage.analyze(ops, cases);

        assertThat(report.operationsTotal()).isEqualTo(2);
        assertThat(report.operationsCovered()).isEqualTo(2);
        assertThat(report.coverageRatio()).isCloseTo(1.0, within(1e-9));
        assertThat(report.uncovered()).isEmpty();
    }

    @Test
    void partialCoverageListsTheMissedOperation() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"), op("GET", "/claims/{id}"));
        List<GeneratedTestCase> cases = List.of(testCase("POST", "/claims", "happy-path"));

        CoverageReport report = coverage.analyze(ops, cases);

        assertThat(report.coverageRatio()).isCloseTo(0.5, within(1e-9));
        assertThat(report.uncovered()).containsExactly("GET /claims/{id}");
    }

    @Test
    void coverageCountsCategories() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"));
        List<GeneratedTestCase> cases = List.of(
                testCase("POST", "/claims", "happy-path"),
                testCase("POST", "/claims", "validation"),
                testCase("POST", "/claims", "validation"));

        CoverageReport report = coverage.analyze(ops, cases);

        assertThat(report.categoryCounts()).containsEntry("happy-path", 1);
        assertThat(report.categoryCounts()).containsEntry("validation", 2);
    }

    @Test
    void methodMatchingIsCaseInsensitive() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"));
        List<GeneratedTestCase> cases = List.of(testCase("post", "/claims", "happy-path"));

        assertThat(coverage.analyze(ops, cases).coverageRatio()).isCloseTo(1.0, within(1e-9));
    }

    @Test
    void hallucinationFlagsInventedEndpoints() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"));
        List<GeneratedTestCase> cases = List.of(
                testCase("POST", "/claims", "happy-path"),
                testCase("GET", "/totally-made-up", "happy-path"));

        HallucinationReport report = hallucination.detect(ops, cases);

        assertThat(report.totalCases()).isEqualTo(2);
        assertThat(report.hallucinationCount()).isEqualTo(1);
        assertThat(report.hallucinationRatio()).isCloseTo(0.5, within(1e-9));
        assertThat(report.hallucinated()).singleElement()
                .satisfies(c -> assertThat(c.path()).isEqualTo("/totally-made-up"));
    }

    @Test
    void noHallucinationWhenEveryCaseMatchesAnOperation() {
        List<ApiOperation> ops = List.of(op("POST", "/claims"), op("GET", "/claims/{id}"));
        List<GeneratedTestCase> cases = List.of(
                testCase("POST", "/claims", "happy-path"),
                testCase("GET", "/claims/{id}", "boundary"));

        HallucinationReport report = hallucination.detect(ops, cases);

        assertThat(report.hallucinationCount()).isZero();
        assertThat(report.hallucinationRatio()).isCloseTo(0.0, within(1e-9));
    }
}
