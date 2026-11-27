package pe.betaagroindustrial.avance.planta.dto;

public record PlantaResponse(Long id, Long sedeId, String nombre, Short orden, boolean activa, boolean principal) {
}
