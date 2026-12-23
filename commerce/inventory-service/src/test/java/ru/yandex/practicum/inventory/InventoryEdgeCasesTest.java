package ru.yandex.practicum.inventory;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class InventoryEdgeCasesTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    @Test
    void rejectedUpdatesAndReservationsLeaveStockUnchanged() throws Exception {
        String payload = "{\"productId\":200001,\"quantity\":5}";
        mvc.perform(post("/api/inventory").contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/inventory/reserve").contentType(APPLICATION_JSON)
                .content("{\"productId\":200001,\"quantity\":4}"))
                .andExpect(status().isOk());
        mvc.perform(put("/api/inventory").contentType(APPLICATION_JSON)
                .content("{\"productId\":200001,\"quantity\":3}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/inventory/reserve").contentType(APPLICATION_JSON)
                .content("{\"productId\":200001,\"quantity\":2}"))
                .andExpect(status().isConflict());
        mvc.perform(get("/api/inventory/200001")).andExpect(status().isOk())
                .andExpect(jsonPath("$.quantity").value(5)).andExpect(jsonPath("$.reservedQuantity").value(4))
                .andExpect(jsonPath("$.availableQuantity").value(1));
        mvc.perform(post("/api/inventory").contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/inventory/99999999")).andExpect(status().isNotFound());
    }

    @Test
    void concurrentReservationsNeverLoseSuccessfulReservations() throws Exception {
        mvc.perform(post("/api/inventory").contentType(APPLICATION_JSON)
                .content("{\"productId\":200002,\"quantity\":3}"))
                .andExpect(status().isCreated());
        try (ExecutorService executor = Executors.newFixedThreadPool(8)) {
            CountDownLatch start = new CountDownLatch(1);
            List<Future<Integer>> results = new ArrayList<>();
            for (int i = 0; i < 8; i++) {
                results.add(executor.submit(() -> {
                    if (!start.await(10, TimeUnit.SECONDS)) throw new TimeoutException();
                    return mvc.perform(post("/api/inventory/reserve").contentType(APPLICATION_JSON)
                            .content("{\"productId\":200002,\"quantity\":1}"))
                            .andReturn().getResponse().getStatus();
                }));
            }
            start.countDown();
            int successful = 0;
            for (Future<Integer> result : results) {
                int status = result.get(20, TimeUnit.SECONDS);
                assertThat(status).isIn(200, 409);
                if (status == 200) successful++;
            }
            assertThat(successful).isBetween(1, 3);
            String response = mvc.perform(get("/api/inventory/200002")).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString();
            assertThat(json.readTree(response).get("reservedQuantity").asInt()).isEqualTo(successful);
            assertThat(json.readTree(response).get("availableQuantity").asInt()).isEqualTo(3 - successful);
        }
    }
}
