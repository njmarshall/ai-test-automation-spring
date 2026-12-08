package com.njmarshall.aitest.shared.evaluation;

import java.util.Locale;

/**
 * Builds the canonical "METHOD path" key used to match a generated test case to a spec operation.
 * Normalizing in one place keeps the coverage analyzer and the hallucination detector in agreement
 * about what "the same operation" means.
 */
final class OperationKey {

    private OperationKey() {
    }

    static String of(String method, String path) {
        String m = method == null ? "" : method.trim().toUpperCase(Locale.ROOT);
        String p = path == null ? "" : path.trim();
        return m + " " + p;
    }
}
