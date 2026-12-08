package com.njmarshall.aitest.shared.evaluation;

import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.List;

/**
 * The LLM-as-judge seam. Scores the subjective quality of a batch of generated tests against the
 * operations they came from. Kept as an interface so the real Claude-backed judge can be swapped for
 * a stub in tests, and so a different judge model could be dropped in later (which, for a judge, is a
 * re-baselining event worth tracking).
 */
public interface TestQualityJudge {

    QualityScore judge(List<ApiOperation> operations, List<GeneratedTestCase> cases);
}
