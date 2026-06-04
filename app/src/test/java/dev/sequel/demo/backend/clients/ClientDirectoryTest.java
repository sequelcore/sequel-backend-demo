package dev.sequel.demo.backend.clients;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class ClientDirectoryTest {
    @Test
    void delegatesToClientPortsWithoutPersistenceTypes() {
        RecordingClientGateway gateway = new RecordingClientGateway();
        ClientDirectory directory = new ClientDirectory(gateway, gateway);

        assertThat(directory.findById(7L)).contains(new ClientSummary(7L, "Ada"));
        assertThat(directory.findAll()).containsExactly(new ClientSummary(7L, "Ada"));
        assertThat(directory.findActiveById(7L)).contains(new ClientSummary(7L, "Ada"));
        assertThat(directory.countActive()).isEqualTo(1L);
        assertThat(directory.existsActive(7L)).isTrue();
        assertThat(directory.create(9L, "Lin", true)).contains(new ClientSummary(9L, "Lin"));
        assertThat(directory.deactivate(7L)).isEqualTo(1);
        assertThat(directory.delete(7L)).isEqualTo(1);
        assertThat(gateway.lastCreated()).contains(new ClientSummary(9L, "Lin"));
    }

    private static final class RecordingClientGateway implements ClientReader, ClientWriter {
        private ClientSummary lastCreated;

        @Override
        public Optional<ClientSummary> findById(long id) {
            return Optional.of(new ClientSummary(id, "Ada"));
        }

        @Override
        public List<ClientSummary> findAll() {
            return List.of(new ClientSummary(7L, "Ada"));
        }

        @Override
        public Optional<ClientSummary> findActiveById(long id) {
            return Optional.of(new ClientSummary(id, "Ada"));
        }

        @Override
        public long countActive() {
            return 1L;
        }

        @Override
        public boolean existsActive(long id) {
            return id == 7L;
        }

        @Override
        public Optional<ClientSummary> create(long id, String name, boolean active) {
            lastCreated = new ClientSummary(id, name);
            return Optional.of(lastCreated);
        }

        @Override
        public int deactivate(long id) {
            return 1;
        }

        @Override
        public int delete(long id) {
            return 1;
        }

        Optional<ClientSummary> lastCreated() {
            return Optional.ofNullable(lastCreated);
        }
    }
}
