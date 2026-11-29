package com.njmarshall.aitest.shared;

import com.njmarshall.aitest.shared.llm.LlmClient;
import com.njmarshall.aitest.shared.observability.AiCallMetric;
import com.njmarshall.aitest.shared.observability.CostModel;
import com.njmarshall.aitest.shared.observability.InMemoryAiObserver;
import com.njmarshall.aitest.shared.observability.ObservedLlmClient;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests the observing decorator. It must measure every call, including failures, and it must never
 * change the result or the exception the wrapped client produced.
 */
class ObservedLlmClientTest {

    private final InMemoryAiObserver observer = new InMemoryAiObserver();
    private final CostModel costModel = new CostModel();

    @Test
    void recordsAMetricAndReturnsTheDelegateResult() {
        LlmClient delegate = (system, user) -> "hello";
        ObservedLlmClient observed = new ObservedLlmClient(delegate, observer, costModel, "test-model");

        String result = observed.complete("sys", "user");

        assertThat(result).isEqualTo("hello");

        List<AiCallMetric> metrics = observer.metrics();
        assertThat(metrics).hasSize(1);
        AiCallMetric m = metrics.get(0);
        assertThat(m.success()).isTrue();
        assertThat(m.errorType()).isNull();
        assertThat(m.model()).isEqualTo("test-model");
        assertThat(m.promptChars()).isEqualTo(7);      // "sys" + "user"
        assertThat(m.completionChars()).isEqualTo(5);   // "hello"
        assertThat(m.latencyMillis()).isGreaterThanOrEqualTo(0);
    }

    @Test
    void recordsAFailureAndRethrowsUnchanged() {
        LlmClient delegate = (system, user) -> {
            throw new IllegalStateException("boom");
        };
        ObservedLlmClient observed = new ObservedLlmClient(delegate, observer, costModel, "test-model");

        assertThatThrownBy(() -> observed.complete("sys", "user"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("boom");

        List<AiCallMetric> metrics = observer.metrics();
        assertThat(metrics).hasSize(1);
        AiCallMetric m = metrics.get(0);
        assertThat(m.success()).isFalse();
        assertThat(m.errorType()).isEqualTo("IllegalStateException");
        assertThat(m.completionChars()).isZero();
    }
}
