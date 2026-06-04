package com.sequel.demo.registry.domain.valueobjects;

import java.util.Objects;

public record BlockName(String value) {
    public BlockName {
        Objects.requireNonNull(value, "block name is required");
        value = value.trim();
        if (value.isBlank()) {
            throw new IllegalArgumentException("block name is required");
        }
    }

    public static BlockName of(String value) {
        return new BlockName(value);
    }
}
