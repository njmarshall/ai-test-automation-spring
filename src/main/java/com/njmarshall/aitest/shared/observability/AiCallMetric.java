package com.njmarshall.aitest.shared.observability;

/**
 * One recorded LLM call. This is the raw datum the observability layer collects, one per call to
 * the model, so cost, speed, and failure rate can be rolled up and watched for drift.
 *
 * <p>Token counts are approximated from character length until a real usage field is wired from the
 * API response. That approximation is stated, not hidden, so no one mistakes the cost for a billed
 * figure.
 *
 * @param model              the model id used for the call
 * @param promptChars        characters sent (system + user)
 * @param completionChars    characters returned
 * @param latencyMillis      wall clock duration of the call
 * @param success            whether the call returned normally
 * @param errorType          simple class name of the failure, or null on success
 * @param timestampEpochMs   when the call completed
 * @param estimatedCostUsd   approximate cost from the {@link CostModel}
 */
public record AiCallMetric(
        String model,
        int promptChars,
        int completionChars,
        long latencyMillis,
        boolean success,
        String errorType,
        long timestampEpochMs,
        double estimatedCostUsd) {
}
