package ru.yandex.practicum.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.util.Map;

import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogEdgeCasesTest {
    @Autowired private MockMvc mvc;
    @Autowired private ObjectMapper json;

    @Test
    void nullPatchPreservesSnapshotAndDeactivationHidesProductFromCatalog() throws Exception {
        String category = mvc.perform(post("/api/categories").contentType(APPLICATION_JSON)
                .content("{\"name\":\"Edge category\"}"))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long categoryId = json.readTree(category).get("id").asLong();
        String created = mvc.perform(post("/api/products").contentType(APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "UniqueEdgeLamp", "description", "snapshot",
                        "price", new BigDecimal("12.34"), "categoryId", categoryId))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(created).get("id").asLong();
        mvc.perform(patch("/api/products/{id}", id).contentType(APPLICATION_JSON)
                .content("{\"name\":null,\"price\":null,\"active\":false}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("UniqueEdgeLamp"))
                .andExpect(jsonPath("$.description").value("snapshot"))
                .andExpect(jsonPath("$.price").value(12.34)).andExpect(jsonPath("$.active").value(false));
        mvc.perform(get("/api/products/search").param("query", "UniqueEdgeLamp"))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/products/category/{id}", categoryId))
                .andExpect(status().isOk()).andExpect(content().json("[]"));
        mvc.perform(get("/api/products/{id}", id)).andExpect(status().isOk());
    }

    @Test
    void invalidRequestsAndUnknownResourcesUseErrorContract() throws Exception {
        mvc.perform(get("/api/products/99999999")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").exists());
        mvc.perform(get("/api/categories/99999999")).andExpect(status().isNotFound());
        mvc.perform(get("/api/products/search")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/products/not-a-number")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/products").contentType(APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").exists());
        mvc.perform(post("/api/products").contentType(APPLICATION_JSON)
                .content("{\"name\":\"Lamp\",\"price\":1,\"categoryId\":99999999}"))
                .andExpect(status().isNotFound());
    }
}
