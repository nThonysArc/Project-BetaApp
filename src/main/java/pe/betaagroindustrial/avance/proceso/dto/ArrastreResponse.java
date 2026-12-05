package pe.betaagroindustrial.avance.proceso.dto;

import pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosecha;

import java.math.BigDecimal;
import java.util.List;

/**
 * Lo acumulado en los dias ANTERIORES de la campana (jabas). Lo necesita el reporte de Vid para el stock;
 * el dispositivo lo guarda para poder armar el reporte sin conexion.
 */
public record ArrastreResponse(
        /** Todas las plantas juntas. */
        BigDecimal ingresoAnteriorJabas,
        BigDecimal acumuladoAnteriorJabas,
        /** El ingreso anterior detallado por fecha de cosecha (para la tabla de estatus). */
        List<LoteCosecha> ingresosAnteriores,
        /** Lo mismo, separado por planta (cada avance usa el suyo). */
        List<ArrastrePlanta> porPlanta
) {
    /** Lo anterior de una planta. */
    public record ArrastrePlanta(
            Long plantaId,
            BigDecimal ingresoAnteriorJabas,
            BigDecimal acumuladoAnteriorJabas,
            List<LoteCosecha> ingresosAnteriores
    ) {
    }
}
