package com.sequel.demo.registry.application.services;

import com.sequel.demo.registry.application.dto.BlockResponse;
import com.sequel.demo.registry.application.dto.CreateBlockCommand;
import com.sequel.demo.registry.domain.entities.Block;
import com.sequel.demo.registry.domain.repositories.BlockReadRepository;
import com.sequel.demo.registry.domain.repositories.BlockRepository;
import com.sequel.demo.registry.domain.valueobjects.BlockId;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class BlockService {
    private final BlockReadRepository reader;
    private final BlockRepository writer;

    public BlockService(BlockReadRepository reader, BlockRepository writer) {
        this.reader = Objects.requireNonNull(reader, "reader is required");
        this.writer = Objects.requireNonNull(writer, "writer is required");
    }

    public Optional<BlockResponse> findById(long id) {
        return reader.findById(BlockId.of(id)).map(BlockService::toResponse);
    }

    public List<BlockResponse> findAll() {
        return reader.findAll().stream().map(BlockService::toResponse).toList();
    }

    public Optional<BlockResponse> findActiveById(long id) {
        return reader.findActiveById(BlockId.of(id)).map(BlockService::toResponse);
    }

    public long countActive() {
        return reader.countActive();
    }

    public boolean existsActive(long id) {
        return reader.existsActive(BlockId.of(id));
    }

    public Optional<BlockResponse> create(CreateBlockCommand command) {
        Objects.requireNonNull(command, "command is required");
        Block block = Block.register(command.id(), command.name(), command.active());
        return writer.save(block).map(BlockService::toResponse);
    }

    public boolean deactivate(long id) {
        return writer.deactivate(BlockId.of(id)) > 0;
    }

    public boolean delete(long id) {
        return writer.delete(BlockId.of(id)) > 0;
    }

    private static BlockResponse toResponse(Block block) {
        return new BlockResponse(block.id().value(), block.name().value(), block.active());
    }
}
