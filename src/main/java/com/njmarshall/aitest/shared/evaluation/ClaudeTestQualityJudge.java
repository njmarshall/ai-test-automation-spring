package com.njmarshall.aitest.shared.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.njmarshall.aitest.shared.llm.LlmClient;
import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.GeneratedTestCase;

import java.util.List;

/**
 * LLM-as-judge implementation. Asks the model to score the generated tests for correctness and
 * realism against the operations, and return a strict JSON verdict. Depends only on the
 * {@link LlmClient} facade, so it is unit-testable with a stub that returns a canned score.
 *
 * <p>Note on self-preference bias: the generator and this judge may both be backed by the same model
 * family. That is a real limitation to disclose, not hide; in a production setup you would consider a
 * different judge model and track a judge model change as a re-baselining event.
 */
public class ClaudeTestQualityJudge implements TestQualityJudge {

    private static final String SYSTEM_PROMPT = """
            You are a senior SDET judging AI-generated API test cases for correctness and realism.
            Consider whether expected status codes are plausible for each operation, whether the
            category fits the described assertion, and whether descriptions are realistic. Judge
            quality only; coverage and invented endpoints are checked separately.
            Return ONLY a JSON object, no prose and no markdown fences:
            { "score": number between 0 and 1, "rationale": string }
            """;

    private final LlmClient llmClient;
    private final ObjectMapper objectMapper;

    public ClaudeTestQualityJudge(LlmClient llmClient, ObjectMapper objectMapper) {
        this.llmClient = llmClient;
        this.objectMapper = objectMapper;
    }

    @Override
    public QualityScore judge(List<ApiOperation> operations, List<GeneratedTestCase> cases) {
        String userPrompt = buildUserPrompt(operations, cases);
        String reply = llmClient.complete(SYSTEM_PROMPT, userPrompt);
        return parse(reply);
    }

    private String buildUserPrompt(List<ApiOperation> operations, List<GeneratedTestCase> cases) {
        try {
            String ops = objectMapper.writeValueAsString(operations);
            String generated = objectMapper.writeValueAsString(cases);
            return "Operations:\n" + ops + "\n\nGenerated test cases:\n" + generated;
        } catch (Exception e) {
            throw new EvaluationException("Failed to serialize input for the judge", e);
        }
    }

    private QualityScore parse(String reply) {
        String json = stripFences(reply);
        try {
            JsonNode node = objectMapper.readTree(json);
            if (!node.has("score")) {
                throw new IllegalArgumentException("missing 'score' field");
            }
            double clamped = Math.max(0.0, Math.min(1.0, node.path("score").asDouble(0.0)));
            String rationale = node.path("rationale").asText("");
            return new QualityScore(clamped, rationale);
        } catch (Exception e) {
            throw new EvaluationException("Judge did not return a valid JSON verdict:\n" + reply, e);
        }
    }

    private String stripFences(String text) {
        String t = text.strip();
        if (t.startsWith("```")) {
            int firstNewline = t.indexOf('\n');
            if (firstNewline >= 0) {
                t = t.substring(firstNewline + 1);
            }
            if (t.endsWith("```")) {
                t = t.substring(0, t.length() - 3);
            }
        }
        return t.strip();
    }
}
