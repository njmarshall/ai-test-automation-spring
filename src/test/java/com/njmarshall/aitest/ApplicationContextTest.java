package com.njmarshall.aitest;

import com.njmarshall.aitest.shared.client.ApiClientFactory;
import com.njmarshall.aitest.shared.config.FrameworkProperties;
import com.njmarshall.aitest.shared.guardrails.InputGuard;
import com.njmarshall.aitest.shared.guardrails.OutputGuard;
import com.njmarshall.aitest.shared.evaluation.EvaluationGate;
import com.njmarshall.aitest.shared.llm.LlmClient;
import com.njmarshall.aitest.shared.observability.AiObserver;
import com.njmarshall.aitest.shared.observability.CostModel;
import com.njmarshall.aitest.shared.orchestration.SelfHealingOrchestrator;
import com.njmarshall.aitest.shared.testgen.OpenApiSpecLoader;
import com.njmarshall.aitest.shared.testgen.TestGenerator;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring context smoke test. Unlike the other tests, which are plain JUnit that would pass even
 * with Spring removed, this one actually boots the real application context and proves the whole
 * bean graph wires together: configuration binding, the client factory, the guardrails, and the
 * generator. If any {@code @Bean} method or constructor injection were wrong, this test would fail
 * to start, which is exactly the regression a Spring app wants guarded.
 *
 * <p>A dummy LLM key is supplied as a property so the {@code AnthropicLlmClient} bean can construct.
 * Building its RestClient makes no network call, so nothing leaves the process; the real bean is
 * exercised, not a mock.
 */
@SpringBootTest(properties = "aitest.llm.api-key=test-key-not-used-no-network-call")
class ApplicationContextTest {

    @Autowired
    private FrameworkProperties properties;

    @Autowired
    private ApiClientFactory apiClientFactory;

    @Autowired
    private TestGenerator testGenerator;

    @Autowired
    private LlmClient llmClient;

    @Autowired
    private InputGuard inputGuard;

    @Autowired
    private OutputGuard outputGuard;

    @Autowired
    private OpenApiSpecLoader openApiSpecLoader;

    @Autowired
    private AiObserver aiObserver;

    @Autowired
    private CostModel costModel;

    @Autowired
    private EvaluationGate evaluationGate;

    @Autowired
    private SelfHealingOrchestrator selfHealingOrchestrator;

    @Test
    void contextLoadsAndCoreBeansAreWired() {
        assertThat(properties).isNotNull();
        assertThat(apiClientFactory).isNotNull();
        assertThat(testGenerator).isNotNull();
        assertThat(llmClient).isNotNull();
        assertThat(inputGuard).isNotNull();
        assertThat(outputGuard).isNotNull();
        assertThat(openApiSpecLoader).isNotNull();
        assertThat(aiObserver).isNotNull();
        assertThat(costModel).isNotNull();
        assertThat(evaluationGate).isNotNull();
        assertThat(selfHealingOrchestrator).isNotNull();
    }

    @Test
    void configurationBindsBothServersFromYaml() {
        // The servers list in application.yml drives the factory. Both should be present and
        // reachable by the logical names the tests and facades use.
        assertThat(properties.getServers()).hasSize(2);
        assertThat(apiClientFactory.serverNames()).containsExactlyInAnyOrder("healthcare", "insurance");
    }

    @Test
    void pollDefaultsBindFromYaml() {
        FrameworkProperties.Poll poll = properties.getPoll();
        assertThat(poll.getMaxAttempts()).isEqualTo(20);
        assertThat(poll.getInitialDelayMillis()).isEqualTo(500);
        assertThat(poll.getMultiplier()).isEqualTo(2.0);
    }
}
