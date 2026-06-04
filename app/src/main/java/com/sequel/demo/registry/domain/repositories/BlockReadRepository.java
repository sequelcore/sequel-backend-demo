package com.sequel.demo.registry.domain.repositories;

import com.sequel.demo.registry.domain.entities.Block;
import com.sequel.demo.registry.domain.valueobjects.BlockId;
import java.util.List;
import java.util.Optional;

public interface BlockReadRepository {
    Optional<Block> findById(BlockId id);

    List<Block> findAll();

    Optional<Block> findActiveById(BlockId id);

    long countActive();

    boolean existsActive(BlockId id);
}
