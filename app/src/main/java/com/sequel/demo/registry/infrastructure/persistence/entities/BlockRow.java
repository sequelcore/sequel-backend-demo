package com.sequel.demo.registry.infrastructure.persistence.entities;

import dev.mortar.processor.MortarColumn;
import dev.mortar.processor.MortarEntity;
import dev.mortar.processor.MortarId;

@MortarEntity(table = "sequel_blocks", alias = "b")
final class BlockRow {
    @MortarId
    @MortarColumn(name = "id", nullable = false)
    Long id;

    @MortarColumn(name = "name", nullable = false)
    String name;

    @MortarColumn(name = "active", nullable = false)
    Boolean active;
}
