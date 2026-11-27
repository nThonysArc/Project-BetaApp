package pe.betaagroindustrial.avance.sede;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SedeRepository extends JpaRepository<Sede, Long> {

    List<Sede> findAllByOrderByNombreAsc();

    List<Sede> findByActivaTrueOrderByNombreAsc();

    Optional<Sede> findByNombreIgnoreCase(String nombre);
}
