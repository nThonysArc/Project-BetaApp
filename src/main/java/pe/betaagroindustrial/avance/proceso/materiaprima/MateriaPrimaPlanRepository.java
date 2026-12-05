package pe.betaagroindustrial.avance.proceso.materiaprima;

import pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosecha;
import pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosechaPlanta;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface MateriaPrimaPlanRepository extends JpaRepository<MateriaPrimaPlan, Long> {

    List<MateriaPrimaPlan> findByProcesoDiarioIdOrderByOrdenAsc(Long procesoDiarioId);

    Optional<MateriaPrimaPlan> findByProcesoDiarioIdAndVariedadIdAndFechaCosechaAndPlantaId(
            Long procesoDiarioId, Long variedadId, LocalDate fechaCosecha, Long plantaId);

    /** Jabas de dias anteriores por planta y fecha de cosecha, de la mas antigua a la mas reciente. */
    @Query("select new pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosechaPlanta("
            + "m.planta.id, m.fechaCosecha, sum(m.jabasPlan)) "
            + "from MateriaPrimaPlan m "
            + "where m.procesoDiario.campana.id = :campanaId and m.procesoDiario.fecha < :fecha "
            + "group by m.planta.id, m.fechaCosecha order by m.fechaCosecha")
    List<LoteCosechaPlanta> agruparAnterioresPorPlantaYCosecha(
            @Param("campanaId") Long campanaId, @Param("fecha") LocalDate fecha);

    /** Jabas de dias anteriores agrupadas por fecha de cosecha, de la mas antigua a la mas reciente. */
    @Query("select new pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosecha(m.fechaCosecha, sum(m.jabasPlan)) "
            + "from MateriaPrimaPlan m "
            + "where m.procesoDiario.campana.id = :campanaId and m.procesoDiario.fecha < :fecha "
            + "group by m.fechaCosecha order by m.fechaCosecha")
    List<LoteCosecha> agruparAnterioresPorCosecha(@Param("campanaId") Long campanaId, @Param("fecha") LocalDate fecha);

    /** Jabas ingresadas en los dias anteriores de una campana; null si no hay ninguna. */
    @Query("select sum(m.jabasPlan) from MateriaPrimaPlan m "
            + "where m.procesoDiario.campana.id = :campanaId and m.procesoDiario.fecha < :fecha")
    BigDecimal sumarJabasAnteriores(@Param("campanaId") Long campanaId, @Param("fecha") LocalDate fecha);
}
