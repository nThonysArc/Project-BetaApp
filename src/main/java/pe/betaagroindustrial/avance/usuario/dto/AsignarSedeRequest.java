package pe.betaagroindustrial.avance.usuario.dto;

import jakarta.validation.constraints.NotNull;

public record AsignarSedeRequest(@NotNull Long sedeId) {
}
