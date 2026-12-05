package pe.betaagroindustrial.avance.planta.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import pe.betaagroindustrial.avance.planta.LayoutAvance;

public record PlantaRequest(
        @NotNull Long sedeId,
        @NotBlank @Size(max = 60) String nombre,
        @NotNull @Min(1) Short orden,
        /** null = al crear, "ingresos y stock" para la primera planta y "meta de proceso" para las demas; al editar, no cambia. */
        LayoutAvance layout,
        /** Mensaje al compartir; vacio o null = el mensaje por defecto. */
        @Size(max = 300) String mensajePlantilla
) {
}
