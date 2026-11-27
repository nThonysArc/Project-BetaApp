package pe.betaagroindustrial.avance.planta;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import pe.betaagroindustrial.avance.common.audit.Auditable;
import pe.betaagroindustrial.avance.sede.Sede;

/**
 * Planta de proceso dentro de una sede (Fresco, Congelado...). La de menor orden entre las activas es la
 * principal de la sede: recibe los modulos que no indican planta.
 */
@Entity
@Table(name = "planta_proceso")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PlantaProceso extends Auditable {

    public static final String NOMBRE_INICIAL = "Fresco";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "sede_id", nullable = false)
    private Sede sede;

    @Column(name = "nombre", nullable = false, length = 60)
    private String nombre;

    @Column(name = "orden", nullable = false)
    @Builder.Default
    private Short orden = 1;

    @Column(name = "activa", nullable = false)
    @Builder.Default
    private boolean activa = true;
}
