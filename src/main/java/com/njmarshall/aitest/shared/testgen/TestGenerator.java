package com.njmarshall.aitest.shared.testgen;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.njmarshall.aitest.shared.config.FrameworkProperties;
import com.njmarshall.aitest.shared.guardrails.GuardrailException;
import com.njmarshall.aitest.shared.guardrails.InputGuard;
import com.njmarshall.aitest.shared.guardrails.OutputGuard;
import com.njmarshall.aitest.shared.guardrails.PhiInputGuard;
import com.njmarshall.aitest.shared.guardrails.PhiOutputGuard;
import com.njmarshall.aitest.shared.guardrails.ScrubResult;
import com.njmarshall.aitest.shared.llm.LlmClient;
import com.njmarshall.aitest.shared.orchestration.TestCaseSource;

import java.util.List;

/**
 * AI-POWERED TEST GENERATION.
 *
 * <p>Pipeline: load an OpenAPI spec, flatten it to operations, ask the model for a suite of test
 * cases as strict JSON, then deserialize. The generator depends only on the {@link LlmClient}
 * facade and the {@link OpenApiSpecLoader} interface, so it is fully unit-testable with a stub
 * model and no spec file.
 *
 * <p>This is a plain collaborator, not a Spring @Component, but it is declared as a singleton bean
 * in FrameworkConfig because it holds no per-call state. The freshness/quality gate (the DeepEval
 * LLM-as-judge layer from the Python version) belongs downstream of this class: generate here,
 * score before merge there.
 */
public class TestGenerator implements TestCaseSource {

    private static final String SYSTEM_PROMPT = """
            You are a senior SDET generating API test cases from an OpenAPI specification.
            Return ONLY a JSON array. No prose, no markdown fences. Each element must be an object:
            {
              "name": string,
              "method": string,
              "path": string,
              "category": one of "happy-path" | "validation" | "authz" | "boundary" | "negative",
              "description": string,
              "expectedStatus": integer
            }
            Cover happy paths and at least one validation, authz, and boundary case per operation
            where the spec makes them meaningful. Do not invent paths that are not in the input.
            """;

    private final LlmClient llmClient;
    private final OpenApiSpecLoader specLoader;
    private final ObjectMapper objectMapper;
    private final FrameworkProperties.Llm llmConfig;
    private final InputGuard inputGuard;
    private final OutputGuard outputGuard;

    /**
     * Convenience constructor. Defaults to the PHI guards, so the safe behavior is the default and
     * a caller has to opt out, not opt in. This is the right posture for a healthcare framework.
     */
    public TestGenerator(LlmClient llmClient,
                         OpenApiSpecLoader specLoader,
                         ObjectMapper objectMapper,
                         FrameworkProperties.Llm llmConfig) {
        this(llmClient, specLoader, objectMapper, llmConfig, new PhiInputGuard(), new PhiOutputGuard());
    }

    /** Full constructor for injecting specific guard policies. */
    public TestGenerator(LlmClient llmClient,
                         OpenApiSpecLoader specLoader,
                         ObjectMapper objectMapper,
                         FrameworkProperties.Llm llmConfig,
                         InputGuard inputGuard,
                         OutputGuard outputGuard) {
        this.llmClient = llmClient;
        this.specLoader = specLoader;
        this.objectMapper = objectMapper;
        this.llmConfig = llmConfig;
        this.inputGuard = inputGuard;
        this.outputGuard = outputGuard;
    }

    /** Load a spec and generate cases for every operation in it. */
    public List<GeneratedTestCase> generateFromSpec(String specLocation) {
        List<ApiOperation> operations = specLoader.load(specLocation);
        return generateFromOperations(operations);
    }

    /** Generate cases for an explicit set of operations. Handy for targeted regeneration. */
    public List<GeneratedTestCase> generateFromOperations(List<ApiOperation> operations) {
        return generateFromOperations(operations, List.of());
    }

    /**
     * Generate cases, optionally guided by feedback from a prior rejected attempt. This is the
     * entry point the self-healing loop uses: on a retry it passes the failures so the model can
     * address them.
     */
    public List<GeneratedTestCase> generateFromOperations(List<ApiOperation> operations,
                                                          List<String> feedback) {
        if (operations.isEmpty()) {
            return List.of();
        }
        String userPrompt = buildUserPrompt(operations, feedback);

        // GUARDRAIL (inbound): scrub PHI before the prompt leaves the process for the model.
        ScrubResult scrubbed = inputGuard.scrub(userPrompt);
        String reply = llmClient.complete(SYSTEM_PROMPT, scrubbed.scrubbedText());

        // GUARDRAIL (outbound): fail closed if the model echoed any PHI back.
        ScrubResult outboundScan = outputGuard.scan(reply);
        if (outboundScan.hadPhi()) {
            throw new GuardrailException(
                    "Model response contained PHI-like identifiers and was rejected: "
                            + outboundScan.summary());
        }

        return parse(reply);
    }

    /** {@link TestCaseSource} seam, so the self-healing orchestrator can drive generation. */
    @Override
    public List<GeneratedTestCase> generate(List<ApiOperation> operations, List<String> feedback) {
        return generateFromOperations(operations, feedback);
    }

    private String buildUserPrompt(List<ApiOperation> operations, List<String> feedback) {
        try {
            String operationsJson = objectMapper
                    .writerWithDefaultPrettyPrinter()
                    .writeValueAsString(operations);
            String prompt = "Model in use: " + llmConfig.getModel() + "\n\n"
                    + "Generate test cases for these operations:\n" + operationsJson;
            if (feedback != null && !feedback.isEmpty()) {
                prompt += "\n\nThe previous attempt was rejected for these reasons. "
                        + "Fix them in this attempt:\n- " + String.join("\n- ", feedback);
            }
            return prompt;
        } catch (Exception e) {
            throw new TestGenerationException("Failed to serialize operations for the prompt", e);
        }
    }

    private List<GeneratedTestCase> parse(String reply) {
        String json = stripFences(reply).trim();
        try {
            GeneratedTestCase[] cases = objectMapper.readValue(json, GeneratedTestCase[].class);
            return List.of(cases);
        } catch (Exception e) {
            throw new TestGenerationException("Model did not return a valid JSON array:\n" + reply, e);
        }
    }

    /** Defensive: if the model wrapped the array in a ```json fence despite instructions, remove it. */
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
        return t;
    }
}
