package pe.betaagroindustrial.avance.reporte.vid;

import pe.betaagroindustrial.avance.planta.LayoutAvance;
import pe.betaagroindustrial.avance.planta.PlantaProceso;
import pe.betaagroindustrial.avance.planta.PlantaProcesoRepository;
import pe.betaagroindustrial.avance.proceso.ProcesoDiarioService;
import pe.betaagroindustrial.avance.proceso.ProyeccionPlantaRepository;
import pe.betaagroindustrial.avance.proceso.dto.ArrastreResponse;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Lote;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Planta;
import pe.betaagroindustrial.avance.security.AccesoActual;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import pe.betaagroindustrial.avance.common.exception.ResourceNotFoundException;
import pe.betaagroindustrial.avance.producto.PlantillaReporte;
import pe.betaagroindustrial.avance.proceso.ProcesoDiario;
import pe.betaagroindustrial.avance.proceso.ProcesoDiarioRepository;
import pe.betaagroindustrial.avance.proceso.corte.Corte;
import pe.betaagroindustrial.avance.proceso.corte.CorteDetalle;
import pe.betaagroindustrial.avance.proceso.corte.CorteMaquina;
import pe.betaagroindustrial.avance.proceso.corte.CorteRepository;
import pe.betaagroindustrial.avance.proceso.materiaprima.MateriaPrimaPlan;
import pe.betaagroindustrial.avance.proceso.materiaprima.MateriaPrimaPlanRepository;
import pe.betaagroindustrial.avance.reporte.ReporteVidXlsxRenderer;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Contexto;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.HoraVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ModuloHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Resultado;
import pe.betaagroindustrial.avance.usuario.Usuario;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Une el modelo JPA con el calculo puro de {@link AvanceVid}: traduce entidades a datos planos,
 * calcula, valida y dibuja. Es la unica clase del reporte VID que conoce el repositorio.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AvanceVidService {

    private static final double ESCALA = 3.0;
    /** Logo con fondo transparente: sobre el blanco del reporte VID no deja recuadro. */
    private static final String RUTA_LOGO = "/reporte/logo-beta-transparente.png";
    private static final String RUTA_FOTO = "/reporte/producto-%s.png";

    private final ProcesoDiarioRepository procesoDiarioRepository;
    private final CorteRepository corteRepository;
    private final MateriaPrimaPlanRepository materiaPrimaPlanRepository;
    private final PlantaProcesoRepository plantaRepository;
    private final ProyeccionPlantaRepository proyeccionRepository;
    private final ProcesoDiarioService procesoDiarioService;

    /** Un avance listo para dibujar: lo de UNA planta (o, en el layout combinado, el de todas). */
    private record ReporteCalculado(PlantaProceso planta, LayoutAvance layout, String etiquetaTotal,
                                    List<HoraVid> horas, Resultado resultado) {
    }

    private record Calculo(ProcesoDiario proceso, List<ReporteCalculado> reportes, List<Advertencia> advertencias) {
    }

    /** Lo que la pantalla necesita saber de cada avance del dia (cuantas imagenes, con que mensaje). */
    public record ReportePlantaInfo(Long plantaId, String nombre, LayoutAvance layout, boolean principal,
                                    String mensajePlantilla, Integer ultimaHora) {
    }

    /** Advertencias de consistencia del dia. Vacio si el producto no usa la plantilla VID. */
    @Transactional(readOnly = true)
    public List<Advertencia> advertencias(Long procesoDiarioId) {
        ProcesoDiario proceso = cargar(procesoDiarioId);
        if (!usaPlantillaVid(proceso)) {
            return List.of();
        }
        return calcular(proceso).advertencias();
    }

    /** Los avances que se generan para el dia: uno por planta que trabajo (o uno solo en el layout combinado). */
    @Transactional(readOnly = true)
    public List<ReportePlantaInfo> reportes(Long procesoDiarioId) {
        ProcesoDiario proceso = cargar(procesoDiarioId);
        if (!usaPlantillaVid(proceso)) {
            return List.of();
        }
        return calcular(proceso).reportes().stream()
                .map(r -> new ReportePlantaInfo(r.planta().getId(), r.planta().getNombre(), r.layout(),
                        r.planta().getId().equals(principalId(proceso)), r.planta().getMensajePlantilla(),
                        ultimaHora(r.resultado())))
                .toList();
    }

    @Transactional(readOnly = true)
    public byte[] generarPng(Long procesoDiarioId, Long plantaId) {
        return generarPng(cargar(procesoDiarioId), plantaId);
    }

    /** Variante para quien ya cargo el proceso (evita volver a consultarlo). plantaId null = el primer avance. */
    @Transactional(readOnly = true)
    public byte[] generarPng(ProcesoDiario proceso, Long plantaId) {
        Calculo c = calcular(proceso);
        ReporteCalculado r = elegir(c, plantaId);
        return ReporteVidRenderer.renderizarPng(
                new ReporteVidRenderer.Entrada(titulo(proceso), proceso.getFecha(), r.resultado(), leerRecurso(RUTA_LOGO),
                        leerFoto(nombreProducto(proceso), "-izq"), leerFoto(nombreProducto(proceso), ""),
                        r.layout(), r.etiquetaTotal()),
                ESCALA);
    }

    /**
     * Libro de Excel del avance de Vid: mismo diseno que la imagen, datos base editables y totales como
     * formulas. Usa EL MISMO calculo que la imagen, asi ambos muestran siempre los mismos numeros.
     */
    @Transactional(readOnly = true)
    public byte[] generarXlsx(ProcesoDiario proceso, Long plantaId) {
        Calculo c = calcular(proceso);
        ReporteCalculado r = elegir(c, plantaId);
        return ReporteVidXlsxRenderer.renderizar(
                new ReporteVidXlsxRenderer.Entrada(titulo(proceso), proceso.getFecha(), r.resultado(), r.horas(),
                        leerRecurso(RUTA_LOGO), leerFoto(nombreProducto(proceso), "-izq"), leerFoto(nombreProducto(proceso), ""),
                        r.layout(), r.etiquetaTotal()));
    }

    /** Nombre de la planta de un avance (para nombrar el archivo); null si es el unico o no se encuentra. */
    @Transactional(readOnly = true)
    public String nombrePlanta(Long procesoDiarioId, Long plantaId) {
        ProcesoDiario proceso = cargar(procesoDiarioId);
        Calculo c = calcular(proceso);
        if (c.reportes().size() < 2) {
            return null;
        }
        return elegir(c, plantaId).planta().getNombre();
    }

    /** Numero de la ultima hora que si produjo (la barra de almuerzo no cuenta); null si aun no hay ninguna. */
    private static Integer ultimaHora(Resultado r) {
        Integer ultima = null;
        for (AvanceVid.BloqueHora b : r.bloques()) {
            if (!b.todoAlmuerzo() && b.numero() > 0) {
                ultima = b.numero();
            }
        }
        return ultima;
    }

    private static ReporteCalculado elegir(Calculo c, Long plantaId) {
        if (plantaId == null) {
            return c.reportes().get(0);
        }
        return c.reportes().stream()
                .filter(r -> r.planta().getId().equals(plantaId))
                .findFirst()
                .orElseThrow(() -> ResourceNotFoundException.of("Avance de la planta", plantaId));
    }

    private static String nombreProducto(ProcesoDiario proceso) {
        return proceso.getCampana().getProducto().getNombre();
    }

    private static String titulo(ProcesoDiario proceso) {
        Short anio = proceso.getCampana().getAnio();
        return "AVANCE POR HORA DE SELECCIÓN " + nombreProducto(proceso).toUpperCase(Locale.ROOT)
                + (anio != null ? " " + anio : "");
    }

    public static boolean usaPlantillaVid(ProcesoDiario proceso) {
        return proceso.getCampana().getProducto().getPlantillaReporte() == PlantillaReporte.VID;
    }

    // ----------------------------------------------------------------------

    private ProcesoDiario cargar(Long id) {
        ProcesoDiario proceso = procesoDiarioRepository.findById(id)
                .orElseThrow(() -> ResourceNotFoundException.of("ProcesoDiario", id));
        AccesoActual.exigirSede(proceso.getCampana().getSede().getId());
        return proceso;
    }

    private Long principalId(ProcesoDiario proceso) {
        return plantaRepository
                .findFirstBySedeIdAndActivaTrueOrderByOrdenAscIdAsc(proceso.getCampana().getSede().getId())
                .map(PlantaProceso::getId).orElse(null);
    }

    private Calculo calcular(ProcesoDiario proceso) {
        Long procesoId = proceso.getId();
        Long sedeId = proceso.getCampana().getSede().getId();

        List<PlantaProceso> plantas = plantaRepository.findBySedeIdOrderByOrdenAscIdAsc(sedeId).stream()
                .filter(PlantaProceso::isActiva).toList();
        PlantaProceso principal = plantas.get(0);

        List<Corte> cortes = corteRepository.findByProcesoDiarioIdOrderByNumeroCorteAsc(procesoId);
        List<HoraVid> horas = AvanceVid.numerar(cortes.stream().map(c -> mapearHora(c, principal.getId())).toList());
        List<MateriaPrimaPlan> ingresos = materiaPrimaPlanRepository.findByProcesoDiarioIdOrderByOrdenAsc(procesoId);
        ArrastreResponse arrastre = procesoDiarioService.arrastre(procesoId);
        Map<Long, BigDecimal> proyecciones = new HashMap<>();
        proyeccionRepository.findByProcesoDiarioId(procesoId)
                .forEach(p -> proyecciones.put(p.getPlanta().getId(), p.getJabas()));

        List<ReporteCalculado> reportes = new ArrayList<>();
        boolean combinado = plantas.size() == 1 || principal.getLayout() == LayoutAvance.COMBINADO;
        if (combinado) {
            // Un solo avance con todos los modulos (sedes de una planta, o layout combinado del V22).
            BigDecimal ingresoDia = ingresos.stream().map(MateriaPrimaPlan::getJabasPlan)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);
            Contexto ctx = new Contexto(
                    proceso.getFecha(), ingresoDia, arrastre.ingresoAnteriorJabas(), arrastre.acumuladoAnteriorJabas(),
                    proyecciones.get(principal.getId()), proceso.getStockAnteriorJabas(), proceso.getStockAnteriorFecha(),
                    lotes(ingresos, null),
                    arrastre.ingresosAnteriores().stream().map(l -> new Lote(l.fechaCosecha(), l.jabas())).toList());
            reportes.add(new ReporteCalculado(principal, plantas.size() == 1 ? principal.getLayout() : LayoutAvance.COMBINADO,
                    null, horas, AvanceVid.calcular(horas, ctx)));
        } else {
            for (PlantaProceso p : plantas) {
                boolean esPrincipal = p.getId().equals(principal.getId());
                List<HoraVid> horasP = AvanceVid.porPlanta(horas, p.getId());
                boolean trabajo = !horasP.isEmpty()
                        || ingresos.stream().anyMatch(i -> i.getPlanta().getId().equals(p.getId()))
                        || proyecciones.containsKey(p.getId());
                if (!esPrincipal && !trabajo) {
                    continue; // Una planta que hoy no hizo nada no genera avance.
                }
                ArrastreResponse.ArrastrePlanta previo = arrastre.porPlanta().stream()
                        .filter(a -> a.plantaId().equals(p.getId())).findFirst()
                        .orElse(new ArrastreResponse.ArrastrePlanta(p.getId(), BigDecimal.ZERO, BigDecimal.ZERO, List.of()));
                BigDecimal ingresoDia = ingresos.stream().filter(i -> i.getPlanta().getId().equals(p.getId()))
                        .map(MateriaPrimaPlan::getJabasPlan).reduce(BigDecimal.ZERO, BigDecimal::add);

                BigDecimal descuentoDia = BigDecimal.ZERO;
                BigDecimal descuentoAnterior = BigDecimal.ZERO;
                if (esPrincipal && proceso.isDescontarOtrasPlantas()) {
                    // Lo procesado por las demas plantas sale del stock de la principal.
                    for (HoraVid h : horas) {
                        for (ModuloHora m : h.modulos()) {
                            if (!m.planta().principal()) {
                                descuentoDia = descuentoDia.add(m.jabasNz());
                            }
                        }
                    }
                    for (ArrastreResponse.ArrastrePlanta a : arrastre.porPlanta()) {
                        if (!a.plantaId().equals(principal.getId())) {
                            descuentoAnterior = descuentoAnterior.add(a.acumuladoAnteriorJabas());
                        }
                    }
                }
                Contexto ctx = new Contexto(
                        proceso.getFecha(), ingresoDia, previo.ingresoAnteriorJabas(), previo.acumuladoAnteriorJabas(),
                        proyecciones.get(p.getId()),
                        esPrincipal ? proceso.getStockAnteriorJabas() : null,
                        esPrincipal ? proceso.getStockAnteriorFecha() : null,
                        lotes(ingresos, p.getId()),
                        previo.ingresosAnteriores().stream().map(l -> new Lote(l.fechaCosecha(), l.jabas())).toList(),
                        descuentoDia, descuentoAnterior);
                reportes.add(new ReporteCalculado(p, p.getLayout(), "TOTAL " + p.getNombre().toUpperCase(Locale.ROOT),
                        horasP, AvanceVid.calcular(horasP, ctx)));
            }
        }

        List<Advertencia> advertencias = new ArrayList<>(ValidadorAvanceVid.validarHoras(horas));
        for (ReporteCalculado r : reportes) {
            boolean conStock = r.layout() != LayoutAvance.META_PROCESO;
            for (Advertencia a : ValidadorAvanceVid.validarResultado(r.resultado(), conStock)) {
                advertencias.add(reportes.size() > 1
                        ? new Advertencia(a.hora(), a.modulo(), a.codigo(), r.planta().getNombre() + ": " + a.mensaje())
                        : a);
            }
        }
        return new Calculo(proceso, reportes, advertencias);
    }

    /** El ingreso del dia por fecha de cosecha; plantaId null = de todas las plantas. */
    private static List<Lote> lotes(List<MateriaPrimaPlan> ingresos, Long plantaId) {
        return ingresos.stream()
                .filter(i -> plantaId == null || i.getPlanta().getId().equals(plantaId))
                .map(i -> new Lote(i.getFechaCosecha(), i.getJabasPlan()))
                .toList();
    }

    private HoraVid mapearHora(Corte corte, Long principalId) {
        List<CorteDetalle> detalles = new ArrayList<>(corte.getDetalles());
        detalles.sort(Comparator.comparing((CorteDetalle d) -> d.getOrden() == null ? 0 : d.getOrden())
                .thenComparing(d -> d.getId() == null ? 0L : d.getId()));

        Map<Long, CorteMaquina> porMaquina = new LinkedHashMap<>();
        corte.getSupervisores().forEach(cm -> porMaquina.put(cm.getMaquina().getId(), cm));

        List<ModuloHora> modulos = new ArrayList<>();
        for (CorteDetalle d : detalles) {
            CorteMaquina cm = porMaquina.get(d.getMaquina().getId());
            Usuario sup = cm != null ? cm.getSupervisor() : d.getMaquina().getSupervisor();
            modulos.add(new ModuloHora(
                    d.getMaquina().getId(),
                    d.getMaquina().getNombre(),
                    d.getVariedad().getNombre(),
                    d.getEmpacadores() == null ? 0 : d.getEmpacadores(),
                    d.getJabas(),
                    sup != null ? sup.getNombreCompleto() : null,
                    cm != null ? cm.getObservacion() : null,
                    cm != null && cm.isAlmuerzo(),
                    planta(d.getMaquina().getPlanta(), principalId)));
        }
        // Una fila por variedad en el formulario; en el avance, un solo modulo con un solo total.
        modulos = new ArrayList<>(AvanceVid.fusionarPorModulo(modulos));
        return new HoraVid(
                corte.getNumeroCorte(),
                corte.getHoraInicio(),
                corte.getHoraFin(),
                corte.getFechaCosecha(),
                corte.getJabasTotalAjustado(),
                modulos);
    }

    private static Planta planta(PlantaProceso p, Long principalId) {
        return new Planta(p.getId(), p.getNombre(), p.getOrden(), p.getId().equals(principalId));
    }

    /** Fotos del producto: "Vid" -> /reporte/producto-vid.png y producto-vid-izq.png (null si no existen; el reporte las omite). */
    private byte[] leerFoto(String producto, String sufijo) {
        String slug = Normalizer.normalize(producto, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        byte[] foto = leerRecurso(RUTA_FOTO.formatted(slug + sufijo));
        if (foto == null && slug.endsWith("s")) {
            foto = leerRecurso(RUTA_FOTO.formatted(slug.substring(0, slug.length() - 1) + sufijo));
        }
        // Sin foto propia del lado izquierdo, se reutiliza la derecha (o ninguna).
        return foto == null && !sufijo.isEmpty() ? leerFoto(producto, "") : foto;
    }

    private byte[] leerRecurso(String ruta) {
        try (InputStream in = AvanceVidService.class.getResourceAsStream(ruta)) {
            return in == null ? null : in.readAllBytes();
        } catch (IOException e) {
            log.warn("No se pudo leer el recurso {}", ruta, e);
            return null;
        }
    }
}
