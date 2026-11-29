package com.njmarshall.aitest.shared.observability;

/**
 * Sink for AI call metrics. The {@link ObservedLlmClient} reports one metric per call here. Kept as
 * an interface so metrics could be pushed to a log, a time series store, or a test assertion without
 * changing the call path.
 */
public interface AiObserver {

    /** Record one completed call. Implementations must not throw; observability never breaks a run. */
    void record(AiCallMetric metric);
}
