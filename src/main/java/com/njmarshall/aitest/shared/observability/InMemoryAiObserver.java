package com.njmarshall.aitest.shared.observability;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Default {@link AiObserver}. Keeps every metric in memory, rolls them up into {@link AiCallStats}
 * on demand, and feeds each call's latency through a {@link DriftDetector} so the latest drift
 * verdict is always available. Good enough for a test run and for a demo; a production build would
 * push the same metrics to a time series backend.
 */
public class InMemoryAiObserver implements AiObserver {

    private final List<AiCallMetric> metrics = Collections.synchronizedList(new ArrayList<>());
    private final DriftDetector latencyDrift;
    private volatile DriftSignal lastLatencyDrift = DriftSignal.NONE;

    public InMemoryAiObserver() {
        // Baseline of the last 5 calls, flag a 50 percent latency deviation, judge after 3 samples.
        this(new DriftDetector(5, 0.5, 3));
    }

    public InMemoryAiObserver(DriftDetector latencyDrift) {
        this.latencyDrift = latencyDrift;
    }

    @Override
    public void record(AiCallMetric metric) {
        metrics.add(metric);
        lastLatencyDrift = latencyDrift.observe(metric.latencyMillis());
    }

    /** The drift verdict for the most recently recorded call. */
    public DriftSignal lastLatencyDrift() {
        return lastLatencyDrift;
    }

    /** An immutable copy of everything recorded so far. */
    public List<AiCallMetric> metrics() {
        synchronized (metrics) {
            return List.copyOf(metrics);
        }
    }

    /** Roll up the recorded calls. Cheap enough to call at the end of a run. */
    public AiCallStats snapshot() {
        synchronized (metrics) {
            int total = metrics.size();
            if (total == 0) {
                return new AiCallStats(0, 0, 0.0, 0L, 0.0);
            }
            int failures = 0;
            long sumLatency = 0;
            long maxLatency = 0;
            double totalCost = 0.0;
            for (AiCallMetric m : metrics) {
                if (!m.success()) {
                    failures++;
                }
                sumLatency += m.latencyMillis();
                maxLatency = Math.max(maxLatency, m.latencyMillis());
                totalCost += m.estimatedCostUsd();
            }
            double avgLatency = (double) sumLatency / total;
            return new AiCallStats(total, failures, avgLatency, maxLatency, totalCost);
        }
    }
}
