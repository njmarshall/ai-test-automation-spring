package com.njmarshall.aitest.shared.guardrails;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;

/**
 * Shared scanning engine used by both guards. It runs a set of detectors over the text, counts
 * matches per category, and produces the scrubbed text. The input guard uses the scrubbed text;
 * the output guard uses only the counts. Keeping the engine in one place means the two guards
 * cannot drift apart in how they detect PHI.
 */
final class PhiScanner {

    private PhiScanner() {
    }

    static ScrubResult run(String text, List<PhiDetector> detectors) {
        if (text == null || text.isEmpty()) {
            return new ScrubResult(text == null ? "" : text, List.of());
        }

        String working = text;
        List<PhiFinding> findings = new ArrayList<>();

        for (PhiDetector detector : detectors) {
            Matcher matcher = detector.pattern().matcher(working);
            int count = 0;
            while (matcher.find()) {
                count++;
            }
            if (count > 0) {
                findings.add(new PhiFinding(detector.category(), count));
                working = detector.pattern()
                        .matcher(working)
                        .replaceAll(Matcher.quoteReplacement(detector.category().token()));
            }
        }

        return new ScrubResult(working, findings);
    }
}
