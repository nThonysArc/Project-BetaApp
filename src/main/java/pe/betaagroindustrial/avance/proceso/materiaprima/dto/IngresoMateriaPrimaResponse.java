package pe.betaagroindustrial.avance.proceso.materiaprima.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record IngresoMateriaPrimaResponse(
        Long id,
        Long variedadId,
        String variedadNombre,
        BigDecimal jabas,
        BigDecimal kilos,
        BigDecimal pesoPromedioPorJaba,
        Instant actualizadoEn,
        LocalDate fechaCosecha,
        Long plantaId,
        String plantaNombre
) {
}
