package com.sequel.demo.registry.infrastructure.persistence.repositories;

import static org.assertj.core.api.Assertions.assertThat;

import com.sequel.demo.registry.domain.entities.Block;
import com.sequel.demo.registry.domain.valueobjects.BlockId;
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
final class MortarBlockRepositoryIntegrationTest {
    @Container
    private static final PostgreSQLContainer<?> POSTGRES =
        new PostgreSQLContainer<>("postgres:16-alpine");

    @Autowired
    private MortarBlockRepository repository;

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
    void executesMortarQueriesAgainstPostgreSql() {
        assertThat(repository.findById(BlockId.of(1L))).contains(Block.register(1L, "Mortar", true));
        assertThat(repository.findAll()).containsExactly(
            Block.register(1L, "Mortar", true),
            Block.register(2L, "Vigil", false)
        );
        assertThat(repository.findActiveById(BlockId.of(1L))).contains(Block.register(1L, "Mortar", true));
        assertThat(repository.findActiveById(BlockId.of(2L))).isEmpty();
        assertThat(repository.countActive()).isEqualTo(1L);
        assertThat(repository.existsActive(BlockId.of(1L))).isTrue();
        assertThat(repository.existsActive(BlockId.of(2L))).isFalse();

        Optional<Block> created = repository.save(Block.register(3L, "Anvil", true));
        assertThat(created).contains(Block.register(3L, "Anvil", true));
        assertThat(repository.countActive()).isEqualTo(2L);

        assertThat(repository.deactivate(BlockId.of(3L))).isEqualTo(1);
        assertThat(repository.existsActive(BlockId.of(3L))).isFalse();

        assertThat(repository.delete(BlockId.of(3L))).isEqualTo(1);
        assertThat(repository.findById(BlockId.of(3L))).isEmpty();
    }
}
