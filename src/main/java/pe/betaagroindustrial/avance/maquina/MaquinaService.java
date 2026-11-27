package pe.betaagroindustrial.avance.maquina;

import pe.betaagroindustrial.avance.planta.PlantaProceso;
import pe.betaagroindustrial.avance.planta.PlantaProcesoRepository;
import pe.betaagroindustrial.avance.security.AccesoActual;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.campana.Campana;
import pe.betaagroindustrial.avance.campana.CampanaRepository;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.maquina.dto.MaquinaRequest;
import pe.betaagroindustrial.avance.maquina.dto.MaquinaResponse;
import pe.betaagroindustrial.avance.usuario.Usuario;
import pe.betaagroindustrial.avance.usuario.UsuarioRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MaquinaService {

    private final MaquinaRepository maquinaRepository;
    private final CampanaRepository campanaRepository;
    private final UsuarioRepository usuarioRepository;
    private final PlantaProcesoRepository plantaRepository;

    /**
     * Por defecto solo trae maquinas activas. incluirInactivas=true trae
     * el historial completo (por ejemplo, para poder reactivar una
     * maquina retirada por error).
     */
    @Transactional(readOnly = true)
    public List<MaquinaResponse> listarPorCampana(Long campanaId, boolean incluirInactivas) {
        exigirAccesoACampana(campanaId);
        List<Maquina> maquinas = incluirInactivas
                ? maquinaRepository.findByCampanaIdOrderByOrdenAsc(campanaId)
                : maquinaRepository.findByCampanaIdAndActivoTrueOrderByOrdenAsc(campanaId);
        return maquinas.stream().map(this::toResponse).toList();
    }

    @Transactional(readOnly = true)
    public MaquinaResponse obtenerPorId(Long id) {
        return toResponse(buscarOFallar(id));
    }

    @Transactional
    public MaquinaResponse crear(MaquinaRequest request) {
        Campana campana = exigirAccesoACampana(request.campanaId());

        Usuario supervisor = resolverSupervisor(request.supervisorId(), campana, null);

        Maquina maquina = Maquina.builder()
                .campana(campana)
                .nombre(request.nombre())
                .supervisor(supervisor)
                .planta(resolverPlanta(request.plantaId(), campana, null))
                .orden(request.orden() != null ? request.orden() : 0)
                .activo(true)
                .build();

        return toResponse(maquinaRepository.save(maquina));
    }

    @Transactional
    public MaquinaResponse actualizar(Long id, MaquinaRequest request) {
        Maquina maquina = buscarOFallar(id);

        if (!maquina.getCampana().getId().equals(request.campanaId())) {
            throw new BusinessRuleException(
                    "Una máquina no se puede mover de campaña. Regístrala en la otra campaña.");
        }

        maquina.setNombre(request.nombre());
        maquina.setSupervisor(
                resolverSupervisor(request.supervisorId(), maquina.getCampana(), maquina.getSupervisor()));
        maquina.setOrden(request.orden() != null ? request.orden() : maquina.getOrden());
        maquina.setPlanta(resolverPlanta(request.plantaId(), maquina.getCampana(), maquina.getPlanta()));

        return toResponse(maquinaRepository.save(maquina));
    }

    @Transactional
    public void desactivar(Long id) {
        Maquina maquina = buscarOFallar(id);
        maquina.setActivo(false);
        maquinaRepository.save(maquina);
    }

    @Transactional
    public MaquinaResponse reactivar(Long id) {
        Maquina maquina = buscarOFallar(id);
        maquina.setActivo(true);
        return toResponse(maquinaRepository.save(maquina));
    }

    /** Un supervisor nuevo debe trabajar en la sede de la campana; el que ya estaba se conserva. */
    private Usuario resolverSupervisor(Long supervisorId, Campana campana, Usuario actual) {
        if (supervisorId == null) {
            return null;
        }
        if (actual != null && actual.getId().equals(supervisorId)) {
            return actual;
        }
        Usuario supervisor = usuarioRepository.findById(supervisorId)
                .orElseThrow(() -> ResourceNotFoundException.of("Usuario (supervisor)", supervisorId));
        if (!supervisor.puedeAccederSede(campana.getSede().getId())) {
            throw new BusinessRuleException("El supervisor " + supervisor.getNombreCompleto()
                    + " no está asignado a la sede " + campana.getSede().getNombre() + ".");
        }
        return supervisor;
    }

    /** La planta debe ser de la sede de la campana y estar activa; la que ya tenia se conserva. */
    private PlantaProceso resolverPlanta(Long plantaId, Campana campana, PlantaProceso actual) {
        Long sedeId = campana.getSede().getId();
        if (actual != null && (plantaId == null || actual.getId().equals(plantaId))) {
            return actual;
        }
        if (plantaId == null) {
            return plantaRepository.findFirstBySedeIdAndActivaTrueOrderByOrdenAscIdAsc(sedeId)
                    .orElseThrow(() -> new BusinessRuleException(
                            "La sede " + campana.getSede().getNombre() + " no tiene plantas activas."));
        }
        PlantaProceso planta = plantaRepository.findById(plantaId)
                .orElseThrow(() -> ResourceNotFoundException.of("Planta", plantaId));
        if (!planta.getSede().getId().equals(sedeId) || !planta.isActiva()) {
            throw new BusinessRuleException("La planta " + planta.getNombre()
                    + " no está disponible en la sede " + campana.getSede().getNombre() + ".");
        }
        return planta;
    }

    private Campana exigirAccesoACampana(Long campanaId) {
        Campana campana = campanaRepository.findById(campanaId)
                .orElseThrow(() -> ResourceNotFoundException.of("Campaña", campanaId));
        AccesoActual.exigirSede(campana.getSede().getId());
        return campana;
    }

    private Maquina buscarOFallar(Long id) {
        Maquina maquina = maquinaRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Máquina", id));
        AccesoActual.exigirSede(maquina.getCampana().getSede().getId());
        return maquina;
    }

    private MaquinaResponse toResponse(Maquina maquina) {
        PlantaProceso planta = maquina.getPlanta();
        Long principalId = plantaRepository
                .findFirstBySedeIdAndActivaTrueOrderByOrdenAscIdAsc(planta.getSede().getId())
                .map(PlantaProceso::getId).orElse(null);
        return new MaquinaResponse(
                maquina.getId(),
                maquina.getCampana().getId(),
                maquina.getNombre(),
                maquina.getSupervisor() != null ? maquina.getSupervisor().getId() : null,
                maquina.getSupervisor() != null ? maquina.getSupervisor().getNombreCompleto() : null,
                maquina.getOrden(),
                maquina.isActivo(),
                planta.getId(),
                planta.getNombre(),
                planta.getOrden(),
                planta.getId().equals(principalId)
        );
    }
}
