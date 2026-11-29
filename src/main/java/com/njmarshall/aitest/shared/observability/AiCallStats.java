package com.njmarshall.aitest.shared.observability;

/**
 * A rolled up view of every call recorded so far. Cheap to compute and safe to log or print at the
 * end of a run.
 *
 * @param totalCalls             number of calls recorded
 * @param failures               how many did not return normally
 * @param avgLatencyMillis       mean wall clock latency
 * @param maxLatencyMillis       slowest single call
 * @param totalEstimatedCostUsd  summed approximate cost
 */
public record AiCallStats(
        int totalCalls,
        int failures,
        double avgLatencyMillis,
        long maxLatencyMillis,
        double totalEstimatedCostUsd) {

    /** Fraction of calls that succeeded, 1.0 when there are no calls yet. */
    public double successRate() {
        if (totalCalls == 0) {
            return 1.0;
        }
        return (double) (totalCalls - failures) / totalCalls;
    }
}
