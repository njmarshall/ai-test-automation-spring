package com.njmarshall.aitest.shared.observability;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * A small rolling baseline drift detector. It keeps the last N observations, and when a new value
 * deviates from their mean by more than a threshold fraction, it reports HIGH or LOW. This is the
 * speed and quality drift idea from the Python framework, kept deliberately simple and deterministic
 * so it is easy to test and reason about.
 *
 * <p>The new value is judged against the baseline of prior values, then added to the window. Until
 * at least {@code minSamples} have been seen, the verdict is always NONE, because a baseline of one
 * or two points is not worth trusting.
 */
public class DriftDetector {

    private final int windowSize;
    private final double thresholdFraction;
    private final int minSamples;
    private final Deque<Double> window = new ArrayDeque<>();

    /**
     * @param windowSize        how many recent values form the baseline
     * @param thresholdFraction relative deviation that counts as drift, e.g. 0.5 for 50 percent
     * @param minSamples        baseline size required before any verdict other than NONE
     */
    public DriftDetector(int windowSize, double thresholdFraction, int minSamples) {
        if (windowSize < 1 || minSamples < 1 || minSamples > windowSize) {
            throw new IllegalArgumentException("require 1 <= minSamples <= windowSize");
        }
        if (thresholdFraction <= 0) {
            throw new IllegalArgumentException("thresholdFraction must be > 0");
        }
        this.windowSize = windowSize;
        this.thresholdFraction = thresholdFraction;
        this.minSamples = minSamples;
    }

    /** Judge {@code value} against the current baseline, then fold it into the window. */
    public DriftSignal observe(double value) {
        DriftSignal signal = DriftSignal.NONE;

        if (window.size() >= minSamples) {
            double mean = window.stream().mapToDouble(Double::doubleValue).average().orElse(0.0);
            if (mean > 0.0) {
                double deviation = (value - mean) / mean;
                if (deviation >= thresholdFraction) {
                    signal = DriftSignal.HIGH;
                } else if (deviation <= -thresholdFraction) {
                    signal = DriftSignal.LOW;
                }
            }
        }

        window.addLast(value);
        if (window.size() > windowSize) {
            window.removeFirst();
        }
        return signal;
    }
}
