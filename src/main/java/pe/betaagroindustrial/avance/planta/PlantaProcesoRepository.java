package pe.betaagroindustrial.avance.planta;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface PlantaProcesoRepository extends JpaRepository<PlantaProceso, Long> {

    List<PlantaProceso> findBySedeIdOrderByOrdenAscIdAsc(Long sedeId);

    /** La principal de la sede: la activa de menor orden. */
    Optional<PlantaProceso> findFirstBySedeIdAndActivaTrueOrderByOrdenAscIdAsc(Long sedeId);

    Optional<PlantaProceso> findBySedeIdAndNombreIgnoreCase(Long sedeId, String nombre);
}
