package pe.betaagroindustrial.avance.proceso;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import pe.betaagroindustrial.avance.planta.PlantaProceso;

import java.math.BigDecimal;

/**
 * Proyeccion del dia de una planta (en Congelado es la "meta de proceso"). Una fila por proceso y planta;
 * sin fila = no se digito.
 */
@Entity
@Table(name = "proyeccion_planta")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProyeccionPlanta {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "proceso_diario_id", nullable = false)
    private ProcesoDiario procesoDiario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "planta_id", nullable = false)
    private PlantaProceso planta;

    @Column(name = "jabas", nullable = false, precision = 10, scale = 0)
    private BigDecimal jabas;
}
