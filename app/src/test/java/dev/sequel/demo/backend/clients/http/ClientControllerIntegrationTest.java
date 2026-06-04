package dev.sequel.demo.backend.clients.http;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.sequel.demo.backend.clients.postgres.PostgresClientFixture;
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
final class ClientControllerIntegrationTest {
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
        PostgresClientFixture.reset(jdbcTemplate);
    }

    @Test
    void exposesAllMortarBackedClientOperationsOverHttp() throws Exception {
        mockMvc.perform(get("/api/clients"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$[0].id").value(7))
            .andExpect(jsonPath("$[0].name").value("Ada"))
            .andExpect(jsonPath("$[1].id").value(8))
            .andExpect(jsonPath("$[1].name").value("Grace"));

        mockMvc.perform(get("/api/clients/7"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(7))
            .andExpect(jsonPath("$.name").value("Ada"));

        mockMvc.perform(get("/api/clients/8/active"))
            .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/clients/active/count"))
            .andExpect(status().isOk())
            .andExpect(content().string("1"));

        mockMvc.perform(get("/api/clients/7/active/exists"))
            .andExpect(status().isOk())
            .andExpect(content().string("true"));

        mockMvc.perform(post("/api/clients")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ClientRequest(9L, "Lin", true))))
            .andExpect(status().isCreated())
            .andExpect(header().string("Location", "/api/clients/9"))
            .andExpect(jsonPath("$.id").value(9))
            .andExpect(jsonPath("$.name").value("Lin"));

        mockMvc.perform(get("/api/clients/active/count"))
            .andExpect(status().isOk())
            .andExpect(content().string("2"));

        mockMvc.perform(patch("/api/clients/9/deactivate"))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/clients/9/active/exists"))
            .andExpect(status().isOk())
            .andExpect(content().string("false"));

        mockMvc.perform(delete("/api/clients/9"))
            .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/clients/9"))
            .andExpect(status().isNotFound());
    }

    @Test
    void rejectsInvalidCreateRequestsBeforeCallingPersistence() throws Exception {
        mockMvc.perform(post("/api/clients")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ClientRequest(null, "Lin", true))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/clients")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ClientRequest(9L, " ", true))))
            .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/clients")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(new ClientRequest(9L, "Lin", null))))
            .andExpect(status().isBadRequest());
    }
}
