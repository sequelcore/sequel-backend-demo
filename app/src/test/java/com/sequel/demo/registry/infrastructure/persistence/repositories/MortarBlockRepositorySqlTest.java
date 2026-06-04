package com.sequel.demo.registry.infrastructure.persistence.repositories;

import static com.sequel.demo.registry.infrastructure.persistence.entities.QBlockRow.BLOCK_ROW;
import static dev.mortar.testkit.MortarSqlAssertions.assertThatSql;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sequel.demo.registry.domain.entities.Block;
import com.sequel.demo.registry.domain.valueobjects.BlockId;
import com.sequel.demo.registry.infrastructure.persistence.entities.QBlockRow;
import dev.mortar.core.MortarBoundMutation;
import dev.mortar.core.MortarBoundQuery;
import dev.mortar.core.MortarBoundScalar;
import dev.mortar.core.MortarReturningMutation;
import dev.mortar.core.Parameter;
import dev.mortar.core.QuerySpec;
import dev.mortar.jdbc.MortarJdbcClient;
import dev.mortar.postgres.PostgresQueryRenderer;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

final class MortarBlockRepositorySqlTest {
    private final PostgresQueryRenderer renderer = new PostgresQueryRenderer();

    @Test
    void buildsTransparentSqlForGeneratedFindById() {
        MortarBoundQuery<QBlockRow.FindByIdRow> query = BLOCK_ROW.read(renderer)
            .findById(1L)
            .named("MortarBlockRepository.findById");

        assertThatSql(query)
            .hasSql("select b.id, b.name, b.active from sequel_blocks b where b.id = ?")
            .hasParameters(1L)
            .hasParameterTypes(Long.class)
            .hasTables(BLOCK_ROW.table)
            .hasColumns(BLOCK_ROW.id, BLOCK_ROW.name, BLOCK_ROW.active);
        assertThat(query.parameters()).containsExactly(Parameter.of(1L));
        assertThat(query.queryName()).contains("MortarBlockRepository.findById");
        assertThat(query.rowType()).isEqualTo(QBlockRow.FindByIdRow.class);
    }

    @Test
    void rejectsNullGeneratedFindByIdBeforeRenderingSql() {
        assertThatThrownBy(() -> BLOCK_ROW.read(renderer).findById(null))
            .isInstanceOf(NullPointerException.class)
            .hasMessage("id cannot be null");
    }

    @Test
    void buildsTransparentSqlForGeneratedFindAll() {
        MortarBoundQuery<QBlockRow.FindAllRow> query = BLOCK_ROW.read(renderer)
            .findAll()
            .named("MortarBlockRepository.findAll");

        assertThatSql(query)
            .hasSql("select b.id, b.name, b.active from sequel_blocks b")
            .hasParameterTypes();
    }

    @Test
    void buildsTransparentSqlForDslRead() {
        MortarBlockRepository repository = new MortarBlockRepository(mock(MortarJdbcClient.class), renderer);
        QuerySpec query = repository.findActiveByIdQuery(BlockId.of(1L));

        assertThatSql(renderer.render(query))
            .hasSql("select b.id, b.name from sequel_blocks b where b.id = ? and b.active = ?")
            .hasParameters(1L, true);
    }

    @Test
    void buildsTransparentSqlForScalarQueriesAndMutations() {
        MortarBlockRepository repository = new MortarBlockRepository(mock(MortarJdbcClient.class), renderer);

        assertThatSql(repository.countActiveQuery())
            .hasName("MortarBlockRepository.countActive")
            .hasSql("select count(*) from sequel_blocks b where b.active = ?")
            .hasParameters(true)
            .hasParameterTypes(Boolean.class);
        assertThatSql(repository.existsActiveQuery(BlockId.of(1L)))
            .hasName("MortarBlockRepository.existsActive")
            .hasSql("select exists (select 1 from sequel_blocks b where b.id = ? and b.active = ?)")
            .hasParameters(1L, true)
            .hasParameterTypes(Long.class, Boolean.class);
        assertThatSql(repository.deactivateMutation(BlockId.of(1L)))
            .hasName("MortarBlockRepository.deactivate")
            .hasSql("update sequel_blocks set active = ? where id = ?")
            .hasParameters(false, 1L)
            .hasParameterTypes(Boolean.class, Long.class);
        assertThatSql(repository.deleteMutation(BlockId.of(1L)))
            .hasName("MortarBlockRepository.delete")
            .hasSql("delete from sequel_blocks where id = ?")
            .hasParameters(1L)
            .hasParameterTypes(Long.class);
    }

    @Test
    void buildsTransparentSqlForReturningMutation() {
        MortarBlockRepository repository = new MortarBlockRepository(mock(MortarJdbcClient.class), renderer);

        assertThatSql(repository.saveMutation(Block.register(3L, "Anvil", true)))
            .hasName("MortarBlockRepository.save")
            .hasSql("insert into sequel_blocks (id, name, active) values (?, ?, ?) returning id, name, active")
            .hasParameters(3L, "Anvil", true)
            .hasParameterTypes(Long.class, String.class, Boolean.class);
    }

    @Test
    void executesRepositoryMethodsThroughMortarJdbcClient() {
        MortarJdbcClient jdbcClient = mock(MortarJdbcClient.class);
        when(jdbcClient.fetchOptional(anyFindByIdQuery()))
            .thenReturn(Optional.of(new QBlockRow.FindByIdRow(1L, "Mortar", true)));
        when(jdbcClient.fetch(anyFindAllQuery()))
            .thenReturn(List.of(new QBlockRow.FindAllRow(1L, "Mortar", true)));
        when(jdbcClient.fetch(any(QuerySpec.class), eq(MortarBlockRepository.ActiveBlockRow.class)))
            .thenReturn(List.of(new MortarBlockRepository.ActiveBlockRow(1L, "Mortar")));
        when(jdbcClient.fetchOne(anyScalar()))
            .thenAnswer(invocation -> {
                MortarBoundScalar<?> scalar = invocation.getArgument(0);
                if (scalar.scalarType().equals(Long.class)) {
                    return 1L;
                }
                return true;
            });
        when(jdbcClient.fetch(anyReturningBlockMutation()))
            .thenReturn(List.of(new MortarBlockRepository.BlockMutationRow(3L, "Anvil", true)));
        when(jdbcClient.execute(anyBoundMutation())).thenReturn(1);
        MortarBlockRepository repository = new MortarBlockRepository(jdbcClient, renderer);

        assertThat(repository.findById(BlockId.of(1L))).contains(Block.register(1L, "Mortar", true));
        assertThat(repository.findAll()).containsExactly(Block.register(1L, "Mortar", true));
        assertThat(repository.findActiveById(BlockId.of(1L))).contains(Block.register(1L, "Mortar", true));
        assertThat(repository.countActive()).isEqualTo(1L);
        assertThat(repository.existsActive(BlockId.of(1L))).isTrue();
        assertThat(repository.save(Block.register(3L, "Anvil", true))).contains(Block.register(3L, "Anvil", true));
        assertThat(repository.deactivate(BlockId.of(1L))).isEqualTo(1);
        assertThat(repository.delete(BlockId.of(1L))).isEqualTo(1);
        verify(jdbcClient).fetchOptional(anyFindByIdQuery());
        verify(jdbcClient).fetch(anyFindAllQuery());
        verify(jdbcClient, times(2)).fetchOne(anyScalar());
        verify(jdbcClient).fetch(anyReturningBlockMutation());
        verify(jdbcClient, times(2)).execute(anyBoundMutation());
    }

    @Test
    void findActiveByIdKeepsRepositoryQueryName() {
        MortarJdbcClient jdbcClient = mock(MortarJdbcClient.class);
        when(jdbcClient.fetch(any(QuerySpec.class), eq(MortarBlockRepository.ActiveBlockRow.class)))
            .thenReturn(List.of(new MortarBlockRepository.ActiveBlockRow(1L, "Mortar")));
        MortarBlockRepository repository = new MortarBlockRepository(jdbcClient, renderer);

        repository.findActiveById(BlockId.of(1L));

        ArgumentCaptor<QuerySpec> captor = ArgumentCaptor.forClass(QuerySpec.class);
        verify(jdbcClient).fetch(captor.capture(), eq(MortarBlockRepository.ActiveBlockRow.class));
        assertThat(captor.getValue().name()).contains("MortarBlockRepository.findActiveById");
    }

    @Test
    void saveFailsFastWhenReturningMutationDoesNotReturnExactlyOneRow() {
        MortarJdbcClient jdbcClient = mock(MortarJdbcClient.class);
        MortarBlockRepository repository = new MortarBlockRepository(jdbcClient, renderer);

        when(jdbcClient.fetch(anyReturningBlockMutation())).thenReturn(List.of());
        assertThatThrownBy(() -> repository.save(Block.register(3L, "Anvil", true)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("expected exactly one row from MortarBlockRepository.save");

        when(jdbcClient.fetch(anyReturningBlockMutation()))
            .thenReturn(List.of(
                new MortarBlockRepository.BlockMutationRow(3L, "Anvil", true),
                new MortarBlockRepository.BlockMutationRow(4L, "Arete", true)
            ));
        assertThatThrownBy(() -> repository.save(Block.register(3L, "Anvil", true)))
            .isInstanceOf(IllegalStateException.class)
            .hasMessage("expected exactly one row from MortarBlockRepository.save");
    }

    @SuppressWarnings("unchecked")
    private MortarBoundQuery<QBlockRow.FindByIdRow> anyFindByIdQuery() {
        return any(MortarBoundQuery.class);
    }

    @SuppressWarnings("unchecked")
    private MortarBoundQuery<QBlockRow.FindAllRow> anyFindAllQuery() {
        return any(MortarBoundQuery.class);
    }

    private MortarBoundMutation anyBoundMutation() {
        return any(MortarBoundMutation.class);
    }

    private <T> MortarBoundScalar<T> anyScalar() {
        return any();
    }

    @SuppressWarnings("unchecked")
    private MortarReturningMutation<MortarBlockRepository.BlockMutationRow> anyReturningBlockMutation() {
        return any(MortarReturningMutation.class);
    }
}
