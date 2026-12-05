package pe.betaagroindustrial.avance.proceso.materiaprima.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Jabas ingresadas a una planta de una misma fecha de cosecha. */
public record LoteCosechaPlanta(Long plantaId, LocalDate fechaCosecha, BigDecimal jabas) {
}
