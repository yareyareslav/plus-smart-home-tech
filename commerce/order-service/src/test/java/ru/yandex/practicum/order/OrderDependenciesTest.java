package ru.yandex.practicum.order;

import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import ru.yandex.practicum.order.repository.OrderRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class OrderDependenciesTest extends OrderServiceTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private OrderRepository orders;

    @Test
    void usesCatalogSnapshotInsteadOfClientSuppliedPriceAndName() throws Exception {
        mvc.perform(post("/api/orders").contentType(APPLICATION_JSON).content("""
                {"customerName":"Buyer","customerEmail":"buyer@example.com","items":[
                  {"productId":1,"productName":"Forged name","quantity":2,"price":0.01}
                ]}
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].productName").value("Lamp"))
                .andExpect(jsonPath("$.items[0].price").value(12.34))
                .andExpect(jsonPath("$.totalPrice").value(24.68));
        assertThat(productCalls.get()).isEqualTo(1);
        assertThat(inventoryCalls.get()).isEqualTo(1);
    }

    @Test
    void acceptsProductIdAndQuantityWithoutLegacySnapshotFields() throws Exception {
        createOrder().andExpect(status().isCreated());
    }

    @Test
    void sumsDuplicateItemsBeforeCheckingStock() throws Exception {
        availableQuantity = 3;
        long count = orders.count();
        mvc.perform(post("/api/orders").contentType(APPLICATION_JSON).content("""
                {"customerName":"Buyer","customerEmail":"buyer@example.com","items":[
                  {"productId":1,"quantity":2},{"productId":1,"quantity":2}
                ]}
                """))
                .andExpect(status().isConflict());
        assertThat(orders.count()).isEqualTo(count);
        assertThat(inventoryCalls.get()).isEqualTo(1);
    }

    @Test
    void businessErrorsDoNotOpenCircuitBreaker() throws Exception {
        productStatus = 404;
        for (int i = 0; i < 6; i++) {
            createOrder().andExpect(status().isNotFound());
        }
        CircuitBreaker breaker = breakers.circuitBreaker("product-service");
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
        assertThat(breaker.getMetrics().getNumberOfFailedCalls()).isZero();
        productStatus = 200;
        createOrder().andExpect(status().isCreated());
    }

    @Test
    void opensCircuitOnServerErrorsAndRecoversThroughHalfOpenState() throws Exception {
        productStatus = 503;
        long count = orders.count();
        for (int i = 0; i < 5; i++) {
            createOrder().andExpect(status().isServiceUnavailable());
        }
        CircuitBreaker breaker = breakers.circuitBreaker("product-service");
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(productCalls.get()).isEqualTo(5);
        createOrder().andExpect(status().isServiceUnavailable());
        assertThat(productCalls.get()).isEqualTo(5);
        assertThat(orders.count()).isEqualTo(count);

        productStatus = 200;
        breaker.transitionToHalfOpenState();
        createOrder().andExpect(status().isCreated());
        createOrder().andExpect(status().isCreated());
        assertThat(breaker.getState()).isEqualTo(CircuitBreaker.State.CLOSED);
    }

    @Test
    void protectsInventoryCallsWithAnIndependentCircuitBreaker() throws Exception {
        inventoryStatus = 503;
        for (int i = 0; i < 5; i++) {
            createOrder().andExpect(status().isServiceUnavailable());
        }
        assertThat(breakers.circuitBreaker("inventory-service").getState())
                .isEqualTo(CircuitBreaker.State.OPEN);
        assertThat(breakers.circuitBreaker("product-service").getState())
                .isEqualTo(CircuitBreaker.State.CLOSED);
        createOrder().andExpect(status().isServiceUnavailable());
        assertThat(inventoryCalls.get()).isEqualTo(5);
    }

    @Test
    void timesOutSlowDependenciesWithoutSavingOrder() throws Exception {
        productDelayMillis = 2500;
        long count = orders.count();
        createOrder().andExpect(status().isServiceUnavailable());
        assertThat(orders.count()).isEqualTo(count);
        assertThat(productCalls.get()).isEqualTo(1);
    }

    private org.springframework.test.web.servlet.ResultActions createOrder() throws Exception {
        return mvc.perform(post("/api/orders").contentType(APPLICATION_JSON).content("""
                {"customerName":"Buyer","customerEmail":"buyer@example.com","items":[
                  {"productId":1,"quantity":2}
                ]}
                """));
    }
}
