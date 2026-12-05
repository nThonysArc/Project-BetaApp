package pe.betaagroindustrial.avance.proceso.dto;

import jakarta.validation.constraints.NotNull;

/** Interruptor "Descontar avance de Congelado del stock de Fresco". */
public record DescuentoPlantasRequest(@NotNull Boolean activo) {
}
