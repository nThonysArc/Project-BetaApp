package pe.betaagroindustrial.avance.planta.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record PlantaRequest(
        @NotNull Long sedeId,
        @NotBlank @Size(max = 60) String nombre,
        @NotNull @Min(1) Short orden
) {
}
