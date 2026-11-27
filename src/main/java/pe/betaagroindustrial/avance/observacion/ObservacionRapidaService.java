package pe.betaagroindustrial.avance.observacion;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.observacion.dto.ObservacionRapidaRequest;
import pe.betaagroindustrial.avance.observacion.dto.ObservacionRapidaResponse;
import pe.betaagroindustrial.avance.producto.Producto;
import pe.betaagroindustrial.avance.producto.ProductoRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class ObservacionRapidaService {

    private final ObservacionRapidaRepository repository;
    private final ProductoRepository productoRepository;

    @Transactional(readOnly = true)
    public List<ObservacionRapidaResponse> listar(Long productoId) {
        return repository.findByProductoIdOrderByIdAsc(productoId).stream().map(this::toResponse).toList();
    }

    @Transactional
    public ObservacionRapidaResponse crear(ObservacionRapidaRequest request) {
        Producto producto = productoRepository.findById(request.productoId())
                .orElseThrow(() -> ResourceNotFoundException.of("Producto", request.productoId()));
        String etiqueta = request.etiqueta().strip();
        exigirEtiquetaLibre(producto.getId(), etiqueta, null);
        return toResponse(repository.save(ObservacionRapida.builder()
                .producto(producto)
                .etiqueta(etiqueta)
                .texto(request.texto().strip())
                .build()));
    }

    /** El producto no cambia: para otro cultivo se crea una nueva. */
    @Transactional
    public ObservacionRapidaResponse actualizar(Long id, ObservacionRapidaRequest request) {
        ObservacionRapida observacion = buscarOFallar(id);
        String etiqueta = request.etiqueta().strip();
        exigirEtiquetaLibre(observacion.getProducto().getId(), etiqueta, id);
        observacion.setEtiqueta(etiqueta);
        observacion.setTexto(request.texto().strip());
        return toResponse(repository.save(observacion));
    }

    @Transactional
    public void eliminar(Long id) {
        repository.delete(buscarOFallar(id));
    }

    private void exigirEtiquetaLibre(Long productoId, String etiqueta, Long idPropio) {
        repository.findByProductoIdAndEtiquetaIgnoreCase(productoId, etiqueta)
                .filter(o -> !o.getId().equals(idPropio))
                .ifPresent(o -> {
                    throw new BusinessRuleException(
                            "Ya existe el bot\u00f3n " + o.getEtiqueta() + " en este cultivo.");
                });
    }

    private ObservacionRapida buscarOFallar(Long id) {
        return repository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("Observación rápida", id));
    }

    private ObservacionRapidaResponse toResponse(ObservacionRapida o) {
        return new ObservacionRapidaResponse(o.getId(), o.getProducto().getId(), o.getEtiqueta(), o.getTexto());
    }
}
