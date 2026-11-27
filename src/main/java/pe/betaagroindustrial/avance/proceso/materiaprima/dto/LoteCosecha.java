package pe.betaagroindustrial.avance.proceso.materiaprima.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Jabas ingresadas de una misma fecha de cosecha. */
public record LoteCosecha(LocalDate fechaCosecha, BigDecimal jabas) {
}
