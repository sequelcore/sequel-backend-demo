package com.sequel.demo.registry.application.dto;

import java.util.Objects;

public record CreateBlockCommand(Long id, String name, Boolean active) {
    public CreateBlockCommand {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(name, "name is required");
        Objects.requireNonNull(active, "active is required");
        name = name.trim();
        if (name.isBlank()) {
            throw new IllegalArgumentException("name is required");
        }
    }
}
