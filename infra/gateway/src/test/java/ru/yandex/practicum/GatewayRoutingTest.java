package ru.yandex.practicum;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS;
import static org.springframework.http.HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD;
import static org.springframework.http.HttpHeaders.ORIGIN;
import static org.springframework.http.HttpHeaders.SET_COOKIE;
import static org.springframework.http.HttpHeaders.WWW_AUTHENTICATE;
import static org.springframework.http.MediaType.APPLICATION_JSON;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class GatewayRoutingTest {
    private static final Map<String, AtomicInteger> ATTEMPTS = new ConcurrentHashMap<>();
    private static final HttpServer FIRST = backend("first");
    private static final HttpServer SECOND = backend("second");

    @Autowired private WebTestClient client;

    @DynamicPropertySource
    static void discovery(DynamicPropertyRegistry properties) {
        properties.add("spring.cloud.discovery.client.simple.instances.order-service[0].uri", () -> uri(FIRST));
        properties.add("spring.cloud.discovery.client.simple.instances.product-service[0].uri", () -> uri(FIRST));
        properties.add("spring.cloud.discovery.client.simple.instances.product-service[1].uri", () -> uri(SECOND));
        properties.add("spring.cloud.discovery.client.simple.instances.inventory-service[0].uri", () -> uri(SECOND));
    }

    @BeforeEach
    void resetRequests() {
        ATTEMPTS.clear();
    }

    @AfterAll
    static void stopBackends() {
        FIRST.stop(0);
        SECOND.stop(0);
    }

    @ParameterizedTest
    @CsvSource({"/api/orders,first", "/api/orders/42,first", "/api/inventory,second",
            "/api/inventory/42,second"})
    void routesToTheCorrectServiceWithoutRewritingPaths(String path, String instance) {
        client.get().uri(path + "?query=lamp").headers(headers -> headers.setBasicAuth("anna", "anna")).exchange()
                .expectStatus().isOk()
                .expectBody()
                .jsonPath("$.path").isEqualTo(path)
                .jsonPath("$.query").isEqualTo("query=lamp")
                .jsonPath("$.instance").isEqualTo(instance);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/products", "/api/products/42", "/api/categories", "/api/categories/42"})
    void balancesCatalogRequestsAcrossInstances(String path) {
        var instances = new HashSet<String>();
        for (int i = 0; i < 4; i++) {
            client.get().uri(path).exchange().expectStatus().isOk()
                    .expectBody()
                    .jsonPath("$.path").isEqualTo(path)
                    .jsonPath("$.instance").value(value -> instances.add((String) value));
        }
        assertThat(instances).containsExactlyInAnyOrder("first", "second");
    }

    @Test
    void retriesGetAfterTemporaryFailures() {
        client.get().uri("/api/products/retry").exchange().expectStatus().isOk();
        assertThat(attempts("/api/products/retry")).isEqualTo(3);
    }

    @Test
    void limitsRetriesWhenServiceRemainsUnavailable() {
        client.get().uri("/api/orders/unavailable").headers(headers -> headers.setBasicAuth("ivan", "ivan"))
                .exchange().expectStatus().isEqualTo(503);
        assertThat(attempts("/api/orders/unavailable")).isEqualTo(3);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH", "DELETE"})
    void neverRetriesWriteRequests(String method) {
        client.method(HttpMethod.valueOf(method)).uri("/api/inventory/unavailable")
                .headers(headers -> headers.setBasicAuth("anna", "anna"))
                .contentType(APPLICATION_JSON).bodyValue("{\"quantity\":1}")
                .exchange().expectStatus().isEqualTo(503);
        assertThat(attempts("/api/inventory/unavailable")).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"/api/products/missing,404", "/api/products/error,500"})
    void doesNotRetryPermanentErrors(String path, int status) {
        client.get().uri(path).exchange().expectStatus().isEqualTo(status);
        assertThat(attempts(path)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/products", "/api/categories", "/api/inventory"})
    void catalogReadsArePublic(String path) {
        client.get().uri(path).exchange().expectStatus().isOk();
    }

    @Test
    void orderCreationRequiresValidBasicCredentialsOnEachRequest() {
        client.post().uri("/api/orders").header(ORIGIN, "http://localhost:3000").exchange()
                .expectStatus().isUnauthorized()
                .expectHeader().exists(WWW_AUTHENTICATE)
                .expectHeader().valueEquals(ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000")
                .expectHeader().doesNotExist(SET_COOKIE);
        client.post().uri("/api/orders").headers(headers -> headers.setBasicAuth("ivan", "wrong"))
                .exchange().expectStatus().isUnauthorized();
        assertThat(ATTEMPTS).isEmpty();

        for (String username : new String[]{"ivan", "anna"}) {
            client.post().uri("/api/orders").headers(headers -> headers.setBasicAuth(username, username)).exchange()
                    .expectStatus().isOk()
                    .expectHeader().doesNotExist(SET_COOKIE);
        }
        client.post().uri("/api/orders").exchange().expectStatus().isUnauthorized();
        assertThat(attempts("/api/orders")).isEqualTo(2);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/api/orders/42", "/api/orders/by-email?email=ivan@example.com"})
    void orderDetailsRequireUserRole(String path) {
        client.get().uri(path).exchange().expectStatus().isUnauthorized();
        assertThat(ATTEMPTS).isEmpty();
        client.get().uri(path).headers(headers -> headers.setBasicAuth("ivan", "ivan"))
                .exchange().expectStatus().isOk();
    }

    @Test
    void listingAllOrdersRequiresAdminRole() {
        client.get().uri("/api/orders").headers(headers -> headers.setBasicAuth("ivan", "ivan"))
                .exchange().expectStatus().isForbidden();
        assertThat(ATTEMPTS).isEmpty();
        client.get().uri("/api/orders").headers(headers -> headers.setBasicAuth("anna", "anna"))
                .exchange().expectStatus().isOk();
        assertThat(attempts("/api/orders")).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"PATCH,/api/products/42", "POST,/api/categories", "PUT,/api/inventory",
            "POST,/api/inventory/reserve", "DELETE,/api/products/42"})
    void catalogWritesRequireAdminRole(String method, String path) {
        client.method(HttpMethod.valueOf(method)).uri(path)
                .headers(headers -> headers.setBasicAuth("ivan", "ivan"))
                .exchange().expectStatus().isForbidden();
        assertThat(ATTEMPTS).isEmpty();
        client.method(HttpMethod.valueOf(method)).uri(path)
                .headers(headers -> headers.setBasicAuth("anna", "anna"))
                .exchange().expectStatus().isOk();
        assertThat(attempts(path)).isEqualTo(1);
    }

    @ParameterizedTest
    @CsvSource({"GET,/unknown", "GET,/api/orders/42/items", "PUT,/api/orders/42", "HEAD,/api/products"})
    void routesOutsideTheAccessRulesAreForbiddenEvenForAdmin(String method, String path) {
        client.method(HttpMethod.valueOf(method)).uri(path)
                .headers(headers -> headers.setBasicAuth("anna", "anna"))
                .exchange().expectStatus().isForbidden();
        assertThat(ATTEMPTS).isEmpty();
    }

    @Test
    void handlesPreflightAtGatewayWithoutCallingBackend() {
        client.options().uri("/api/orders")
                .header(ORIGIN, "http://localhost:3000")
                .header(ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .header(ACCESS_CONTROL_REQUEST_HEADERS, "content-type,authorization")
                .exchange().expectStatus().isOk()
                .expectHeader().valueEquals(ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000");
        assertThat(ATTEMPTS).isEmpty();
    }

    @Test
    void addsCorsHeadersToActualResponses() {
        client.get().uri("/api/products").header(ORIGIN, "http://localhost:3000")
                .exchange().expectStatus().isOk()
                .expectHeader().valueEquals(ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000");
    }

    @Test
    void rejectsUntrustedOrigins() {
        client.options().uri("/api/orders").header(ORIGIN, "https://untrusted.example")
                .header(ACCESS_CONTROL_REQUEST_METHOD, "POST")
                .exchange().expectStatus().isForbidden()
                .expectHeader().doesNotExist(ACCESS_CONTROL_ALLOW_ORIGIN);
        assertThat(ATTEMPTS).isEmpty();
    }

    private static HttpServer backend(String instance) {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/", exchange -> respond(exchange, instance));
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void respond(HttpExchange exchange, String instance) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            int attempt = ATTEMPTS.computeIfAbsent(path, key -> new AtomicInteger()).incrementAndGet();
            int status = path.endsWith("/unavailable") || path.endsWith("/retry") && attempt < 3 ? 503
                    : path.endsWith("/missing") ? 404 : path.endsWith("/error") ? 500 : 200;
            byte[] body = """
                    {"path":"%s","query":"%s","instance":"%s"}
                    """.formatted(path, exchange.getRequestURI().getRawQuery(), instance)
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    private static String uri(HttpServer server) {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private static int attempts(String path) {
        return ATTEMPTS.get(path).get();
    }
}
