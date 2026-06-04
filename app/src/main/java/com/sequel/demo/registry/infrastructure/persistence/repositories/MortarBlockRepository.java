package com.sequel.demo.registry.infrastructure.persistence.repositories;

import static com.sequel.demo.registry.infrastructure.persistence.entities.QBlockRow.BLOCK_ROW;

import com.sequel.demo.registry.domain.entities.Block;
import com.sequel.demo.registry.domain.repositories.BlockReadRepository;
import com.sequel.demo.registry.domain.repositories.BlockRepository;
import com.sequel.demo.registry.domain.valueobjects.BlockId;
import dev.mortar.core.Assignment;
import dev.mortar.core.DeleteSpec;
import dev.mortar.core.InsertSpec;
import dev.mortar.core.MortarBoundMutation;
import dev.mortar.core.MortarBoundScalar;
import dev.mortar.core.MortarDb;
import dev.mortar.core.MortarReturningMutation;
import dev.mortar.core.QueryRenderer;
import dev.mortar.core.QuerySpec;
import dev.mortar.core.SimpleMortarDb;
import dev.mortar.core.UpdateSpec;
import dev.mortar.jdbc.MortarJdbcClient;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class MortarBlockRepository implements BlockReadRepository, BlockRepository {
    private final MortarJdbcClient jdbcClient;
    private final QueryRenderer renderer;
    private final MortarDb db;

    public MortarBlockRepository(MortarJdbcClient jdbcClient, QueryRenderer renderer) {
        this.jdbcClient = Objects.requireNonNull(jdbcClient, "jdbcClient is required");
        this.renderer = Objects.requireNonNull(renderer, "renderer is required");
        this.db = new SimpleMortarDb();
    }

    @Override
    public Optional<Block> findById(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return jdbcClient.fetchOptional(
                BLOCK_ROW.read(renderer)
                    .findById(id.value())
                    .named("MortarBlockRepository.findById")
            )
            .map(row -> toBlock(row.id(), row.name(), row.active()));
    }

    @Override
    public List<Block> findAll() {
        return jdbcClient.fetch(
                BLOCK_ROW.read(renderer)
                    .findAll()
                    .named("MortarBlockRepository.findAll")
            )
            .stream()
            .map(row -> toBlock(row.id(), row.name(), row.active()))
            .toList();
    }

    @Override
    public Optional<Block> findActiveById(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return jdbcClient.fetch(findActiveByIdQuery(id), ActiveBlockRow.class)
            .stream()
            .findFirst()
            .map(row -> Block.register(row.id(), row.name(), true));
    }

    @Override
    public long countActive() {
        return jdbcClient.fetchOne(countActiveQuery());
    }

    @Override
    public boolean existsActive(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return jdbcClient.fetchOne(existsActiveQuery(id));
    }

    @Override
    public Optional<Block> save(Block block) {
        Objects.requireNonNull(block, "block is required");
        List<BlockMutationRow> rows = jdbcClient.fetch(saveMutation(block));
        if (rows.size() != 1) {
            throw new IllegalStateException("expected exactly one row from MortarBlockRepository.save");
        }
        BlockMutationRow row = rows.getFirst();
        return Optional.of(toBlock(row.id(), row.name(), row.active()));
    }

    @Override
    public int deactivate(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return jdbcClient.execute(deactivateMutation(id));
    }

    @Override
    public int delete(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return jdbcClient.execute(deleteMutation(id));
    }

    QuerySpec findActiveByIdQuery(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return db.from(BLOCK_ROW)
            .projectRecord(ActiveBlockRow.class, block -> block.id, block -> block.name)
            .where(block -> block.id.eq(id.value()))
            .where(block -> block.active.eq(true))
            .named("MortarBlockRepository.findActiveById")
            .build();
    }

    MortarBoundScalar<Long> countActiveQuery() {
        return db.from(BLOCK_ROW)
            .where(block -> block.active.eq(true))
            .count(renderer)
            .named("MortarBlockRepository.countActive");
    }

    MortarBoundScalar<Boolean> existsActiveQuery(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return db.from(BLOCK_ROW)
            .where(block -> block.id.eq(id.value()))
            .where(block -> block.active.eq(true))
            .exists(renderer)
            .named("MortarBlockRepository.existsActive");
    }

    MortarReturningMutation<BlockMutationRow> saveMutation(Block block) {
        Objects.requireNonNull(block, "block is required");
        return MortarReturningMutation.unnamed(
                new InsertSpec(
                    BLOCK_ROW.table,
                    List.of(
                        Assignment.of(BLOCK_ROW.id, block.id().value()),
                        Assignment.of(BLOCK_ROW.name, block.name().value()),
                        Assignment.of(BLOCK_ROW.active, block.active())
                    ),
                    List.of(BLOCK_ROW.id, BLOCK_ROW.name, BLOCK_ROW.active)
                ),
                renderer,
                BlockMutationRow.class
            )
            .named("MortarBlockRepository.save");
    }

    MortarBoundMutation deactivateMutation(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return MortarBoundMutation.unnamed(
                new UpdateSpec(
                    BLOCK_ROW.table,
                    List.of(Assignment.of(BLOCK_ROW.active, false)),
                    List.of(BLOCK_ROW.id.eq(id.value())),
                    List.of()
                ),
                renderer
            )
            .named("MortarBlockRepository.deactivate");
    }

    MortarBoundMutation deleteMutation(BlockId id) {
        Objects.requireNonNull(id, "id is required");
        return MortarBoundMutation.unnamed(
                new DeleteSpec(BLOCK_ROW.table, List.of(BLOCK_ROW.id.eq(id.value())), List.of()),
                renderer
            )
            .named("MortarBlockRepository.delete");
    }

    private static Block toBlock(Long id, String name, Boolean active) {
        Objects.requireNonNull(id, "id is required");
        Objects.requireNonNull(active, "active is required");
        return Block.register(id, name, active);
    }

    public record ActiveBlockRow(Long id, String name) {}

    public record BlockMutationRow(Long id, String name, Boolean active) {}
}
