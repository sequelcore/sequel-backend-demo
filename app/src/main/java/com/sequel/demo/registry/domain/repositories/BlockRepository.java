package com.sequel.demo.registry.domain.repositories;

import com.sequel.demo.registry.domain.entities.Block;
import com.sequel.demo.registry.domain.valueobjects.BlockId;
import java.util.Optional;

public interface BlockRepository {
    Optional<Block> save(Block block);

    int deactivate(BlockId id);

    int delete(BlockId id);
}
