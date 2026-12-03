package com.njmarshall.aitest.projects;

import com.njmarshall.aitest.projects.healthcare.client.PriorAuthApi;
import com.njmarshall.aitest.projects.healthcare.factory.PriorAuthFactory;
import com.njmarshall.aitest.projects.insurance.client.ClaimApi;
import com.njmarshall.aitest.projects.insurance.factory.ClaimFactory;
import com.njmarshall.aitest.shared.client.ApiClientFactory;
import com.njmarshall.aitest.shared.client.ApiResponse;
import com.njmarshall.aitest.shared.client.poll.FixedDelayStrategy;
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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Proves the headline Interface Segregation claim end to end: one {@link ApiClientFactory} serving
 * two different API servers in a single run. A healthcare prior authorization and an insurance claim
 * are driven to their terminal states against two separate live servers at once, each over real
 * HTTP via the JDK's own {@link HttpServer}, no third party dependency.
 *
 * <p>This is also the only test that exercises the insurance workflow end to end, so it brings that
 * domain under the same bar as healthcare.
 */
class MultiServerIntegrationTest {

    private final List<HttpServer> servers = new ArrayList<>();

    @AfterEach
    void stopAllServers() {
        servers.forEach(s -> s.stop(0));
        servers.clear();
    }

    private String start(String contextPath, HttpHandler handler) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(contextPath, handler);
        server.start();
        servers.add(server);
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    @Test
    void oneFactoryServesHealthcareAndInsuranceInTheSameRun() throws IOException {
        AtomicInteger healthcareStatusCalls = new AtomicInteger(0);
        AtomicInteger insuranceStatusCalls = new AtomicInteger(0);

        // Healthcare server: submit a prior auth, then advance RECEIVED -> IN_REVIEW -> APPROVED.
        String healthcareUrl = start("/prior-authorizations", exchange -> {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            drain(exchange);
            if ("POST".equals(method) && "/prior-authorizations".equals(path)) {
                send(exchange, 201, "{\"id\":\"pa-1\"}");
            } else if ("GET".equals(method) && "/prior-authorizations/pa-1".equals(path)) {
                int n = healthcareStatusCalls.incrementAndGet();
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

        // Insurance server: submit a claim, then advance SUBMITTED -> IN_ADJUDICATION -> PAID.
        String insuranceUrl = start("/claims", exchange -> {
            String method = exchange.getRequestMethod();
            String path = exchange.getRequestURI().getPath();
            drain(exchange);
            if ("POST".equals(method) && "/claims".equals(path)) {
                send(exchange, 201, "{\"id\":\"clm-1\"}");
            } else if ("GET".equals(method) && "/claims/clm-1".equals(path)) {
                int n = insuranceStatusCalls.incrementAndGet();
                String status = switch (n) {
                    case 1 -> "SUBMITTED";
                    case 2 -> "IN_ADJUDICATION";
                    default -> "PAID";
                };
                send(exchange, 200, "{\"status\":\"" + status + "\"}");
            } else {
                send(exchange, 404, "{\"error\":\"not found\"}");
            }
        });

        // One factory, two servers, addressed by their logical names.
        FrameworkProperties.Server healthcare = server("healthcare", healthcareUrl);
        FrameworkProperties.Server insurance = server("insurance", insuranceUrl);
        ApiClientFactory factory = new ApiClientFactory(
                List.of(healthcare, insurance), new FrameworkProperties.Poll(), RestClient.builder());

        assertThat(factory.serverNames()).containsExactlyInAnyOrder("healthcare", "insurance");

        // Drive the healthcare workflow against its server.
        PriorAuthApi priorAuth = new PriorAuthApi(factory.sync("healthcare"), factory.async("healthcare"));
        ApiResponse paSubmit = priorAuth.submit(new PriorAuthFactory().build());
        assertThat(paSubmit.field("id")).isEqualTo("pa-1");
        ApiResponse paDecision = priorAuth.awaitDecision("pa-1", new FixedDelayStrategy(0, 5));
        assertThat(paDecision.field("status")).isEqualTo("APPROVED");

        // Drive the insurance workflow against its server, in the same test run.
        ClaimApi claims = new ClaimApi(factory.sync("insurance"), factory.async("insurance"));
        ApiResponse claimSubmit = claims.submit(new ClaimFactory().build());
        assertThat(claimSubmit.field("id")).isEqualTo("clm-1");
        ApiResponse claimDecision = claims.awaitAdjudication("clm-1", new FixedDelayStrategy(0, 5));
        assertThat(claimDecision.field("status")).isEqualTo("PAID");

        // Each server really handled its own three status polls, proving the clients are distinct.
        assertThat(healthcareStatusCalls.get()).isEqualTo(3);
        assertThat(insuranceStatusCalls.get()).isEqualTo(3);
    }

    private static FrameworkProperties.Server server(String name, String baseUrl) {
        FrameworkProperties.Server cfg = new FrameworkProperties.Server();
        cfg.setName(name);
        cfg.setBaseUrl(baseUrl);
        return cfg;
    }

    private static void send(HttpExchange exchange, int status, String json) throws IOException {
        byte[] body = json.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(status, body.length);
        try (OutputStream os = exchange.getResponseBody()) {
            os.write(body);
        }
    }

    private static void drain(HttpExchange exchange) throws IOException {
        exchange.getRequestBody().readAllBytes();
    }
}
