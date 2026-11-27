package pe.betaagroindustrial.avance.sede.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record SedeRequest(@NotBlank @Size(max = 60) String nombre) {
}
