package com.njmarshall.aitest.shared.observability;

/**
 * The verdict from the {@link DriftDetector} for a single observation: is this value in line with
 * the recent baseline, or has it drifted meaningfully high or low.
 */
public enum DriftSignal {
    NONE,
    HIGH,
    LOW
}
