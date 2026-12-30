# ai-test-automation-spring

[![CI](https://github.com/njmarshall/ai-test-automation-spring/actions/workflows/ci.yml/badge.svg)](https://github.com/njmarshall/ai-test-automation-spring/actions/workflows/ci.yml)

An AI test automation framework built on Spring Boot 3 and Java 21. It is the Spring sibling of
`ai-test-automation` (Java) and `ai-test-automation-python`, rebuilt from scratch to express the
same patterns in Spring's idioms rather than ported line for line.

## The four pillars

1. **AI test generation from OpenAPI specs** (`TestGenerator`). Loads an OpenAPI 3 document, flattens
   it to neutral operations, asks the model for a suite of test cases as strict JSON, and deserializes
   them. It depends only on the `LlmClient` facade and the `OpenApiSpecLoader` interface, so it runs
   fully offline in unit tests with a stub model.

2. **CRTP factory and validator hierarchies**. `AbstractValidator<T, SELF>` and
   `AbstractEntityFactory<T, SELF>` use the self type so that base methods return the concrete
   subclass. Chains mix base and subclass calls in any order without casts.

3. **`ApiClientFactory` with SOLID Interface Segregation**. The HTTP verbs are split across
   `SyncApiClient` (get/post/put/delete) and `AsyncApiClient` (the poll methods). One `RestApiClient`
   implements both, but callers receive the narrow view they need. The factory builds one client per
   configured server, so a single run can target several back ends at once.

4. **`AsyncApiClient` with `pollUntil`, `pollUntilTerminal`, and `pollWithBackoff`**. These model the
   real shape of healthcare prior authorization and insurance claims adjudication: submit, then poll a
   status endpoint until the resource reaches a terminal state, backing off so a slow back end is not
   overwhelmed. The loop itself lives in a standalone generic `Poller`, the analogue of the Python
   framework's shared `AsyncPoller`.

## Healthcare guardrails

Because the `TestGenerator` sends API context to an external model, nothing with protected health
information (PHI) may leave the process unscrubbed. Two guards enforce this:

- **`InputGuard`** scrubs PHI out of every prompt before it reaches the model, replacing SSNs,
  emails, phone numbers, medical record numbers, member IDs, dates, and IP addresses with redaction
  tokens. The default `PhiInputGuard` uses the full detector set, because on the outbound path over
  redaction is the safe failure.
- **`OutputGuard`** scans the model reply and fails closed if any PHI comes back. The default
  `PhiOutputGuard` uses only high precision detectors (SSN, email, medical record number), so a
  false positive never discards a valid batch of generated tests.

That precision split is deliberate: outbound favors recall, inbound favors precision. Findings carry
only per category counts, never the raw values, so they are safe to log and surface in CI. Free text
names and addresses are out of scope and need an NER model, which is stated rather than faked.

## AI observability

Every model call is measured. `ObservedLlmClient` is a decorator around the real `LlmClient`: it
times each call, approximates token counts and cost, and reports one `AiCallMetric` to an
`AiObserver`, all without the `TestGenerator` knowing it is being watched. The default
`InMemoryAiObserver` rolls those up into `AiCallStats` (call count, failure rate, average and max
latency, total estimated cost) and feeds each latency through a small `DriftDetector` that flags
when a call drifts well above or below the recent baseline.

Two honest notes. Cost is an estimate from character length until real token usage is wired from the
API response, and it is labeled as an estimate everywhere. The `DriftDetector` is unit tested on its
own; wiring its signal to real alerting is the next step, not something faked here.

## Evaluation (LLM-as-judge, before merge)

AI-generated tests are not trusted blindly. Before a batch is kept, it passes an `EvaluationGate`
that scores it three ways, deliberately split into two tiers:

- **Deterministic, no LLM.** `CoverageAnalyzer` measures how many spec operations got at least one
  test. `HallucinationDetector` flags any generated case whose method and path are not in the spec,
  that is, an invented endpoint. Both have exact, checkable answers, so using a model for them would
  be wrong.
- **LLM-as-judge.** `ClaudeTestQualityJudge` scores the one dimension that genuinely needs judgment,
  correctness and realism, and returns a 0..1 score with a rationale.

The gate applies tunable `EvaluationThresholds` (default: 80% coverage, zero hallucination, 0.70
quality) and returns a pass or fail with specific reasons, the decision a CI step or a merge gate
acts on. The cheap deterministic checks run first, and the judge, the only part that costs a call,
is skipped when there is nothing to judge.

Reaching for the LLM only where it is actually needed is the point. A known limitation is disclosed
rather than hidden: the generator and the judge may share a model family, which is a self-preference
bias, so a production setup would consider a different judge model and treat a judge model change as a
re-baselining event.

## Orchestration (the self-healing loop)

The pillars above do not sit side by side, they close into a loop. `SelfHealingOrchestrator` is the
agentic layer, the Spring counterpart of the Python framework's SelfHealingAgent. It generates a
batch of tests, scores it at the `EvaluationGate`, and if the gate rejects the batch, it feeds the
specific failure reasons back into generation and tries again, up to an attempt budget. Because
generation already runs through the PHI guards and the observing decorator, every iteration of the
loop is scrubbed and measured for free.

The loop is deliberately bounded and deterministic: it never retries forever, and it reports exactly
how many attempts it took and why it stopped. That boundedness is the difference between an agent you
can put in CI and one you cannot. The orchestrator depends on a small `TestCaseSource` seam rather
than on the generator directly, so the heal-on-feedback behavior is unit-tested end to end with no
LLM: a scripted source returns a weak batch first and a strong one once it has seen feedback.

## Layout

```
shared/
  config/      FrameworkProperties (Spring-native Singleton), bean wiring
  llm/         LlmClient facade + Anthropic RestClient implementation
  testgen/     OpenApiSpecLoader, ApiOperation, GeneratedTestCase, TestGenerator
  client/      SyncApiClient, AsyncApiClient, RestApiClient, ApiClientFactory, ApiResponse
  client/poll/ PollStrategy, FixedDelay, ExponentialBackoff, Poller, Sleeper, TerminalStateResolver
  crtp/        AbstractValidator, AbstractEntityFactory, ValidationException
  guardrails/  InputGuard, OutputGuard, PhiInputGuard, PhiOutputGuard, PhiDetectors, ScrubResult
  observability/ AiObserver, ObservedLlmClient, CostModel, DriftDetector, AiCallMetric, AiCallStats
  evaluation/  EvaluationGate, CoverageAnalyzer, HallucinationDetector, ClaudeTestQualityJudge, EvaluationThresholds
  orchestration/ SelfHealingOrchestrator, TestCaseSource, HealingResult
projects/
  healthcare/  PriorAuthorization model, factory, validator, PriorAuthApi facade
  insurance/   Claim model, factory, validator, ClaimApi facade
```

## How the patterns map into Spring

| Pattern | Java / Python version | Spring version |
| --- | --- | --- |
| Singleton | hand-rolled (double-checked locking / module global) | container-managed bean scope. `FrameworkProperties` and the collaborators are singletons the container guarantees. No static state. |
| Factory | manual client construction | `ApiClientFactory` still hand-rolled, because the servers are config rows, not compile-time beans. The container's own bean factory cannot vend one client per server for you. |
| CRTP | `Generic[T]` on Pydantic validators | unchanged. Pure Java generics with a self type. |
| Facade | `FhirClient` / `http` | `LlmClient`, `PriorAuthApi`, `ClaimApi`. |
| Strategy | `TimeoutStrategy` / `FixedRetryStrategy` / `ExponentialBackoffStrategy` | `PollStrategy` implementations. |
| Async polling | shared `AsyncPoller` | shared generic `Poller`, decoupled from HTTP so it is trivially testable. |
| Decorator | AI call wrappers | `ObservedLlmClient` wraps the real client to measure every call without the generator knowing. |

## Engineering decisions and trade-offs

Short, honest rationale for the choices a reviewer is most likely to question.

**Singleton is the container, not double-checked locking.** Infrastructure (config, the client
factory, the LLM client, the guards, the observer) is singleton-scoped by Spring, so there is no
static state and no locking code. The CRTP validators and entity factories are deliberately not
beans, because they carry per-test state. Getting those two scopes right is the actual design, not
the pattern name.

**The poller is hand-rolled, not Resilience4j or Spring Retry.** This keeps the dependency surface
small and puts the backoff algorithm on display, which is the point in a portfolio. The loop lives in
a generic `Poller` decoupled from HTTP, so it is unit-testable without a server. In production I would
weigh Resilience4j for its circuit breaking and metrics, and the `PollStrategy` seam leaves room to
swap it in.

**Integration tests use the JDK `HttpServer`, not WireMock.** An earlier WireMock attempt failed on a
Jetty version clash with Spring Boot. The JDK server needs no dependency, so that whole class of
conflict disappears, and the test still proves the poller against a real socket. Less magic, zero
classpath risk.

**The PHI guards default to on, with different precision each way.** Outbound scrubbing favors recall,
because over-redacting a prompt is harmless. Inbound scanning favors precision (SSN, email, medical
record number only), because a false positive there would wrongly discard a valid batch of generated
tests. Safe by default means a caller has to opt out, which is the right posture for healthcare.

**Observability is a Decorator, so the generator is untouched.** `ObservedLlmClient` wraps the real
client and measures every call. Turning measurement on or off is a one line change in config, and the
`TestGenerator` has no idea it is being watched.

**JUnit 5 here, TestNG in the Java repo.** Each matches its stack's convention. `@SpringBootTest` is
built around JUnit 5, so using it is the idiomatic Spring choice, while the standalone RestAssured
framework stays on TestNG.

**Evaluation is two tiers, LLM only where needed.** Coverage and hallucination are deterministic and
checkable, so they use no model. Only correctness and realism go to the LLM-as-judge. Splitting it
this way is cheaper, more reliable, and shows judgment about when a model is and is not the right
tool.

**The agent is bounded, not open-ended.** The self-healing loop retries only up to a fixed budget,
feeds the gate's exact reasons back as feedback, and reports how many attempts it took. An unbounded
repair loop is a liability in CI; a bounded one with a clear stop condition is something you can
actually ship.

**Honest scope.** Cost is an estimate from character length until real token usage is wired from the
API response, and it is labeled as an estimate everywhere. The drift detector is unit tested on its
own; feeding its signal to real alerting is the next step, not something faked here. Free text PHI
(names, addresses) needs an NER model and is out of scope by design.

## Testing

The suite is a small pyramid, and every layer runs offline in CI (GitHub Actions, green):

- **Unit tests** cover the CRTP factories and validators, the poll strategies and the generic
  `Poller`, the client factory registry, the `TestGenerator` pipeline with a stub model, the PHI
  guards, the observability layer (drift detection, cost estimation, the observing decorator), and
  the evaluation layer (coverage, hallucination, the LLM-as-judge with a stub, and the gate), and
  the self-healing loop (generate, fail the gate, heal on feedback, pass), proven with no LLM.
  `ErrorPathTest` covers the failure branches: bad input, invalid settings, and unknown states.
- **An HTTP integration test** (`PriorAuthHttpIntegrationTest`) stands up a real server with the
  JDK's own `HttpServer` and drives the prior authorization workflow over a real socket: submit,
  then poll RECEIVED, IN_REVIEW, APPROVED, asserting the client actually made three GETs. It needs no
  third party dependency, so there is no classpath risk. A second one (`MultiServerIntegrationTest`)
  drives healthcare prior auth and insurance claims against two live servers in the same run.
- **A Spring context test** (`ApplicationContextTest`) boots the real application context with
  `@SpringBootTest` and asserts the whole bean graph wires together: configuration binding, the
  client factory with both servers, the guardrails, and the generator. This is what proves Spring is
  genuinely load bearing, not decorative.

```bash
mvn test        # the full pyramid above, all offline
mvn verify      # the tests plus the 75% line coverage check, as CI runs it
mvn package     # builds the jar
```

No test touches the network. The Anthropic-backed `AnthropicLlmClient` is the only live integration
surface and is exercised separately against the real API.

### Coverage

JaCoCo measures coverage on every CI run, and the build fails if line coverage drops below 75%.

| Metric | Covered (Dec 2026) |
| --- | --- |
| Lines | 81.1% (652 of 804) |
| Instructions | 80.2% |
| Branches | 66.7% |

Each run prints this table in its GitHub Actions summary and uploads the full HTML report as the
`jacoco-report` artifact. Branch coverage is still the lowest metric. A focused batch of error-path
tests (`ErrorPathTest`) raised it from 57.1% to 66.7% and caught a real bug on the way: a null state
crashed `isTerminalState` instead of returning false. Code that needs a live service, such as
`AnthropicLlmClient`, is left to integration testing rather than mocked for the sake of the number.

## Configuration

`src/main/resources/application.yml` binds under the `aitest` prefix: the LLM settings, the list of
target servers (each with a name and base URL), and the default poll schedule. Secrets come from the
environment, never from the file:

```
AITEST_LLM_API_KEY   the model API key
HEALTHCARE_BASE_URL  base URL for the healthcare server (default http://localhost:8081)
INSURANCE_BASE_URL   base URL for the insurance server (default http://localhost:8082)
```

## Using it in a test

```java
// AI-generate cases from a spec
List<GeneratedTestCase> cases = testGenerator.generateFromSpec("classpath:openapi/prior-auth.yaml");

// Build a valid fixture, submit, and wait for the decision
PriorAuthApi pa = new PriorAuthApi(factory.sync("healthcare"), factory.async("healthcare"));
ApiResponse submit = pa.submit(new PriorAuthFactory().withProcedureCode("27447").build());
ApiResponse decision = pa.awaitDecision(submit.field("id"));

// Validate with a fluent CRTP chain
new PriorAuthValidator(/* parsed decision */)
    .hasId()
    .isTerminal()
    .verify();
```
