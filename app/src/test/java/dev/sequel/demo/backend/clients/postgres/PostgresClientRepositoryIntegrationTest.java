package dev.sequel.demo.backend.clients.postgres;

import static org.assertj.core.api.Assertions.assertThat;

import dev.sequel.demo.backend.clients.ClientSummary;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

@SpringBootTest
@Testcontainers
final class PostgresClientRepositoryIntegrationTest {
    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private PostgresClientRepository repository;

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
        jdbcTemplate.execute(
            """
            create table if not exists clients (
                id bigint primary key,
                name text not null,
                active boolean not null
            )
            """
        );
        jdbcTemplate.update("delete from clients");
        jdbcTemplate.update("insert into clients (id, name, active) values (?, ?, ?)", 7L, "Ada", true);
        jdbcTemplate.update("insert into clients (id, name, active) values (?, ?, ?)", 8L, "Grace", false);
    }

    @Test
    void executesMortarQueriesAgainstPostgreSql() {
        assertThat(repository.findById(7L)).contains(new ClientSummary(7L, "Ada"));
        assertThat(repository.findAll()).containsExactly(
            new ClientSummary(7L, "Ada"),
            new ClientSummary(8L, "Grace")
        );
        assertThat(repository.findActiveById(7L)).contains(new ClientSummary(7L, "Ada"));
        assertThat(repository.findActiveById(8L)).isEmpty();
        assertThat(repository.countActive()).isEqualTo(1L);
        assertThat(repository.existsActive(7L)).isTrue();
        assertThat(repository.existsActive(8L)).isFalse();

        Optional<ClientSummary> created = repository.create(9L, "Lin", true);
        assertThat(created).contains(new ClientSummary(9L, "Lin"));
        assertThat(repository.countActive()).isEqualTo(2L);

        assertThat(repository.deactivate(9L)).isEqualTo(1);
        assertThat(repository.existsActive(9L)).isFalse();

        assertThat(repository.delete(9L)).isEqualTo(1);
        assertThat(repository.findById(9L)).isEmpty();
    }
}
