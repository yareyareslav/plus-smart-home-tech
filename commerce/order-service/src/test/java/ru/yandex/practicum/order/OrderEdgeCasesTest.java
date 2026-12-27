package ru.yandex.practicum.order;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class OrderEdgeCasesTest extends OrderServiceTestSupport {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    @Test
    void orderPersistsSnapshotAndCalculatesDecimalTotal() throws Exception {
        product(987654321L, "Snapshot A", "0.10");
        product(987654322L, "Snapshot B", "0.20");
        String response = mvc.perform(post("/api/orders").contentType(APPLICATION_JSON).content("""
                {"customerName":"Buyer","customerEmail":"edge@example.com","items":[
                  {"productId":987654321,"productName":"Snapshot A","quantity":3,"price":0.10},
                  {"productId":987654322,"productName":"Snapshot B","quantity":2,"price":0.20}
                ]}
                """))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(response).get("id").asLong();
        mvc.perform(get("/api/orders/{id}", id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.totalPrice").value(0.70))
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andExpect(jsonPath("$.createdAt").exists())
                .andExpect(jsonPath("$.items[0].productName").value("Snapshot A"))
                .andExpect(jsonPath("$.items[0].price").value(0.10))
                .andExpect(jsonPath("$.items[1].quantity").value(2));
        mvc.perform(get("/api/orders/by-email").param("email", "absent@example.com"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
    }

    @Test
    void nullAndInvalidItemsAreRejectedAndUnknownOrdersReturn404() throws Exception {
        for (String item : new String[]{"null", "{\"productId\":1,\"productName\":\"A\",\"quantity\":0,\"price\":1}"}) {
            mvc.perform(post("/api/orders").contentType(APPLICATION_JSON).content(
                    "{\"customerName\":\"Buyer\",\"customerEmail\":\"edge@example.com\",\"items\":[" + item + "]}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.validationErrors").exists());
        }
        mvc.perform(get("/api/orders/99999999")).andExpect(status().isNotFound());
    }
}
