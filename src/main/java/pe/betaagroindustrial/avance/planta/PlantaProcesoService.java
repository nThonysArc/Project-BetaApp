package pe.betaagroindustrial.avance.planta;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.maquina.MaquinaRepository;
import pe.betaagroindustrial.avance.planta.dto.PlantaRequest;
import pe.betaagroindustrial.avance.planta.dto.PlantaResponse;
import pe.betaagroindustrial.avance.security.AccesoActual;
import pe.betaagroindustrial.avance.sede.Sede;
import pe.betaagroindustrial.avance.sede.SedeRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class PlantaProcesoService {

    private final PlantaProcesoRepository plantaRepository;
    private final SedeRepository sedeRepository;
    private final MaquinaRepository maquinaRepository;

    @Transactional(readOnly = true)
    public List<PlantaResponse> listar(Long sedeId, boolean incluirInactivas) {
        AccesoActual.exigirSede(sedeId);
        Long principal = principalId(sedeId);
        return plantaRepository.findBySedeIdOrderByOrdenAscIdAsc(sedeId).stream()
                .filter(p -> incluirInactivas || p.isActiva())
                .map(p -> toResponse(p, principal))
                .toList();
    }

    @Transactional
    public PlantaResponse crear(PlantaRequest request) {
        Sede sede = sedeRepository.findById(request.sedeId())
                .orElseThrow(() -> ResourceNotFoundException.of("Sede", request.sedeId()));
        String nombre = limpiar(request.nombre());
        exigirNombreLibre(sede.getId(), nombre, null);
        boolean primera = principalId(sede.getId()) == null;
        LayoutAvance layout = request.layout() != null
                ? request.layout()
                : primera ? LayoutAvance.INGRESOS_STOCK : LayoutAvance.META_PROCESO;
        PlantaProceso planta = plantaRepository.save(PlantaProceso.builder()
                .sede(sede).nombre(nombre).orden(request.orden()).activa(true)
                .layout(layout).mensajePlantilla(limpiarMensaje(request.mensajePlantilla())).build());
        return toResponse(planta, principalId(sede.getId()));
    }

    @Transactional
    public PlantaResponse actualizar(Long id, PlantaRequest request) {
        PlantaProceso planta = buscarOFallar(id);
        Long sedeId = planta.getSede().getId();
        if (!sedeId.equals(request.sedeId())) {
            throw new BusinessRuleException("Una planta no se puede mover de sede. Regístrala en la otra sede.");
        }
        String nombre = limpiar(request.nombre());
        exigirNombreLibre(sedeId, nombre, id);
        planta.setNombre(nombre);
        planta.setOrden(request.orden());
        if (request.layout() != null) {
            planta.setLayout(request.layout());
        }
        planta.setMensajePlantilla(limpiarMensaje(request.mensajePlantilla()));
        plantaRepository.save(planta);
        return toResponse(planta, principalId(sedeId));
    }

    @Transactional
    public void desactivar(Long id) {
        PlantaProceso planta = buscarOFallar(id);
        Long sedeId = planta.getSede().getId();
        boolean hayOtra = plantaRepository.findBySedeIdOrderByOrdenAscIdAsc(sedeId).stream()
                .anyMatch(p -> p.isActiva() && !p.getId().equals(id));
        if (!hayOtra) {
            throw new BusinessRuleException("La sede necesita al menos una planta activa.");
        }
        if (maquinaRepository.existsByPlantaIdAndActivoTrueAndCampanaActivaTrue(id)) {
            throw new BusinessRuleException(
                    "La planta tiene módulos activos. Cámbialos de planta o desactívalos primero.");
        }
        planta.setActiva(false);
        plantaRepository.save(planta);
    }

    @Transactional
    public PlantaResponse reactivar(Long id) {
        PlantaProceso planta = buscarOFallar(id);
        planta.setActiva(true);
        plantaRepository.save(planta);
        return toResponse(planta, principalId(planta.getSede().getId()));
    }

    private Long principalId(Long sedeId) {
        return plantaRepository.findFirstBySedeIdAndActivaTrueOrderByOrdenAscIdAsc(sedeId)
                .map(PlantaProceso::getId).orElse(null);
    }

    /** Vacio = sin plantilla propia (se usa el mensaje por defecto). */
    private static String limpiarMensaje(String mensaje) {
        return mensaje == null || mensaje.isBlank() ? null : mensaje.strip();
    }

    private static String limpiar(String nombre) {
        return nombre.strip().replaceAll("\\s+", " ");
    }

    private void exigirNombreLibre(Long sedeId, String nombre, Long idPropio) {
        plantaRepository.findBySedeIdAndNombreIgnoreCase(sedeId, nombre)
                .filter(p -> !p.getId().equals(idPropio))
                .ifPresent(p -> {
                    throw new BusinessRuleException("Ya existe una planta con el nombre " + p.getNombre() + " en esta sede.");
                });
    }

    private PlantaProceso buscarOFallar(Long id) {
        return plantaRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Planta", id));
    }

    private static PlantaResponse toResponse(PlantaProceso p, Long principalId) {
        return new PlantaResponse(p.getId(), p.getSede().getId(), p.getNombre(), p.getOrden(), p.isActiva(),
                p.getId() != null && p.getId().equals(principalId), p.getLayout(), p.getMensajePlantilla());
    }
}
