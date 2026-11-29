package com.njmarshall.aitest.shared.observability;

import com.njmarshall.aitest.shared.llm.LlmClient;

/**
 * DECORATOR.
 *
 * <p>Wraps a real {@link LlmClient} and records one {@link AiCallMetric} per call: latency, size,
 * estimated cost, and whether it succeeded. The wrapped client does the work; this class only
 * observes. Because it implements the same interface, the rest of the framework (the TestGenerator)
 * neither knows nor cares that calls are being measured, which is the whole point of the pattern.
 *
 * <p>Observation never changes behavior: on a failure the metric is still recorded and then the
 * original exception is rethrown unchanged.
 */
public class ObservedLlmClient implements LlmClient {

    private final LlmClient delegate;
    private final AiObserver observer;
    private final CostModel costModel;
    private final String model;

    public ObservedLlmClient(LlmClient delegate, AiObserver observer, CostModel costModel, String model) {
        this.delegate = delegate;
        this.observer = observer;
        this.costModel = costModel;
        this.model = model;
    }

    @Override
    public String complete(String systemPrompt, String userPrompt) {
        long startNanos = System.nanoTime();
        boolean success = false;
        String errorType = null;
        String result = null;
        try {
            result = delegate.complete(systemPrompt, userPrompt);
            success = true;
            return result;
        } catch (RuntimeException e) {
            errorType = e.getClass().getSimpleName();
            throw e;
        } finally {
            long latencyMillis = (System.nanoTime() - startNanos) / 1_000_000;
            int promptChars = safeLength(systemPrompt) + safeLength(userPrompt);
            int completionChars = safeLength(result);
            double cost = costModel.estimateUsd(model, promptChars, completionChars);
            observer.record(new AiCallMetric(
                    model, promptChars, completionChars, latencyMillis,
                    success, errorType, System.currentTimeMillis(), cost));
        }
    }

    private static int safeLength(String s) {
        return s == null ? 0 : s.length();
    }
}
