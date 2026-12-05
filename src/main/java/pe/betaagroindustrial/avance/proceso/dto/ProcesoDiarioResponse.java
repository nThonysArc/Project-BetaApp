package pe.betaagroindustrial.avance.proceso.dto;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * totalCortes se incluye aqui para que el historial frontend pueda mostrar
 * cuantos cortes tiene cada dia sin necesitar una llamada extra por proceso.
 * Patron: el response lleva el dato de agregacion minima que el listado necesita
 * para ser util (evita N+1 de llamadas en la pantalla de historial).
 */
public record ProcesoDiarioResponse(
        Long id,
        Long campanaId,
        String campanaNombre,
        LocalDate fecha,
        String estado,
        int totalCortes,
        BigDecimal proyeccionJabas,
        BigDecimal stockAnteriorJabas,
        LocalDate stockAnteriorFecha,
        Long sedeId,
        String sedeNombre,
        /** Proyeccion (o meta) de cada planta que la tiene digitada. */
        java.util.List<ProyeccionPlantaResponse> proyecciones,
        boolean descontarOtrasPlantas
) {
}
