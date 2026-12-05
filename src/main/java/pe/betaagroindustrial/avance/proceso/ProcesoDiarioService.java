package pe.betaagroindustrial.avance.proceso;

import pe.betaagroindustrial.avance.security.AccesoActual;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.campana.Campana;
import pe.betaagroindustrial.avance.campana.CampanaRepository;
import pe.betaagroindustrial.avance.common.exception.BusinessRuleException;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.proceso.corte.CorteRepository;
import pe.betaagroindustrial.avance.proceso.dto.ProcesoDiarioRequest;
import pe.betaagroindustrial.avance.proceso.dto.ArrastreResponse;
import pe.betaagroindustrial.avance.proceso.dto.ProcesoDiarioResponse;
import pe.betaagroindustrial.avance.proceso.materiaprima.MateriaPrimaPlanRepository;
import pe.betaagroindustrial.avance.proceso.dto.DescuentoPlantasRequest;
import pe.betaagroindustrial.avance.proceso.dto.ProyeccionPlantaResponse;
import pe.betaagroindustrial.avance.proceso.dto.ProyeccionRequest;
import pe.betaagroindustrial.avance.proceso.dto.StockAnteriorRequest;
import pe.betaagroindustrial.avance.planta.PlantaProceso;
import pe.betaagroindustrial.avance.planta.PlantaProcesoRepository;
import pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosecha;
import pe.betaagroindustrial.avance.proceso.materiaprima.dto.LoteCosechaPlanta;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ProcesoDiarioService {

    private final ProcesoDiarioRepository procesoDiarioRepository;
    private final CampanaRepository campanaRepository;
    private final CorteRepository corteRepository;
    private final MateriaPrimaPlanRepository materiaPrimaPlanRepository;
    private final ProyeccionPlantaRepository proyeccionRepository;
    private final PlantaProcesoRepository plantaRepository;

    @Transactional(readOnly = true)
    public ProcesoDiarioResponse obtenerPorId(Long id) {
        return toResponse(buscarOFallar(id));
    }

    /**
     * Util para el flujo tipico del operador: "dame el proceso de hoy para
     * esta campana" sin tener que conocer el id numerico de antemano.
     */
    @Transactional(readOnly = true)
    public ProcesoDiarioResponse obtenerPorCampanaYFecha(Long campanaId, LocalDate fecha) {
        exigirAccesoACampana(campanaId);
        return procesoDiarioRepository.findByCampanaIdAndFecha(campanaId, fecha)
                .map(this::toResponse)
                .orElseThrow(() -> ResourceNotFoundException.of(
                        "ProcesoDiario", "campana=%s, fecha=%s".formatted(campanaId, fecha)));
    }

    /**
     * Historial completo de procesos de una campana (abiertos y cerrados),
     * ordenado del mas reciente al mas antiguo - permite volver a
     * cualquier dia anterior para revisar o corregir, no solo el de hoy.
     */
    @Transactional(readOnly = true)
    public List<ProcesoDiarioResponse> listarPorCampana(Long campanaId) {
        exigirAccesoACampana(campanaId);
        return procesoDiarioRepository.findByCampanaIdOrderByFechaDesc(campanaId).stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional
    public ProcesoDiarioResponse crear(ProcesoDiarioRequest request) {
        Campana campana = exigirAccesoACampana(request.campanaId());

        procesoDiarioRepository.findByCampanaIdAndFecha(campana.getId(), request.fecha())
                .ifPresent(p -> {
                    throw new BusinessRuleException(
                            "Ya existe un proceso diario para esta campaña en la fecha " + request.fecha());
                });

        ProcesoDiario proceso = ProcesoDiario.builder()
                .campana(campana)
                .fecha(request.fecha())
                .estado(EstadoProceso.ABIERTO)
                .build();

        return toResponse(procesoDiarioRepository.save(proceso));
    }

    @Transactional
    public ProcesoDiarioResponse cerrar(Long id) {
        ProcesoDiario proceso = buscarOFallar(id);
        proceso.setEstado(EstadoProceso.CERRADO);
        return toResponse(procesoDiarioRepository.save(proceso));
    }

    /**
     * Reabre un proceso cerrado - por si se cerro por error, o se necesita
     * agregar un corte nuevo a un dia que ya se habia dado por terminado.
     */
    @Transactional
    public ProcesoDiarioResponse reabrir(Long id) {
        ProcesoDiario proceso = buscarOFallar(id);
        proceso.setEstado(EstadoProceso.ABIERTO);
        return toResponse(procesoDiarioRepository.save(proceso));
    }

    /**
     * Jabas ingresadas y procesadas en los dias previos de la campana (0 si no hay), en total y por planta.
     * En una sede con una sola planta el procesado es el de los totales de las horas (con su ajuste manual); con
     * varias, el de los modulos de cada planta.
     */
    @Transactional(readOnly = true)
    public ArrastreResponse arrastre(Long id) {
        ProcesoDiario proceso = buscarOFallar(id);
        Long campanaId = proceso.getCampana().getId();
        Long sedeId = proceso.getCampana().getSede().getId();
        java.math.BigDecimal ingreso = materiaPrimaPlanRepository.sumarJabasAnteriores(campanaId, proceso.getFecha());
        java.math.BigDecimal procesado = corteRepository.sumarJabasAnteriores(campanaId, proceso.getFecha());
        java.math.BigDecimal ingresoTotal = ingreso == null ? java.math.BigDecimal.ZERO : ingreso;
        java.math.BigDecimal procesadoTotal = procesado == null ? java.math.BigDecimal.ZERO : procesado;

        List<PlantaProceso> plantas = plantaRepository.findBySedeIdOrderByOrdenAscIdAsc(sedeId).stream()
                .filter(PlantaProceso::isActiva).toList();
        Map<Long, java.math.BigDecimal> procesadoPorPlanta = new HashMap<>();
        for (Object[] fila : corteRepository.sumarJabasAnterioresPorPlanta(campanaId, proceso.getFecha())) {
            procesadoPorPlanta.put((Long) fila[0], (java.math.BigDecimal) fila[1]);
        }
        Map<Long, List<LoteCosecha>> lotesPorPlanta = new HashMap<>();
        for (LoteCosechaPlanta l : materiaPrimaPlanRepository
                .agruparAnterioresPorPlantaYCosecha(campanaId, proceso.getFecha())) {
            lotesPorPlanta.computeIfAbsent(l.plantaId(), k -> new ArrayList<>())
                    .add(new LoteCosecha(l.fechaCosecha(), l.jabas()));
        }

        List<ArrastreResponse.ArrastrePlanta> porPlanta = new ArrayList<>();
        for (PlantaProceso p : plantas) {
            List<LoteCosecha> lotes = lotesPorPlanta.getOrDefault(p.getId(), List.of());
            java.math.BigDecimal ing = lotes.stream().map(LoteCosecha::jabas)
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
            java.math.BigDecimal proc = plantas.size() == 1
                    ? procesadoTotal
                    : procesadoPorPlanta.getOrDefault(p.getId(), java.math.BigDecimal.ZERO);
            porPlanta.add(new ArrastreResponse.ArrastrePlanta(p.getId(), ing, proc, lotes));
        }
        return new ArrastreResponse(
                ingresoTotal,
                procesadoTotal,
                materiaPrimaPlanRepository.agruparAnterioresPorCosecha(campanaId, proceso.getFecha()),
                porPlanta);
    }

    /**
     * Guarda (o borra, con null) la proyeccion de jabas de una planta (por defecto, la principal). Repetir la misma
     * llamada deja el mismo resultado.
     */
    @Transactional
    public ProcesoDiarioResponse actualizarProyeccion(Long id, ProyeccionRequest request) {
        ProcesoDiario proceso = buscarOFallar(id);
        Long sedeId = proceso.getCampana().getSede().getId();
        PlantaProceso principal = plantaRepository.findFirstBySedeIdAndActivaTrueOrderByOrdenAscIdAsc(sedeId)
                .orElseThrow(() -> new BusinessRuleException("La sede no tiene una planta activa."));
        PlantaProceso planta = principal;
        if (request.plantaId() != null && !request.plantaId().equals(principal.getId())) {
            planta = plantaRepository.findById(request.plantaId())
                    .orElseThrow(() -> ResourceNotFoundException.of("Planta", request.plantaId()));
            if (!planta.getSede().getId().equals(sedeId)) {
                throw new BusinessRuleException("La planta elegida no pertenece a esta sede.");
            }
        }
        final PlantaProceso destino = planta;
        var existente = proyeccionRepository.findByProcesoDiarioIdAndPlantaId(id, destino.getId());
        if (request.jabas() == null) {
            existente.ifPresent(proyeccionRepository::delete);
        } else {
            ProyeccionPlanta fila = existente.orElseGet(() -> ProyeccionPlanta.builder()
                    .procesoDiario(proceso).planta(destino).build());
            fila.setJabas(request.jabas());
            proyeccionRepository.save(fila);
        }
        // La columna historica sigue reflejando la proyeccion de la planta principal (clientes anteriores al V23).
        if (planta.getId().equals(principal.getId())) {
            proceso.setProyeccionJabas(request.jabas());
            procesoDiarioRepository.save(proceso);
        }
        return toResponse(proceso);
    }

    /** Enciende o apaga el descuento de lo procesado en las otras plantas del stock de la principal. */
    @Transactional
    public ProcesoDiarioResponse actualizarDescuentoPlantas(Long id, DescuentoPlantasRequest request) {
        ProcesoDiario proceso = buscarOFallar(id);
        proceso.setDescontarOtrasPlantas(Boolean.TRUE.equals(request.activo()));
        return toResponse(procesoDiarioRepository.save(proceso));
    }

    /**
     * Guarda (o borra, con jabas null) el stock que quedo de un dia previo. Es un "poner este valor": repetir la
     * llamada deja el mismo resultado, asi que reintentar tras un corte de red no duplica nada.
     */
    @Transactional
    public ProcesoDiarioResponse actualizarStockAnterior(Long id, StockAnteriorRequest request) {
        ProcesoDiario proceso = buscarOFallar(id);
        if (request.jabas() == null) {
            proceso.setStockAnteriorJabas(null);
            proceso.setStockAnteriorFecha(null);
        } else {
            LocalDate fecha = request.fecha() != null ? request.fecha() : proceso.getFecha().minusDays(1);
            if (!fecha.isBefore(proceso.getFecha())) {
                throw new BusinessRuleException("La fecha del stock anterior debe ser previa a la del proceso.");
            }
            proceso.setStockAnteriorJabas(request.jabas());
            proceso.setStockAnteriorFecha(fecha);
        }
        return toResponse(procesoDiarioRepository.save(proceso));
    }

    private ProcesoDiario buscarOFallar(Long id) {
        ProcesoDiario proceso = procesoDiarioRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("ProcesoDiario", id));
        AccesoActual.exigirSede(proceso.getCampana().getSede().getId());
        return proceso;
    }

    private Campana exigirAccesoACampana(Long campanaId) {
        Campana campana = campanaRepository.findById(campanaId)
                .orElseThrow(() -> ResourceNotFoundException.of("Campaña", campanaId));
        AccesoActual.exigirSede(campana.getSede().getId());
        return campana;
    }

    private ProcesoDiarioResponse toResponse(ProcesoDiario proceso) {
        int totalCortes = corteRepository.countByProcesoDiarioId(proceso.getId());
        return new ProcesoDiarioResponse(
                proceso.getId(),
                proceso.getCampana().getId(),
                proceso.getCampana().getNombre(),
                proceso.getFecha(),
                proceso.getEstado().name(),
                totalCortes,
                proceso.getProyeccionJabas(),
                proceso.getStockAnteriorJabas(),
                proceso.getStockAnteriorFecha(),
                proceso.getCampana().getSede().getId(),
                proceso.getCampana().getSede().getNombre(),
                proyeccionRepository.findByProcesoDiarioId(proceso.getId()).stream()
                        .map(p -> new ProyeccionPlantaResponse(p.getPlanta().getId(), p.getJabas()))
                        .toList(),
                proceso.isDescontarOtrasPlantas()
        );
    }
}
