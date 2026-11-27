package pe.betaagroindustrial.avance.observacion;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import pe.betaagroindustrial.avance.common.audit.Auditable;
import pe.betaagroindustrial.avance.producto.Producto;

/** Frase de uso frecuente de un producto, que se agrega a la observacion de un corte con un boton. */
@Entity
@Table(name = "observacion_rapida")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ObservacionRapida extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "producto_id", nullable = false)
    private Producto producto;

    @Column(name = "etiqueta", nullable = false, length = 30)
    private String etiqueta;

    @Column(name = "texto", nullable = false, length = 200)
    private String texto;
}
