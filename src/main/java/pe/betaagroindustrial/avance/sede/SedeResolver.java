package pe.betaagroindustrial.avance.sede;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.security.AccesoActual;

import java.util.List;

/**
 * Elige la sede de un alta (campana, usuario o supervisor). Si no se indica y solo hay UNA sede
 * posible para quien hace la peticion, se usa esa: asi un frontend anterior a las sedes sigue
 * funcionando mientras exista una sola.
 */
@Component
@RequiredArgsConstructor
public class SedeResolver {

    private final SedeRepository sedeRepository;

    /** Sede activa a la que quien hace la peticion tiene acceso. */
    public Sede resolver(Long sedeId) {
        if (sedeId == null) {
            List<Sede> posibles = sedeRepository.findByActivaTrueOrderByNombreAsc().stream()
                    .filter(s -> AccesoActual.puedeSede(s.getId()))
                    .toList();
            if (posibles.size() != 1) {
                throw new BusinessRuleException("Indica la sede.");
            }
            return posibles.get(0);
        }
        Sede sede = sedeRepository.findById(sedeId)
                .orElseThrow(() -> ResourceNotFoundException.of("Sede", sedeId));
        AccesoActual.exigirSede(sede.getId());
        if (!sede.isActiva()) {
            throw new BusinessRuleException("La sede " + sede.getNombre() + " esta inactiva.");
        }
        return sede;
    }
}
