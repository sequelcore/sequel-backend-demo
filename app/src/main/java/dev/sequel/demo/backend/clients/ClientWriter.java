package dev.sequel.demo.backend.clients;

import java.util.Optional;

public interface ClientWriter {
    Optional<ClientSummary> create(long id, String name, boolean active);

    int deactivate(long id);

    int delete(long id);
}
