package com.sequel.demo.registry.presentation;

import com.sequel.demo.registry.application.dto.BlockResponse;
import com.sequel.demo.registry.application.dto.CreateBlockCommand;
import com.sequel.demo.registry.application.services.BlockService;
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
@RequestMapping("/api/v1/blocks")
public class BlockController {
    private final BlockService service;

    public BlockController(BlockService service) {
        this.service = service;
    }

    @GetMapping
    List<BlockResponse> findAll() {
        return service.findAll();
    }

    @GetMapping("/{id}")
    ResponseEntity<BlockResponse> findById(@PathVariable long id) {
        return service.findById(id)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/{id}/active")
    ResponseEntity<BlockResponse> findActiveById(@PathVariable long id) {
        return service.findActiveById(id)
            .map(ResponseEntity::ok)
            .orElseGet(() -> ResponseEntity.notFound().build());
    }

    @GetMapping("/active/count")
    long countActive() {
        return service.countActive();
    }

    @GetMapping("/{id}/active/exists")
    boolean existsActive(@PathVariable long id) {
        return service.existsActive(id);
    }

    @PostMapping
    ResponseEntity<BlockResponse> create(@RequestBody BlockRequest request) {
        CreateBlockCommand command = new CreateBlockCommand(
            requiredId(request),
            requiredName(request),
            requiredActive(request)
        );
        BlockResponse created = service.create(command)
            .orElseThrow(() -> new ResponseStatusException(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "create did not return a block"
            ));

        return ResponseEntity.created(URI.create("/api/v1/blocks/" + created.id()))
            .body(created);
    }

    @PatchMapping("/{id}/deactivate")
    ResponseEntity<Void> deactivate(@PathVariable long id) {
        if (!service.deactivate(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    ResponseEntity<Void> delete(@PathVariable long id) {
        if (!service.delete(id)) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.noContent().build();
    }

    private static long requiredId(BlockRequest request) {
        if (request == null || request.id() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id is required");
        }
        return request.id();
    }

    private static String requiredName(BlockRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "name is required");
        }
        return request.name().trim();
    }

    private static boolean requiredActive(BlockRequest request) {
        if (request == null || request.active() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "active is required");
        }
        return request.active();
    }
}
