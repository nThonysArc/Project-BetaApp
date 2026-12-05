package pe.betaagroindustrial.avance.proceso.materiaprima;

import java.time.LocalDate;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVidService;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.security.AccesoActual;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.planta.PlantaProceso;
import pe.betaagroindustrial.avance.planta.PlantaProcesoRepository;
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
    private final PlantaProcesoRepository plantaRepository;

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
        PlantaProceso planta = plantaDestino(proceso, request.plantaId());

        MateriaPrimaPlan ingreso = materiaPrimaPlanRepository
                .findByProcesoDiarioIdAndVariedadIdAndFechaCosechaAndPlantaId(
                        procesoDiarioId, request.variedadId(), cosecha, planta.getId())
                .orElseGet(() -> {
                    short siguienteOrden = (short) materiaPrimaPlanRepository
                            .findByProcesoDiarioIdOrderByOrdenAsc(procesoDiarioId).size();
                    return MateriaPrimaPlan.builder()
                            .procesoDiario(proceso)
                            .variedad(variedad)
                            .fechaCosecha(cosecha)
                            .planta(planta)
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

    /**
     * Planta a la que se envia la fruta. Solo Vid distingue plantas; sin indicarla, va a la principal de la sede.
     * Una planta de otra sede (o dada de baja) no es destino valido.
     */
    private PlantaProceso plantaDestino(ProcesoDiario proceso, Long plantaId) {
        Long sedeId = proceso.getCampana().getSede().getId();
        PlantaProceso principal = plantaRepository.findFirstBySedeIdAndActivaTrueOrderByOrdenAscIdAsc(sedeId)
                .orElseThrow(() -> new BusinessRuleException("La sede no tiene una planta activa."));
        if (plantaId == null || plantaId.equals(principal.getId()) || !AvanceVidService.usaPlantillaVid(proceso)) {
            return principal;
        }
        PlantaProceso planta = plantaRepository.findById(plantaId)
                .orElseThrow(() -> ResourceNotFoundException.of("Planta", plantaId));
        if (!planta.getSede().getId().equals(sedeId) || !planta.isActiva()) {
            throw new BusinessRuleException("La planta elegida no pertenece a esta sede o está inactiva.");
        }
        return planta;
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
                ingreso.getFechaCosecha(),
                ingreso.getPlanta().getId(),
                ingreso.getPlanta().getNombre()
        );
    }
}
