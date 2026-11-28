package com.njmarshall.aitest.shared;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.njmarshall.aitest.shared.config.FrameworkProperties;
import com.njmarshall.aitest.shared.guardrails.GuardrailException;
import com.njmarshall.aitest.shared.llm.LlmClient;
import com.njmarshall.aitest.shared.testgen.ApiOperation;
import com.njmarshall.aitest.shared.testgen.OpenApiSpecLoader;
import com.njmarshall.aitest.shared.testgen.TestGenerator;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Proves the guardrails are actually wired into the generation pipeline, not just available as
 * classes. One test checks the prompt is scrubbed before it reaches the model; the other checks a
 * model reply carrying PHI is rejected fail closed.
 */
class TestGeneratorGuardrailTest {

    private static final FrameworkProperties.Llm LLM_CONFIG = new FrameworkProperties.Llm();

    private OpenApiSpecLoader loaderWith(ApiOperation op) {
        return location -> List.of(op);
    }

    @Test
    void promptIsScrubbedBeforeReachingTheModel() {
        // An operation whose summary accidentally carries an SSN.
        ApiOperation op = new ApiOperation(
                "POST", "/claims", "submitClaim",
                "Submit a claim for patient SSN 123-45-6789", List.of(), true);

        // Capture whatever prompt the model actually receives.
        String[] receivedPrompt = new String[1];
        LlmClient capturing = (system, user) -> {
            receivedPrompt[0] = user;
            return "[]";
        };

        TestGenerator generator = new TestGenerator(
                capturing, loaderWith(op), new ObjectMapper(), LLM_CONFIG);

        generator.generateFromSpec("ignored-by-stub-loader");

        assertThat(receivedPrompt[0])
                .contains("[REDACTED-SSN]")
                .doesNotContain("123-45-6789");
    }

    @Test
    void modelReplyContainingPhiIsRejected() {
        ApiOperation op = new ApiOperation(
                "GET", "/claims/{id}", "getClaim", "Fetch a claim", List.of("id"), false);

        // A misbehaving model that echoes an SSN inside a generated description.
        LlmClient leakyModel = (system, user) -> """
                [
                  {"name":"leaks","method":"GET","path":"/claims/{id}","category":"happy-path",
                   "description":"returns patient 123-45-6789","expectedStatus":200}
                ]
                """;

        TestGenerator generator = new TestGenerator(
                leakyModel, loaderWith(op), new ObjectMapper(), LLM_CONFIG);

        assertThatThrownBy(() -> generator.generateFromSpec("ignored"))
                .isInstanceOf(GuardrailException.class)
                .hasMessageContaining("SSN");
    }

    @Test
    void cleanReplyPassesThroughNormally() {
        ApiOperation op = new ApiOperation(
                "GET", "/claims/{id}", "getClaim", "Fetch a claim", List.of("id"), false);

        LlmClient cleanModel = (system, user) -> """
                [
                  {"name":"ok","method":"GET","path":"/claims/{id}","category":"happy-path",
                   "description":"returns the claim","expectedStatus":200}
                ]
                """;

        TestGenerator generator = new TestGenerator(
                cleanModel, loaderWith(op), new ObjectMapper(), LLM_CONFIG);

        assertThat(generator.generateFromSpec("ignored")).hasSize(1);
    }
}
