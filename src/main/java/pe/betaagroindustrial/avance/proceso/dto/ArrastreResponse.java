package pe.betaagroindustrial.avance.proceso.dto;

import pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosecha;

import java.math.BigDecimal;
import java.util.List;

/**
 * Lo acumulado en los dias ANTERIORES de la campana (jabas). Lo necesita el reporte de Vid para el stock;
 * el dispositivo lo guarda para poder armar el reporte sin conexion.
 */
public record ArrastreResponse(
        BigDecimal ingresoAnteriorJabas,
        BigDecimal acumuladoAnteriorJabas,
        /** El ingreso anterior detallado por fecha de cosecha (para la tabla de estatus). */
        List<LoteCosecha> ingresosAnteriores
) {
}
