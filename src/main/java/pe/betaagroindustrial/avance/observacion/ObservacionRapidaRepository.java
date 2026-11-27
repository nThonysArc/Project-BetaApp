package pe.betaagroindustrial.avance.observacion;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface ObservacionRapidaRepository extends JpaRepository<ObservacionRapida, Long> {

    List<ObservacionRapida> findByProductoIdOrderByIdAsc(Long productoId);

    Optional<ObservacionRapida> findByProductoIdAndEtiquetaIgnoreCase(Long productoId, String etiqueta);
}
