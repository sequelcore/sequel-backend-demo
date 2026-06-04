package com.sequel.demo.registry.domain.valueobjects;

public record BlockId(long value) {
    public BlockId {
        if (value <= 0) {
            throw new IllegalArgumentException("block id must be positive");
        }
    }

    public static BlockId of(long value) {
        return new BlockId(value);
    }
}
