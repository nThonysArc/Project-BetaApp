package pe.betaagroindustrial.avance.observacion;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import pe.betaagroindustrial.avance.observacion.dto.ObservacionRapidaRequest;
import pe.betaagroindustrial.avance.observacion.dto.ObservacionRapidaResponse;

import java.util.List;

/** Leerlas: cualquier usuario con sesion (las usa el formulario de corte). Administrarlas: con permiso. */
@RestController
@RequestMapping("/api/observaciones-rapidas")
@RequiredArgsConstructor
public class ObservacionRapidaController {

    private final ObservacionRapidaService service;

    @GetMapping
    public ResponseEntity<List<ObservacionRapidaResponse>> listar(@RequestParam Long productoId) {
        return ResponseEntity.ok(service.listar(productoId));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_OBSERVACIONES_ADMINISTRAR')")
    public ResponseEntity<ObservacionRapidaResponse> crear(@Valid @RequestBody ObservacionRapidaRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.crear(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_OBSERVACIONES_ADMINISTRAR')")
    public ResponseEntity<ObservacionRapidaResponse> actualizar(
            @PathVariable Long id, @Valid @RequestBody ObservacionRapidaRequest request) {
        return ResponseEntity.ok(service.actualizar(id, request));
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_OBSERVACIONES_ADMINISTRAR')")
    public ResponseEntity<Void> eliminar(@PathVariable Long id) {
        service.eliminar(id);
        return ResponseEntity.noContent().build();
    }
}
