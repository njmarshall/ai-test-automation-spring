package com.njmarshall.aitest.shared.observability;

import java.util.Map;

/**
 * Estimates the cost of a call. Real token usage comes from the API response; until that is wired,
 * tokens are approximated from character length at roughly four characters per token, which is the
 * common rule of thumb. Rates are per one million tokens and are illustrative, easy to replace with
 * current pricing.
 *
 * <p>This is an estimate for observability and budgeting, never a billed figure, and it is labeled
 * as such everywhere it surfaces.
 */
public class CostModel {

    private static final double CHARS_PER_TOKEN = 4.0;

    /** Per million token rates: input and output. */
    public record Rate(double inputPerMillion, double outputPerMillion) {
    }

    private static final Rate DEFAULT_RATE = new Rate(3.0, 15.0);

    private final Map<String, Rate> ratesByModel;

    public CostModel() {
        this(Map.of(
                "claude-sonnet-4-6", new Rate(3.0, 15.0),
                "claude-haiku-4-6", new Rate(0.80, 4.0)));
    }

    public CostModel(Map<String, Rate> ratesByModel) {
        this.ratesByModel = Map.copyOf(ratesByModel);
    }

    /** Approximate USD cost for a call of the given character sizes. */
    public double estimateUsd(String model, int promptChars, int completionChars) {
        Rate rate = ratesByModel.getOrDefault(model, DEFAULT_RATE);
        double inputTokens = promptChars / CHARS_PER_TOKEN;
        double outputTokens = completionChars / CHARS_PER_TOKEN;
        return inputTokens / 1_000_000.0 * rate.inputPerMillion()
                + outputTokens / 1_000_000.0 * rate.outputPerMillion();
    }
}
