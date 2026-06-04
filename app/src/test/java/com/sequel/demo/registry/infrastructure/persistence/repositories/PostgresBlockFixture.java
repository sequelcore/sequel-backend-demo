package com.sequel.demo.registry.infrastructure.persistence.repositories;

import org.springframework.jdbc.core.JdbcTemplate;

public final class PostgresBlockFixture {
    private PostgresBlockFixture() {}

    public static void reset(JdbcTemplate jdbcTemplate) {
        jdbcTemplate.execute(
            """
            create table if not exists sequel_blocks (
                id bigint primary key,
                name text not null,
                active boolean not null
            )
            """
        );
        jdbcTemplate.update("delete from sequel_blocks");
        jdbcTemplate.update(
            "insert into sequel_blocks (id, name, active) values (?, ?, ?)",
            1L,
            "Mortar",
            true
        );
        jdbcTemplate.update(
            "insert into sequel_blocks (id, name, active) values (?, ?, ?)",
            2L,
            "Vigil",
            false
        );
    }
}
