package pe.betaagroindustrial.avance.sede;

import pe.betaagroindustrial.avance.planta.PlantaProceso;
import pe.betaagroindustrial.avance.planta.PlantaProcesoRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.campana.CampanaRepository;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.sede.dto.SedeRequest;
import pe.betaagroindustrial.avance.sede.dto.SedeResponse;
import pe.betaagroindustrial.avance.security.AccesoActual;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SedeService {

    private final SedeRepository sedeRepository;
    private final CampanaRepository campanaRepository;
    private final PlantaProcesoRepository plantaRepository;

    /** Solo las sedes a las que el usuario tiene acceso. */
    @Transactional(readOnly = true)
    public List<SedeResponse> listar(boolean incluirInactivas) {
        List<Sede> sedes = incluirInactivas
                ? sedeRepository.findAllByOrderByNombreAsc()
                : sedeRepository.findByActivaTrueOrderByNombreAsc();
        return sedes.stream()
                .filter(s -> AccesoActual.puedeSede(s.getId()))
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public SedeResponse crear(SedeRequest request) {
        String nombre = limpiar(request.nombre());
        exigirNombreLibre(nombre, null);
        Sede sede = sedeRepository.save(Sede.builder().nombre(nombre).activa(true).build());
        // Toda sede nace con una planta, para que sus modulos siempre tengan donde registrarse.
        plantaRepository.save(PlantaProceso.builder()
                .sede(sede).nombre(PlantaProceso.NOMBRE_INICIAL).orden((short) 1).activa(true).build());
        return toResponse(sede);
    }

    @Transactional
    public SedeResponse actualizar(Long id, SedeRequest request) {
        Sede sede = buscarOFallar(id);
        String nombre = limpiar(request.nombre());
        exigirNombreLibre(nombre, id);
        sede.setNombre(nombre);
        return toResponse(sedeRepository.save(sede));
    }

    @Transactional
    public void desactivar(Long id) {
        Sede sede = buscarOFallar(id);
        if (campanaRepository.existsBySedeIdAndActivaTrue(id)) {
            throw new BusinessRuleException(
                    "La sede tiene campañas activas. Desactívalas antes de desactivar la sede.");
        }
        sede.setActiva(false);
        sedeRepository.save(sede);
    }

    @Transactional
    public SedeResponse reactivar(Long id) {
        Sede sede = buscarOFallar(id);
        sede.setActiva(true);
        return toResponse(sedeRepository.save(sede));
    }

    private static String limpiar(String nombre) {
        return nombre.strip().replaceAll("\\s+", " ");
    }

    private void exigirNombreLibre(String nombre, Long idPropio) {
        sedeRepository.findByNombreIgnoreCase(nombre)
                .filter(s -> !s.getId().equals(idPropio))
                .ifPresent(s -> {
                    throw new BusinessRuleException("Ya existe una sede con el nombre " + s.getNombre() + ".");
                });
    }

    private Sede buscarOFallar(Long id) {
        return sedeRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Sede", id));
    }

    private SedeResponse toResponse(Sede s) {
        return new SedeResponse(s.getId(), s.getNombre(), s.isActiva());
    }
}
