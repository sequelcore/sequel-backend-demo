package dev.sequel.demo.backend.clients.http;

import dev.sequel.demo.backend.clients.ClientDirectory;
import dev.sequel.demo.backend.clients.ClientSummary;
import java.net.URI;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/clients")
public class ClientController {
    private final ClientDirectory directory;

    public ClientController(ClientDirectory directory) {
        this.directory = directory;
    }

    @GetMapping
    List<ClientSummary> findAll() {
        return directory.findAll();
    }

    @GetMapping("/{id}")
    ResponseEntity<ClientSummary> findById(@PathVariable long id) {
        return directory.findById(id)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/active")
    ResponseEntity<ClientSummary> findActiveById(@PathVariable long id) {
        return directory.findActiveById(id)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/active/count")
    long countActive() {
        return directory.countActive();
    }

    @GetMapping("/{id}/active/exists")
    boolean existsActive(@PathVariable long id) {
        return directory.existsActive(id);
    }

    @PostMapping
    ResponseEntity<ClientSummary> create(@RequestBody ClientRequest request) {
        long id = requiredId(request);
        ClientSummary created = directory.create(id, requiredName(request), requiredActive(request))
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "create did not return a client"
            ));

        return ResponseEntity.created(URI.create("/api/clients/" + created.id()))
            .body(created);
    }

    @PatchMapping("/{id}/deactivate")
    ResponseEntity<Void> deactivate(@PathVariable long id) {
        if (directory.deactivate(id) == 0) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable long id) {
        if (directory.delete(id) == 0) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    private static long requiredId(ClientRequest request) {
        if (request == null || request.id() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id is required");
        }
        return request.id();
    }

    private static String requiredName(ClientRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is required");
        }
        return request.name().trim();
    }

    private static boolean requiredActive(ClientRequest request) {
        if (request.active() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "active is required");
        }
        return request.active();
    }
}
