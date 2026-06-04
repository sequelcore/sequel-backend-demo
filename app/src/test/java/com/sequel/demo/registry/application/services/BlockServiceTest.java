package com.sequel.demo.registry.application.services;

import static org.assertj.core.api.Assertions.assertThat;

import com.sequel.demo.registry.application.dto.BlockResponse;
import com.sequel.demo.registry.application.dto.CreateBlockCommand;
import com.sequel.demo.registry.domain.entities.Block;
import com.sequel.demo.registry.domain.repositories.BlockReadRepository;
import com.sequel.demo.registry.domain.repositories.BlockRepository;
import com.sequel.demo.registry.domain.valueobjects.BlockId;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class BlockServiceTest {
    @Test
    void coordinatesBlockUseCasesWithoutPersistenceTypes() {
        RecordingBlockGateway gateway = new RecordingBlockGateway();
        BlockService service = new BlockService(gateway, gateway);

        assertThat(service.findById(1L)).contains(new BlockResponse(1L, "Mortar", true));
        assertThat(service.findAll()).containsExactly(
            new BlockResponse(1L, "Mortar", true),
            new BlockResponse(2L, "Vigil", false)
        );
        assertThat(service.findActiveById(1L)).contains(new BlockResponse(1L, "Mortar", true));
        assertThat(service.countActive()).isEqualTo(1L);
        assertThat(service.existsActive(1L)).isTrue();
        assertThat(service.create(new CreateBlockCommand(3L, " Anvil ", true)))
            .contains(new BlockResponse(3L, "Anvil", true));
        assertThat(service.deactivate(1L)).isTrue();
        assertThat(service.delete(1L)).isTrue();
        assertThat(gateway.lastSaved()).contains(Block.register(3L, "Anvil", true));
    }

    private static final class RecordingBlockGateway implements BlockReadRepository, BlockRepository {
        private Block lastSaved;

        @Override
        public Optional<Block> findById(BlockId id) {
            return Optional.of(Block.register(id.value(), "Mortar", true));
        }

        @Override
        public List<Block> findAll() {
            return List.of(
                Block.register(1L, "Mortar", true),
                Block.register(2L, "Vigil", false)
            );
        }

        @Override
        public Optional<Block> findActiveById(BlockId id) {
            return Optional.of(Block.register(id.value(), "Mortar", true));
        }

        @Override
        public long countActive() {
            return 1L;
        }

        @Override
        public boolean existsActive(BlockId id) {
            return id.value() == 1L;
        }

        @Override
        public Optional<Block> save(Block block) {
            lastSaved = block;
            return Optional.of(block);
        }

        @Override
        public int deactivate(BlockId id) {
            return 1;
        }

        @Override
        public int delete(BlockId id) {
            return 1;
        }

        Optional<Block> lastSaved() {
            return Optional.ofNullable(lastSaved);
        }
    }
}
