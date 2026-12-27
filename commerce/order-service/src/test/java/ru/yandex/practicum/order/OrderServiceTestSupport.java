package ru.yandex.practicum.order;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

abstract class OrderServiceTestSupport {
    private static final Map<Long, String> PRODUCTS = new ConcurrentHashMap<>();
    private static final HttpServer SERVER = startServer();
    protected static final AtomicInteger productCalls = new AtomicInteger();
    protected static final AtomicInteger inventoryCalls = new AtomicInteger();
    protected static volatile int productStatus;
    protected static volatile int inventoryStatus;
    protected static volatile int availableQuantity;
    protected static volatile long productDelayMillis;

    @Autowired
    protected CircuitBreakerRegistry breakers;

    @DynamicPropertySource
    static void clients(DynamicPropertyRegistry properties) {
        String uri = "http://127.0.0.1:" + SERVER.getAddress().getPort();
        properties.add("spring.cloud.discovery.client.simple.instances.product-service[0].uri", () -> uri);
        properties.add("spring.cloud.discovery.client.simple.instances.inventory-service[0].uri", () -> uri);
    }

    @BeforeEach
    void resetDependencies() {
        PRODUCTS.clear();
        product(1L, "Lamp", "12.34");
        product(2L, "Sensor", "5.00");
        productStatus = 200;
        inventoryStatus = 200;
        availableQuantity = 100;
        productDelayMillis = 0;
        productCalls.set(0);
        inventoryCalls.set(0);
        breakers.getAllCircuitBreakers().forEach(breaker -> breaker.reset());
    }

    protected static void product(long id, String name, String price) {
        PRODUCTS.put(id, """
                {"id":%d,"name":"%s","price":%s,"active":true}
                """.formatted(id, name, price));
    }

    private static HttpServer startServer() {
        try {
            HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            server.createContext("/api/products/", OrderServiceTestSupport::productResponse);
            server.createContext("/api/inventory/", OrderServiceTestSupport::inventoryResponse);
            server.start();
            return server;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static void productResponse(HttpExchange exchange) throws IOException {
        productCalls.incrementAndGet();
        if (productDelayMillis > 0) {
            try {
                Thread.sleep(productDelayMillis);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        long id = Long.parseLong(exchange.getRequestURI().getPath().substring("/api/products/".length()));
        String product = PRODUCTS.get(id);
        respond(exchange, productStatus != 200 ? productStatus : product == null ? 404 : 200,
                product == null ? "{}" : product);
    }

    private static void inventoryResponse(HttpExchange exchange) throws IOException {
        inventoryCalls.incrementAndGet();
        long id = Long.parseLong(exchange.getRequestURI().getPath().substring("/api/inventory/".length()));
        respond(exchange, inventoryStatus,
                "{\"productId\":%d,\"availableQuantity\":%d}".formatted(id, availableQuantity));
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        try (exchange) {
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
        }
    }
}
