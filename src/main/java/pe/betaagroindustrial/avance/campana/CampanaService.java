package pe.betaagroindustrial.avance.campana;

import pe.betaagroindustrial.avance.proceso.ProcesoDiarioRepository;
import pe.betaagroindustrial.avance.sede.Sede;
import pe.betaagroindustrial.avance.sede.SedeResolver;
import pe.betaagroindustrial.avance.security.AccesoActual;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.campana.dto.CampanaRequest;
import pe.betaagroindustrial.avance.campana.dto.CampanaResponse;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.producto.Producto;
import pe.betaagroindustrial.avance.producto.ProductoRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class CampanaService {

    private final CampanaRepository campanaRepository;
    private final ProductoRepository productoRepository;
    private final ProcesoDiarioRepository procesoDiarioRepository;
    private final SedeResolver sedeResolver;

    /**
     * Por defecto solo trae campanas activas (comportamiento consistente
     * con Maquina). incluirInactivas=true trae el historial completo,
     * para auditoria o para poder reactivar una campana anterior.
     */
    @Transactional(readOnly = true)
    public List<CampanaResponse> listar(boolean incluirInactivas) {
        List<Campana> campanas = incluirInactivas
                ? campanaRepository.findAll()
                : campanaRepository.findByActivaTrue();
        return campanas.stream()
                .filter(c -> AccesoActual.puedeSede(c.getSede().getId()))
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public CampanaResponse obtenerPorId(Long id) {
        return toResponse(buscarOFallar(id));
    }

    @Transactional
    public CampanaResponse crear(CampanaRequest request) {
        Producto producto = productoRepository.findById(request.productoId())
                .orElseThrow(() -> ResourceNotFoundException.of("Producto", request.productoId()));

        if (request.fechaFin() != null && request.fechaFin().isBefore(request.fechaInicio())) {
            throw new BusinessRuleException("La fecha fin no puede ser anterior a la fecha inicio");
        }

        Sede sede = sedeResolver.resolver(request.sedeId());
        desactivarActivaExistente(producto.getId(), sede.getId(), null);

        Campana campana = Campana.builder()
                .producto(producto)
                .sede(sede)
                .nombre(request.nombre())
                .anio(request.anio())
                .fechaInicio(request.fechaInicio())
                .fechaFin(request.fechaFin())
                .activa(true)
                .build();

        return toResponse(campanaRepository.save(campana));
    }

    @Transactional
    public CampanaResponse actualizar(Long id, CampanaRequest request) {
        Campana campana = buscarOFallar(id);

        // Todo se valida ANTES de modificar la entidad: una consulta con cambios pendientes los
        // enviaria a la base y el indice unico responderia antes que este mensaje.
        Sede destino = campana.getSede();
        if (request.sedeId() != null && !request.sedeId().equals(destino.getId())) {
            // Cambiar de sede moveria el historial de una planta a otra.
            if (procesoDiarioRepository.existsByCampanaId(id)) {
                throw new BusinessRuleException(
                        "No se puede cambiar la sede de una campaña que ya tiene procesos. Crea una campaña nueva.");
            }
            destino = sedeResolver.resolver(request.sedeId());
        }
        if (campana.isActiva() && campanaRepository
                .findByProductoIdAndSedeIdAndActivaTrue(request.productoId(), destino.getId())
                .filter(otra -> !otra.getId().equals(id))
                .isPresent()) {
            throw new BusinessRuleException("Ya hay una campaña activa de ese producto en esa sede.");
        }

        if (!campana.getProducto().getId().equals(request.productoId())) {
            Producto producto = productoRepository.findById(request.productoId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Producto", request.productoId()));
            campana.setProducto(producto);
        }

        campana.setSede(destino);
        campana.setNombre(request.nombre());
        campana.setAnio(request.anio());
        campana.setFechaInicio(request.fechaInicio());
        campana.setFechaFin(request.fechaFin());

        return toResponse(campanaRepository.save(campana));
    }

    @Transactional
    public void desactivar(Long id) {
        Campana campana = buscarOFallar(id);
        campana.setActiva(false);
        campanaRepository.save(campana);
    }

    /**
     * Reactiva una campana previamente desactivada. Respeta la regla de
     * "1 campana activa por producto y sede": si ya existe otra activa para el
     * mismo producto y sede, la desactiva primero.
     */
    @Transactional
    public CampanaResponse reactivar(Long id) {
        Campana campana = buscarOFallar(id);
        if (!campana.getSede().isActiva()) {
            throw new BusinessRuleException(
                    "La sede " + campana.getSede().getNombre() + " está inactiva. Reactívala primero.");
        }
        desactivarActivaExistente(campana.getProducto().getId(), campana.getSede().getId(), campana.getId());
        campana.setActiva(true);
        return toResponse(campanaRepository.save(campana));
    }

    private void desactivarActivaExistente(Long productoId, Long sedeId, Long idAExcluir) {
        campanaRepository.findByProductoIdAndSedeIdAndActivaTrue(productoId, sedeId)
                .filter(activa -> idAExcluir == null || !activa.getId().equals(idAExcluir))
                .ifPresent(activa -> {
                    activa.setActiva(false);
                    campanaRepository.saveAndFlush(activa);
                });
    }

    private Campana buscarOFallar(Long id) {
        Campana campana = campanaRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Campaña", id));
        AccesoActual.exigirSede(campana.getSede().getId());
        return campana;
    }

    private CampanaResponse toResponse(Campana campana) {
        return new CampanaResponse(
                campana.getId(),
                campana.getProducto().getId(),
                campana.getProducto().getNombre(),
                campana.getNombre(),
                campana.getAnio(),
                campana.getFechaInicio(),
                campana.getFechaFin(),
                campana.isActiva(),
                campana.getSede().getId(),
                campana.getSede().getNombre()
        );
    }
}
