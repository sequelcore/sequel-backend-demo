package com.sequel.demo.registry.domain.entities;

import com.sequel.demo.registry.domain.valueobjects.BlockId;
import com.sequel.demo.registry.domain.valueobjects.BlockName;
import java.util.Objects;

public record Block(BlockId id, BlockName name, boolean active) {
    public Block {
        Objects.requireNonNull(id, "block id is required");
        Objects.requireNonNull(name, "block name is required");
    }

    public static Block register(long id, String name, boolean active) {
        return new Block(BlockId.of(id), BlockName.of(name), active);
    }
}
