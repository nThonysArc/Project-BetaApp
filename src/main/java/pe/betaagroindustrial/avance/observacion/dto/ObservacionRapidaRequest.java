package pe.betaagroindustrial.avance.observacion.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record ObservacionRapidaRequest(
        @NotNull Long productoId,
        @NotBlank @Size(max = 30) String etiqueta,
        @NotBlank @Size(max = 200) String texto
) {
}
