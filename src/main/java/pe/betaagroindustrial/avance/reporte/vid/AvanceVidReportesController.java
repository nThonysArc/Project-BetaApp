package pe.betaagroindustrial.avance.reporte.vid;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Los avances que se generan hoy (uno por planta que trabajo): la pantalla de compartir muestra una imagen y un
 * mensaje por cada uno. Lista vacia si el producto no usa la plantilla VID.
 */
@RestController
@RequestMapping("/api/procesos/{procesoDiarioId}/reportes-vid")
@RequiredArgsConstructor
public class AvanceVidReportesController {

    private final AvanceVidService avanceVidService;

    @PreAuthorize("hasAuthority('PERM_REPORTE_VER')")
    @GetMapping
    public ResponseEntity<List<AvanceVidService.ReportePlantaInfo>> listar(@PathVariable Long procesoDiarioId) {
        return ResponseEntity.ok(avanceVidService.reportes(procesoDiarioId));
    }
}
