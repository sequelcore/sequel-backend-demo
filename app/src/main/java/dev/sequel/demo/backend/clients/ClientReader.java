package dev.sequel.demo.backend.clients;

import java.util.List;
import java.util.Optional;

public interface ClientReader {
    Optional<ClientSummary> findById(long id);

    List<ClientSummary> findAll();

    Optional<ClientSummary> findActiveById(long id);

    long countActive();

    boolean existsActive(long id);
}
