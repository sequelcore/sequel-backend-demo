package com.sequel.demo.registry.presentation;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sequel.demo.registry.infrastructure.persistence.repositories.PostgresBlockFixture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
final class BlockControllerIntegrationTest {
    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void postgresProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", POSTGRES::getJdbcUrl);
        registry.add("spring.datasource.username", POSTGRES::getUsername);
        registry.add("spring.datasource.password", POSTGRES::getPassword);
    }

    @BeforeEach
    void resetDatabase() {
        PostgresBlockFixture.reset(jdbcTemplate);
    }

    @Test
    void exposesAllMortarBackedBlockOperationsOverHttp() throws Exception {
        mockMvc.perform(get("/api/v1/blocks"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(1))
            .andExpect(jsonPath("$[0].name").value("Mortar"))
            .andExpect(jsonPath("$[0].active").value(true))
            .andExpect(jsonPath("$[1].id").value(2))
            .andExpect(jsonPath("$[1].name").value("Vigil"))
            .andExpect(jsonPath("$[1].active").value(false));

        mockMvc.perform(get("/api/v1/blocks/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.name").value("Mortar"))
            .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/blocks/1/active"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.name").value("Mortar"))
            .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/blocks/active/count"))
            .andExpect(status().isOk())
            .andExpect(content().string("1"));

        mockMvc.perform(get("/api/v1/blocks/1/active/exists"))
            .andExpect(status().isOk())
            .andExpect(content().string("true"));

        mockMvc.perform(get("/api/v1/blocks/2/active/exists"))
            .andExpect(status().isOk())
            .andExpect(content().string("false"));

        mockMvc.perform(get("/api/v1/blocks/99"))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/v1/blocks/2/active"))
            .andExpect(status().isNotFound());

        mockMvc.perform(post("/api/v1/blocks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new BlockRequest(3L, "Anvil", true))))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/api/v1/blocks/3"))
            .andExpect(jsonPath("$.id").value(3))
            .andExpect(jsonPath("$.name").value("Anvil"))
            .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/blocks/3"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(3))
            .andExpect(jsonPath("$.name").value("Anvil"))
            .andExpect(jsonPath("$.active").value(true));

        mockMvc.perform(get("/api/v1/blocks/active/count"))
            .andExpect(status().isOk())
            .andExpect(content().string("2"));

        mockMvc.perform(patch("/api/v1/blocks/3/deactivate"))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/blocks/3/active/exists"))
            .andExpect(status().isOk())
            .andExpect(content().string("false"));

        mockMvc.perform(delete("/api/v1/blocks/3"))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/blocks/3"))
            .andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidCreateRequestsBeforeCallingPersistence() throws Exception {
        mockMvc.perform(post("/api/v1/blocks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new BlockRequest(null, "Anvil", true))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("id is required"));

        mockMvc.perform(post("/api/v1/blocks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new BlockRequest(3L, " ", true))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("name is required"));

        mockMvc.perform(post("/api/v1/blocks")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new BlockRequest(3L, "Anvil", null))))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("active is required"));

        mockMvc.perform(post("/api/v1/blocks")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.error").value("Bad Request"))
            .andExpect(jsonPath("$.message").value("malformed JSON request"));
    }

    @Test
    void rejectsInvalidPathVariablesWithStableErrorBody() throws Exception {
        mockMvc.perform(get("/api/v1/blocks/not-a-number"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.error").value("Bad Request"))
            .andExpect(jsonPath("$.message").value("id must be a number"));
    }

    @Test
    void reportsMissingMutationTargets() throws Exception {
        mockMvc.perform(patch("/api/v1/blocks/99/deactivate"))
            .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/blocks/99"))
            .andExpect(status().isNotFound());
    }
}
