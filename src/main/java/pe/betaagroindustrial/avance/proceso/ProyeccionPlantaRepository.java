package pe.betaagroindustrial.avance.proceso;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ProyeccionPlantaRepository extends JpaRepository<ProyeccionPlanta, Long> {

    List<ProyeccionPlanta> findByProcesoDiarioId(Long procesoDiarioId);

    Optional<ProyeccionPlanta> findByProcesoDiarioIdAndPlantaId(Long procesoDiarioId, Long plantaId);
}
