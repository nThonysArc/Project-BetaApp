package pe.betaagroindustrial.avance.maquina.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

public record MaquinaRequest(
        @NotNull Long campanaId,
        @NotBlank String nombre,
        Long supervisorId,
        Short orden,
        /** null = al crear, la planta principal de la sede; al editar, se conserva la actual. */
        Long plantaId
) {
}
