package pe.betaagroindustrial.avance.planta.dto;

import pe.betaagroindustrial.avance.planta.LayoutAvance;

public record PlantaResponse(Long id, Long sedeId, String nombre, Short orden, boolean activa, boolean principal,
                             LayoutAvance layout, String mensajePlantilla) {
}
