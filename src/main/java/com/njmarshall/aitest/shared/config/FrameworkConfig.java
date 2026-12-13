package com.njmarshall.aitest.shared.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.njmarshall.aitest.shared.client.ApiClientFactory;
import com.njmarshall.aitest.shared.evaluation.ClaudeTestQualityJudge;
import com.njmarshall.aitest.shared.evaluation.CoverageAnalyzer;
import com.njmarshall.aitest.shared.evaluation.EvaluationGate;
import com.njmarshall.aitest.shared.evaluation.EvaluationThresholds;
import com.njmarshall.aitest.shared.evaluation.HallucinationDetector;
import com.njmarshall.aitest.shared.evaluation.TestQualityJudge;
import com.njmarshall.aitest.shared.guardrails.InputGuard;
import com.njmarshall.aitest.shared.guardrails.OutputGuard;
import com.njmarshall.aitest.shared.guardrails.PhiInputGuard;
import com.njmarshall.aitest.shared.guardrails.PhiOutputGuard;
import com.njmarshall.aitest.shared.llm.AnthropicLlmClient;
import com.njmarshall.aitest.shared.llm.LlmClient;
import com.njmarshall.aitest.shared.orchestration.SelfHealingOrchestrator;
import com.njmarshall.aitest.shared.observability.AiObserver;
import com.njmarshall.aitest.shared.observability.CostModel;
import com.njmarshall.aitest.shared.observability.InMemoryAiObserver;
import com.njmarshall.aitest.shared.observability.ObservedLlmClient;
import com.njmarshall.aitest.shared.testgen.OpenApiSpecLoader;
import com.njmarshall.aitest.shared.testgen.SwaggerOpenApiSpecLoader;
import com.njmarshall.aitest.shared.testgen.TestGenerator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;

/**
 * Wiring. Every bean declared here is singleton-scoped by default, so these are the shared,
 * stateless collaborators the whole suite reuses. Contrast with the per-test data objects
 * (validators, entity factories) which are NOT beans, because they carry request-scoped state.
 * Keeping that line clear is the senior nuance: infrastructure is singleton, test data is not.
 */
@Configuration
public class FrameworkConfig {

    /**
     * ApiClientFactory is the runtime FACTORY that vends an API client per named server. The
     * container cannot do this for us, because the set of servers is data from application.yml,
     * not a compile-time set of beans. That is exactly why a hand-rolled factory still earns its
     * place on top of Spring's own bean factory.
     */
    @Bean
    public ApiClientFactory apiClientFactory(FrameworkProperties properties,
                                             RestClient.Builder restClientBuilder) {
        return new ApiClientFactory(properties.getServers(), properties.getPoll(), restClientBuilder);
    }

    /** Shared metrics sink for every model call. Singleton so stats accumulate across the run. */
    @Bean
    public AiObserver aiObserver() {
        return new InMemoryAiObserver();
    }

    /** Approximate cost estimator for observability and budgeting. */
    @Bean
    public CostModel costModel() {
        return new CostModel();
    }

    /**
     * The LLM client the rest of the framework uses. The real Anthropic client is wrapped in the
     * observing DECORATOR, so every call is measured without the TestGenerator knowing. Swapping the
     * wrapping off is a one line change here, which is the value of the pattern.
     */
    @Bean
    public LlmClient llmClient(FrameworkProperties properties,
                               RestClient.Builder restClientBuilder,
                               AiObserver aiObserver,
                               CostModel costModel) {
        LlmClient real = new AnthropicLlmClient(properties.getLlm(), restClientBuilder, new ObjectMapper());
        return new ObservedLlmClient(real, aiObserver, costModel, properties.getLlm().getModel());
    }

    @Bean
    public OpenApiSpecLoader openApiSpecLoader() {
        return new SwaggerOpenApiSpecLoader();
    }

    /** PHI scrubber for the outbound path. Singleton: patterns compile once and are reused. */
    @Bean
    public InputGuard inputGuard() {
        return new PhiInputGuard();
    }

    /** PHI scanner for the inbound path (model replies). Fail closed on a hit. */
    @Bean
    public OutputGuard outputGuard() {
        return new PhiOutputGuard();
    }

    @Bean
    public TestGenerator testGenerator(LlmClient llmClient,
                                       OpenApiSpecLoader specLoader,
                                       FrameworkProperties properties,
                                       InputGuard inputGuard,
                                       OutputGuard outputGuard) {
        return new TestGenerator(
                llmClient, specLoader, new ObjectMapper(), properties.getLlm(), inputGuard, outputGuard);
    }

    // ---- Evaluation pillar -------------------------------------------------

    /** Deterministic coverage check. No LLM, so it is a plain stateless singleton. */
    @Bean
    public CoverageAnalyzer coverageAnalyzer() {
        return new CoverageAnalyzer();
    }

    /** Deterministic hallucination check. No LLM. */
    @Bean
    public HallucinationDetector hallucinationDetector() {
        return new HallucinationDetector();
    }

    /** LLM-as-judge for the subjective quality dimension. */
    @Bean
    public TestQualityJudge testQualityJudge(LlmClient llmClient) {
        return new ClaudeTestQualityJudge(llmClient, new ObjectMapper());
    }

    /** The before-merge gate that combines all three checks against the default thresholds. */
    @Bean
    public EvaluationGate evaluationGate(CoverageAnalyzer coverageAnalyzer,
                                         HallucinationDetector hallucinationDetector,
                                         TestQualityJudge testQualityJudge) {
        return new EvaluationGate(
                coverageAnalyzer, hallucinationDetector, testQualityJudge, EvaluationThresholds.defaults());
    }

    // ---- Orchestration (self-healing loop) ---------------------------------

    /**
     * The agentic loop that ties the pillars together: generate, score at the gate, and on failure
     * feed the reasons back and retry, up to the attempt budget. TestGenerator is injected as the
     * generation seam because it implements TestCaseSource.
     */
    @Bean
    public SelfHealingOrchestrator selfHealingOrchestrator(TestGenerator testGenerator,
                                                           EvaluationGate evaluationGate) {
        return new SelfHealingOrchestrator(testGenerator, evaluationGate, 3);
    }
}
