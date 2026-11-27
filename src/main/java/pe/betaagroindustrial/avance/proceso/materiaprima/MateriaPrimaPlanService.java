package pe.betaagroindustrial.avance.proceso.materiaprima;

import java.time.LocalDate;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVidService;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.security.AccesoActual;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.proceso.ProcesoDiario;
import pe.betaagroindustrial.avance.proceso.ProcesoDiarioRepository;
import pe.betaagroindustrial.avance.proceso.materiaprima.dto.IngresoMateriaPrimaRequest;
import pe.betaagroindustrial.avance.proceso.materiaprima.dto.IngresoMateriaPrimaResponse;
import pe.betaagroindustrial.avance.variedad.Variedad;
import pe.betaagroindustrial.avance.variedad.VariedadRepository;

import java.util.List;

@Service
@RequiredArgsConstructor
public class MateriaPrimaPlanService {

    private final MateriaPrimaPlanRepository materiaPrimaPlanRepository;
    private final ProcesoDiarioRepository procesoDiarioRepository;
    private final VariedadRepository variedadRepository;

    @Transactional(readOnly = true)
    public List<IngresoMateriaPrimaResponse> listar(Long procesoDiarioId) {
        cargarProceso(procesoDiarioId);
        return materiaPrimaPlanRepository.findByProcesoDiarioIdOrderByOrdenAsc(procesoDiarioId).stream()
                .map(this::toResponse)
                .toList();
    }

    /**
     * Upsert por variedad y fecha de cosecha: si ya existe un ingreso de esa
     * variedad y fecha en este proceso diario, se ACTUALIZA con el nuevo
     * acumulado (no se suma). Si no existe, se crea.
     */
    @Transactional
    public IngresoMateriaPrimaResponse actualizar(Long procesoDiarioId, IngresoMateriaPrimaRequest request) {
        ProcesoDiario proceso = cargarProceso(procesoDiarioId);

        Variedad variedad = variedadRepository.findById(request.variedadId())
                .orElseThrow(() -> ResourceNotFoundException.of("Variedad", request.variedadId()));

        LocalDate cosecha = fechaCosecha(proceso, request.fechaCosecha());

        MateriaPrimaPlan ingreso = materiaPrimaPlanRepository
                .findByProcesoDiarioIdAndVariedadIdAndFechaCosecha(procesoDiarioId, request.variedadId(), cosecha)
                .orElseGet(() -> {
                    short siguienteOrden = (short) materiaPrimaPlanRepository
                            .findByProcesoDiarioIdOrderByOrdenAsc(procesoDiarioId).size();
                    return MateriaPrimaPlan.builder()
                            .procesoDiario(proceso)
                            .variedad(variedad)
                            .fechaCosecha(cosecha)
                            .orden(siguienteOrden)
                            .build();
                });

        ingreso.setJabasPlan(request.jabas());
        ingreso.setKilosPlan(request.kilos());

        return toResponse(materiaPrimaPlanRepository.save(ingreso));
    }

    /** Solo la plantilla Vid distingue fechas de cosecha; el resto registra el dia del proceso. */
    private static LocalDate fechaCosecha(ProcesoDiario proceso, LocalDate pedida) {
        if (pedida == null || !AvanceVidService.usaPlantillaVid(proceso)) {
            return proceso.getFecha();
        }
        if (pedida.isAfter(proceso.getFecha())) {
            throw new BusinessRuleException("La fecha de cosecha no puede ser posterior a la fecha del proceso.");
        }
        return pedida;
    }

    private ProcesoDiario cargarProceso(Long id) {
        ProcesoDiario proceso = procesoDiarioRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("ProcesoDiario", id));
        AccesoActual.exigirSede(proceso.getCampana().getSede().getId());
        return proceso;
    }

    private IngresoMateriaPrimaResponse toResponse(MateriaPrimaPlan ingreso) {
        return new IngresoMateriaPrimaResponse(
                ingreso.getId(),
                ingreso.getVariedad().getId(),
                ingreso.getVariedad().getNombre(),
                ingreso.getJabasPlan(),
                ingreso.getKilosPlan(),
                ingreso.getPesoPromedioPorJaba(),
                ingreso.getUpdatedAt(),
                ingreso.getFechaCosecha()
        );
    }
}
