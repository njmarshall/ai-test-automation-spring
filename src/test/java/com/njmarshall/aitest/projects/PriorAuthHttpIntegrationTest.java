package com.njmarshall.aitest.projects;

import com.njmarshall.aitest.projects.healthcare.client.PriorAuthApi;
import com.njmarshall.aitest.projects.healthcare.factory.PriorAuthFactory;
import com.njmarshall.aitest.shared.client.ApiClientFactory;
import com.njmarshall.aitest.shared.client.ApiResponse;
import com.njmarshall.aitest.shared.client.poll.FixedDelayStrategy;
import com.njmarshall.aitest.shared.client.poll.PollException;
import com.njmarshall.aitest.shared.config.FrameworkProperties;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The keystone integration test: it drives the async polling against a REAL HTTP server over a
 * real socket, not an in memory fake. The server is the JDK's own {@link HttpServer}, so this test
 * needs no third party dependency and cannot suffer a classpath clash with Spring Boot.
 *
 * <p>The workflow under test mirrors real prior authorization: submit, then poll a status endpoint
 * while the payer moves the request RECEIVED, then IN_REVIEW, then APPROVED. This is where Spring's
 * RestClient and {@code pollUntilTerminal} are genuinely exercised end to end.
 */
class PriorAuthHttpIntegrationTest {

    private static final String COLLECTION = "/prior-authorizations";
    private static final String STATUS_PATH = COLLECTION + "/pa-1";

    private HttpServer server;

    @AfterEach
    void stopServer() {
        if (server != null) {
            server.stop(0);
            server = null;
        }
    }

    /** Start a local server on an ephemeral port with the given handler, and return its base URL. */
    private String startServer(HttpHandler handler) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(COLLECTION, handler);
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    /** Build a PriorAuthApi whose client points at the running local server. */
    private PriorAuthApi apiFor(String baseUrl) {
        FrameworkProperties.Server cfg = new FrameworkProperties.Server();
        cfg.setName("healthcare");
        cfg.setBaseUrl(baseUrl);

        ApiClientFactory factory = new ApiClientFactory(
                List.of(cfg),
                new FrameworkProperties.Poll(),
                RestClient.builder());

        return new PriorAuthApi(factory.sync("healthcare"), factory.async("healthcare"));
    }

    private static void send(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }

    /** Drain and discard the request body so the exchange closes cleanly. */
    private static void drain(HttpExchange exchange) throws IOException {
        exchange.getRequestBody().readAllBytes();
    }

    @Test
    void submitThenPollReachesApprovedOverRealHttp() throws IOException {
        // The status endpoint advances one step per GET: RECEIVED, IN_REVIEW, then APPROVED.
        AtomicInteger statusCalls = new AtomicInteger(0);

        String baseUrl = startServer(exchange -> {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            drain(exchange);

            if ("POST".equals(method) && COLLECTION.equals(path)) {
                send(exchange, 201, "{\"id\":\"pa-1\"}");
            } else if ("GET".equals(method) && STATUS_PATH.equals(path)) {
                int n = statusCalls.incrementAndGet();
                String status = switch (n) {
                    case 1 -> "RECEIVED";
                    case 2 -> "IN_REVIEW";
                    default -> "APPROVED";
                };
                send(exchange, 200, "{\"status\":\"" + status + "\"}");
            } else {
                send(exchange, 404, "{\"error\":\"not found\"}");
            }
        });

        PriorAuthApi api = apiFor(baseUrl);

        ApiResponse submit = api.submit(new PriorAuthFactory().build());
        assertThat(submit.statusCode()).isEqualTo(201);
        assertThat(submit.field("id")).isEqualTo("pa-1");

        // Zero delay keeps the test instant; up to 5 attempts is ample for three states.
        ApiResponse decision = api.awaitDecision(submit.field("id"), new FixedDelayStrategy(0, 5));

        assertThat(decision.field("status")).isEqualTo("APPROVED");
        // The client really made three GETs over the wire: RECEIVED, IN_REVIEW, APPROVED.
        assertThat(statusCalls.get()).isEqualTo(3);
    }

    @Test
    void pollFailsWhenDecisionNeverSettles() throws IOException {
        AtomicInteger statusCalls = new AtomicInteger(0);

        String baseUrl = startServer(exchange -> {
            drain(exchange);
            if ("GET".equals(exchange.getRequestMethod())
                    && STATUS_PATH.equals(exchange.getRequestURI().getPath())) {
                statusCalls.incrementAndGet();
                send(exchange, 200, "{\"status\":\"IN_REVIEW\"}");
            } else {
                send(exchange, 404, "{\"error\":\"not found\"}");
            }
        });

        PriorAuthApi api = apiFor(baseUrl);

        assertThatThrownBy(() -> api.awaitDecision("pa-1", new FixedDelayStrategy(0, 3)))
                .isInstanceOf(PollException.class);

        // It exhausted exactly the attempt budget before giving up.
        assertThat(statusCalls.get()).isEqualTo(3);
    }
}
