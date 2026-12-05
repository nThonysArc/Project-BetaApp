package pe.betaagroindustrial.avance.planta;

/**
 * Formato del avance de una planta (catalogo cerrado: cada uno lo dibuja el sistema, no es un disenador libre).
 */
public enum LayoutAvance {
    /** Proyeccion, tabla de ingresos por fecha de cosecha (FECHA / JABAS / ESTATUS), procesado y stock total. */
    INGRESOS_STOCK,
    /** "Proyeccion de proceso" (meta) y procesado; el pie muestra lo que falta para la meta. Sin tabla de ingresos. */
    META_PROCESO,
    /** Un solo reporte con TODAS las plantas de la sede (el del V22). Solo tiene efecto en la planta principal. */
    COMBINADO
}
