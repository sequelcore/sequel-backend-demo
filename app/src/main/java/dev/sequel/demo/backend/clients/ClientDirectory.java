package dev.sequel.demo.backend.clients;

import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;

@Service
public final class ClientDirectory {
    private final ClientReader reader;
    private final ClientWriter writer;

    public ClientDirectory(ClientReader reader, ClientWriter writer) {
        this.reader = reader;
        this.writer = writer;
    }

    public Optional<ClientSummary> findById(long id) {
        return reader.findById(id);
    }

    public List<ClientSummary> findAll() {
        return reader.findAll();
    }

    public Optional<ClientSummary> findActiveById(long id) {
        return reader.findActiveById(id);
    }

    public long countActive() {
        return reader.countActive();
    }

    public boolean existsActive(long id) {
        return reader.existsActive(id);
    }

    public Optional<ClientSummary> create(long id, String name, boolean active) {
        return writer.create(id, name, active);
    }

    public int deactivate(long id) {
        return writer.deactivate(id);
    }

    public int delete(long id) {
        return writer.delete(id);
    }
}
