package dev.sequel.demo.backend.clients.postgres;

import org.springframework.jdbc.core.JdbcTemplate;

public final class PostgresClientFixture {
    private PostgresClientFixture() {}

    public static void reset(JdbcTemplate jdbcTemplate) {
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
}
