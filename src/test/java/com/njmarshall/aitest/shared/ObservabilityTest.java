package com.njmarshall.aitest.shared;

import com.njmarshall.aitest.shared.observability.AiCallMetric;
import com.njmarshall.aitest.shared.observability.AiCallStats;
import com.njmarshall.aitest.shared.observability.CostModel;
import com.njmarshall.aitest.shared.observability.DriftDetector;
import com.njmarshall.aitest.shared.observability.DriftSignal;
import com.njmarshall.aitest.shared.observability.InMemoryAiObserver;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/** Unit tests for the observability building blocks: drift detection, cost estimation, roll ups. */
class ObservabilityTest {

    // ---- DriftDetector -----------------------------------------------------

    @Test
    void driftDetectorIsQuietDuringWarmup() {
        DriftDetector detector = new DriftDetector(5, 0.5, 3);
        assertThat(detector.observe(100)).isEqualTo(DriftSignal.NONE);
        assertThat(detector.observe(9000)).isEqualTo(DriftSignal.NONE); // still below minSamples
    }

    @Test
    void driftDetectorFlagsHighWhenValueSpikes() {
        DriftDetector detector = new DriftDetector(5, 0.5, 3);
        detector.observe(100);
        detector.observe(100);
        detector.observe(100);
        detector.observe(100);
        assertThat(detector.observe(300)).isEqualTo(DriftSignal.HIGH); // +200% vs baseline 100
    }

    @Test
    void driftDetectorFlagsLowWhenValueDrops() {
        DriftDetector detector = new DriftDetector(5, 0.5, 3);
        detector.observe(100);
        detector.observe(100);
        detector.observe(100);
        assertThat(detector.observe(40)).isEqualTo(DriftSignal.LOW); // -60% vs baseline 100
    }

    // ---- CostModel ---------------------------------------------------------

    @Test
    void costModelEstimatesByModelRate() {
        CostModel costModel = new CostModel();
        // 4000 prompt chars = ~1000 tokens, 2000 completion chars = ~500 tokens.
        // sonnet: 1000/1e6*3 + 500/1e6*15 = 0.003 + 0.0075 = 0.0105
        double cost = costModel.estimateUsd("claude-sonnet-4-6", 4000, 2000);
        assertThat(cost).isCloseTo(0.0105, within(1e-9));
    }

    @Test
    void costModelFallsBackToDefaultForUnknownModel() {
        CostModel costModel = new CostModel();
        double cost = costModel.estimateUsd("some-unknown-model", 4000, 0);
        assertThat(cost).isCloseTo(0.003, within(1e-9)); // default input rate 3.0 per 1M
    }

    // ---- InMemoryAiObserver ------------------------------------------------

    @Test
    void observerSnapshotAggregatesCallsCostAndFailures() {
        InMemoryAiObserver observer = new InMemoryAiObserver();
        observer.record(metric(100, true, 0.01));
        observer.record(metric(200, true, 0.02));
        observer.record(metric(300, false, 0.03));

        AiCallStats stats = observer.snapshot();

        assertThat(stats.totalCalls()).isEqualTo(3);
        assertThat(stats.failures()).isEqualTo(1);
        assertThat(stats.avgLatencyMillis()).isCloseTo(200.0, within(1e-9));
        assertThat(stats.maxLatencyMillis()).isEqualTo(300);
        assertThat(stats.totalEstimatedCostUsd()).isCloseTo(0.06, within(1e-9));
        assertThat(stats.successRate()).isCloseTo(2.0 / 3.0, within(1e-9));
    }

    @Test
    void emptyObserverReportsCleanDefaults() {
        AiCallStats stats = new InMemoryAiObserver().snapshot();
        assertThat(stats.totalCalls()).isZero();
        assertThat(stats.successRate()).isEqualTo(1.0);
    }

    private static AiCallMetric metric(long latency, boolean success, double cost) {
        return new AiCallMetric(
                "claude-sonnet-4-6", 400, 200, latency, success,
                success ? null : "StubError", System.currentTimeMillis(), cost);
    }
}
