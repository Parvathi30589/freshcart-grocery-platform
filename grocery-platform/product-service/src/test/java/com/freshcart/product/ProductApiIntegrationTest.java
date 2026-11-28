package com.freshcart.product;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.freshcart.common.security.JwtUtil;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integration test for the product CRUD API behind real JWT security (H2 in PostgreSQL mode).
 * Covers positive paths, validation (negative) paths and the 401 / 403 / 404 responses.
 */
@SpringBootTest(properties = {
        "spring.cloud.config.enabled=false",
        "spring.cloud.discovery.enabled=false",
        "eureka.client.enabled=false",
        "spring.datasource.url=jdbc:h2:mem:productdb;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.jpa.hibernate.ddl-auto=create-drop"
})
@AutoConfigureMockMvc
class ProductApiIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JwtUtil jwtUtil;

    private String admin() { return "Bearer " + jwtUtil.generateToken("admin1", "ADMIN", 1L); }
    private String customer() { return "Bearer " + jwtUtil.generateToken("jaya", "CUSTOMER", 2L); }

    private long createProduct(String name, String category, String price) throws Exception {
        String body = "{\"name\":\"" + name + "\",\"category\":\"" + category + "\",\"price\":" + price
                + ",\"unit\":\"kg\",\"perishable\":true}";
        String response = mockMvc.perform(post("/api/products").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).get("id").asLong();
    }

    @Test
    void listProducts_withoutToken_returns401() throws Exception {
        mockMvc.perform(get("/api/products"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void listProducts_withInvalidToken_returns401() throws Exception {
        mockMvc.perform(get("/api/products").header("Authorization", "Bearer bad.token.value"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Invalid token"));
    }

    @Test
    void customer_canReadProducts() throws Exception {
        createProduct("Readable Apples", "produce", "3.20");
        mockMvc.perform(get("/api/products").header("Authorization", customer()))
                .andExpect(status().isOk());
    }

    @Test
    void customer_cannotCreateProduct_returns403() throws Exception {
        mockMvc.perform(post("/api/products").header("Authorization", customer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hack\",\"price\":1.0}"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
    }

    @Test
    void admin_createsReadsUpdatesAndDeletesProduct() throws Exception {
        long id = createProduct("Crud Bananas", "produce", "2.50");

        mockMvc.perform(get("/api/products/" + id).header("Authorization", customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Crud Bananas"));

        mockMvc.perform(put("/api/products/" + id).header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Crud Bananas XL\",\"category\":\"produce\",\"price\":3.10}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Crud Bananas XL"));

        mockMvc.perform(delete("/api/products/" + id).header("Authorization", customer()))
                .andExpect(status().isForbidden());
        mockMvc.perform(delete("/api/products/" + id).header("Authorization", admin()))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/products/" + id).header("Authorization", admin()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error").exists());
    }

    @Test
    void createProduct_blankNameAndNegativePrice_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/products").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"\",\"price\":-5}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.name").exists())
                .andExpect(jsonPath("$.fieldErrors.price").exists());
    }

    @Test
    void createProduct_missingPrice_returns400() throws Exception {
        mockMvc.perform(post("/api/products").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"No Price\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void createProduct_clientSuppliedId_isIgnored() throws Exception {
        long first = createProduct("Id Test One", "misc", "1.00");
        String response = mockMvc.perform(post("/api/products").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":" + first + ",\"name\":\"Id Test Two\",\"price\":2.00}"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        long second = objectMapper.readTree(response).get("id").asLong();
        org.junit.jupiter.api.Assertions.assertNotEquals(first, second);
    }

    @Test
    void getUnknownProduct_returns404() throws Exception {
        mockMvc.perform(get("/api/products/987654").header("Authorization", customer()))
                .andExpect(status().isNotFound());
    }

    @Test
    void filterByCategory_andSearchByName() throws Exception {
        createProduct("Filter Yoghurt", "dairy-filter", "1.20");
        mockMvc.perform(get("/api/products").param("category", "DAIRY-FILTER").header("Authorization", customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").value("Filter Yoghurt"));
        mockMvc.perform(get("/api/products").param("search", "yoghurt").header("Authorization", customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].category").value("dairy-filter"));
    }

    @Test
    void malformedJson_returns400() throws Exception {
        mockMvc.perform(post("/api/products").header("Authorization", admin())
                        .contentType(MediaType.APPLICATION_JSON).content("{not json"))
                .andExpect(status().isBadRequest());
    }
}
