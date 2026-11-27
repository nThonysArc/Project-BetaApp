package pe.betaagroindustrial.avance.planta;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import pe.betaagroindustrial.avance.planta.dto.PlantaRequest;
import pe.betaagroindustrial.avance.planta.dto.PlantaResponse;

import java.util.List;

/** Plantas de proceso de una sede. Listar: usuarios con acceso a la sede. Administrar: solo el super admin. */
@RestController
@RequestMapping("/api/plantas")
@RequiredArgsConstructor
public class PlantaProcesoController {

    private final PlantaProcesoService plantaService;

    @GetMapping
    public ResponseEntity<List<PlantaResponse>> listar(
            @RequestParam Long sedeId,
            @RequestParam(defaultValue = "false") boolean incluirInactivas) {
        return ResponseEntity.ok(plantaService.listar(sedeId, incluirInactivas));
    }

    @PostMapping
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<PlantaResponse> crear(@Valid @RequestBody PlantaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(plantaService.crear(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<PlantaResponse> actualizar(@PathVariable Long id, @Valid @RequestBody PlantaRequest request) {
        return ResponseEntity.ok(plantaService.actualizar(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<Void> desactivar(@PathVariable Long id) {
        plantaService.desactivar(id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/reactivar")
    @PreAuthorize("hasRole('SUPER_ADMIN')")
    public ResponseEntity<PlantaResponse> reactivar(@PathVariable Long id) {
        return ResponseEntity.ok(plantaService.reactivar(id));
    }
}
