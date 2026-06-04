package dev.sequel.demo.backend.clients.postgres;

import static dev.sequel.demo.backend.clients.postgres.QClient.CLIENT;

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
import dev.sequel.demo.backend.clients.ClientReader;
import dev.sequel.demo.backend.clients.ClientSummary;
import dev.sequel.demo.backend.clients.ClientWriter;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Repository;

@Repository
public class PostgresClientRepository implements ClientReader, ClientWriter {
    private final MortarJdbcClient jdbcClient;
    private final QueryRenderer renderer;
    private final MortarDb db;

    public PostgresClientRepository(MortarJdbcClient jdbcClient, QueryRenderer renderer) {
        this.jdbcClient = jdbcClient;
        this.renderer = renderer;
        this.db = new SimpleMortarDb();
    }

    @Override
    public Optional<ClientSummary> findById(long id) {
        return jdbcClient.fetchOptional(
                CLIENT.read(renderer)
                    .findById(id)
                    .named("PostgresClientRepository.findById")
            )
            .map(row -> new ClientSummary(row.id(), row.name()));
    }

    @Override
    public List<ClientSummary> findAll() {
        return jdbcClient.fetch(
                CLIENT.read(renderer)
                    .findAll()
                    .named("PostgresClientRepository.findAll")
            )
            .stream()
            .map(row -> new ClientSummary(row.id(), row.name()))
            .toList();
    }

    @Override
    public Optional<ClientSummary> findActiveById(long id) {
        return jdbcClient.fetch(findActiveByIdQuery(id), ClientSummary.class)
            .stream()
            .findFirst();
    }

    @Override
    public long countActive() {
        return jdbcClient.fetchOne(countActiveQuery());
    }

    @Override
    public boolean existsActive(long id) {
        return jdbcClient.fetchOne(existsActiveQuery(id));
    }

    @Override
    public Optional<ClientSummary> create(long id, String name, boolean active) {
        List<ClientSummary> rows = jdbcClient.fetch(createMutation(id, name, active));
        if (rows.size() != 1) {
            throw new IllegalStateException("expected exactly one row from PostgresClientRepository.create");
        }
        return Optional.of(rows.getFirst());
    }

    @Override
    public int deactivate(long id) {
        return jdbcClient.execute(deactivateMutation(id));
    }

    @Override
    public int delete(long id) {
        return jdbcClient.execute(deleteMutation(id));
    }

    QuerySpec findActiveByIdQuery(long id) {
        return db.from(CLIENT)
            .projectRecord(ClientSummary.class, client -> client.id, client -> client.name)
            .where(client -> client.id.eq(id))
            .where(client -> client.active.eq(true))
            .named("PostgresClientRepository.findActiveById")
            .build();
    }

    MortarBoundScalar<Long> countActiveQuery() {
        return db.from(CLIENT)
            .where(client -> client.active.eq(true))
            .count(renderer)
            .named("PostgresClientRepository.countActive");
    }

    MortarBoundScalar<Boolean> existsActiveQuery(long id) {
        return db.from(CLIENT)
            .where(client -> client.id.eq(id))
            .where(client -> client.active.eq(true))
            .exists(renderer)
            .named("PostgresClientRepository.existsActive");
    }

    MortarReturningMutation<ClientSummary> createMutation(long id, String name, boolean active) {
        return MortarReturningMutation.unnamed(
                new InsertSpec(
                    CLIENT.table,
                    List.of(
                        Assignment.of(CLIENT.id, id),
                        Assignment.of(CLIENT.name, name),
                        Assignment.of(CLIENT.active, active)
                    ),
                    List.of(CLIENT.id, CLIENT.name)
                ),
                renderer,
                ClientSummary.class
            )
            .named("PostgresClientRepository.create");
    }

    MortarBoundMutation deactivateMutation(long id) {
        return MortarBoundMutation.unnamed(
                new UpdateSpec(
                    CLIENT.table,
                    List.of(Assignment.of(CLIENT.active, false)),
                    List.of(CLIENT.id.eq(id)),
                    List.of()
                ),
                renderer
            )
            .named("PostgresClientRepository.deactivate");
    }

    MortarBoundMutation deleteMutation(long id) {
        return MortarBoundMutation.unnamed(
                new DeleteSpec(CLIENT.table, List.of(CLIENT.id.eq(id)), List.of()),
                renderer
            )
            .named("PostgresClientRepository.delete");
    }
}
