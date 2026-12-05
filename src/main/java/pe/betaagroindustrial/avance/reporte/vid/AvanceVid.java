package pe.betaagroindustrial.avance.reporte.vid;

import java.util.Comparator;
import java.util.Objects;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Calculo del "Avance por hora de seleccion" de Vid.
 *
 * Es Java puro (sin Spring ni JPA): recibe datos planos y devuelve el reporte ya
 * calculado. Asi la aritmetica del reporte (acumulados, rendimiento, resumenes) se
 * prueba sin base de datos y vive en UN solo lugar: ni el renderer ni el front
 * vuelven a sumar nada por su cuenta.
 */
public final class AvanceVid {

    private AvanceVid() {
    }

    // ----------------------------------------------------------------------
    // Entrada
    // ----------------------------------------------------------------------

    /** Planta de proceso de un modulo. La principal es la de la sede; las demas se resaltan en el resumen. */
    public record Planta(Long id, String nombre, int orden, boolean principal) {
        public static final Planta UNICA = new Planta(null, "", 0, true);
    }

    /** Lo registrado para un modulo (maquina) en una hora. */
    public record ModuloHora(
            Long maquinaId,
            String modulo,
            String variedad,
            int personas,
            BigDecimal jabas,
            String supervisor,
            String observacion,
            boolean almuerzo,
            Planta planta
    ) {
        public ModuloHora {
            planta = planta == null ? Planta.UNICA : planta;
        }

        /** Modulo de una sede con una sola planta. */
        public ModuloHora(Long maquinaId, String modulo, String variedad, int personas, BigDecimal jabas,
                          String supervisor, String observacion, boolean almuerzo) {
            this(maquinaId, modulo, variedad, personas, jabas, supervisor, observacion, almuerzo, Planta.UNICA);
        }

        public BigDecimal jabasNz() {
            return jabas == null ? BigDecimal.ZERO : jabas;
        }
    }

    /**
     * Un modulo puede pasar dos variedades en la misma hora y se digita una fila por variedad. En el avance es UN
     * solo modulo con UN solo total: jabas sumadas, el mismo equipo (las personas se repiten en cada fila: se toma
     * el mayor, no se suman) y las variedades que si pasaron unidas con "/". Conserva el orden de aparicion.
     */
    public static List<ModuloHora> fusionarPorModulo(List<ModuloHora> filas) {
        Map<Object, List<ModuloHora>> grupos = new LinkedHashMap<>();
        for (ModuloHora m : filas) {
            Object clave = m.maquinaId() != null ? m.maquinaId() : m.modulo();
            grupos.computeIfAbsent(clave, k -> new ArrayList<>()).add(m);
        }
        List<ModuloHora> fusionados = new ArrayList<>();
        for (List<ModuloHora> g : grupos.values()) {
            if (g.size() == 1) {
                fusionados.add(g.get(0));
                continue;
            }
            ModuloHora primero = g.get(0);
            BigDecimal jabas = g.stream().map(ModuloHora::jabasNz).reduce(BigDecimal.ZERO, BigDecimal::add);
            Set<String> variedades = new LinkedHashSet<>();
            for (ModuloHora m : g) {
                if (m.variedad() != null && !m.variedad().isBlank() && m.jabasNz().signum() > 0) {
                    variedades.add(m.variedad().strip());
                }
            }
            String variedad = variedades.isEmpty() ? primero.variedad() : String.join("/", variedades);
            fusionados.add(new ModuloHora(primero.maquinaId(), primero.modulo(), variedad,
                    g.stream().mapToInt(ModuloHora::personas).max().orElse(0), jabas,
                    g.stream().map(ModuloHora::supervisor).filter(x -> x != null && !x.isBlank()).findFirst().orElse(primero.supervisor()),
                    g.stream().map(ModuloHora::observacion).filter(x -> x != null && !x.isBlank()).findFirst().orElse(primero.observacion()),
                    g.stream().anyMatch(ModuloHora::almuerzo), primero.planta()));
        }
        return fusionados;
    }

    /** Una hora (corte). totalAjustado es el ajuste manual del total (null si no hay). */
    public record HoraVid(
            int numero,
            LocalTime inicio,
            LocalTime fin,
            LocalDate fechaCosecha,
            BigDecimal totalAjustado,
            List<ModuloHora> modulos
    ) {
        /** Los modulos quedan agrupados por planta (sin alterar su orden dentro de cada una). */
        public HoraVid {
            modulos = modulos.stream()
                    .sorted(Comparator.<ModuloHora>comparingInt(m -> m.planta().orden())
                            .thenComparingLong(m -> m.planta().id() == null ? 0L : m.planta().id()))
                    .toList();
        }

        public BigDecimal totalCalculado() {
            return modulos.stream().map(ModuloHora::jabasNz).reduce(BigDecimal.ZERO, BigDecimal::add);
        }

        /** Total efectivo: el ajuste manual si existe, si no la suma de los modulos. */
        public BigDecimal total() {
            return totalAjustado != null ? totalAjustado : totalCalculado();
        }

        public long minutos() {
            return Duration.between(inicio, fin).toMinutes();
        }

        public boolean todoAlmuerzo() {
            return !modulos.isEmpty() && modulos.stream().allMatch(ModuloHora::almuerzo);
        }
    }

    /** Jabas de una misma fecha de cosecha. */
    public record Lote(LocalDate fecha, BigDecimal jabas) {
    }

    /**
     * Datos del dia que no salen de los cortes.
     *
     * @param ingresoDia          jabas que ingresaron en este proceso
     * @param ingresoAnterior     jabas ingresadas en los dias previos de la campana
     * @param acumuladoAnterior   jabas procesadas en los dias previos de la campana
     * @param proyeccion          jabas proyectadas para el dia (digitadas con la materia prima); null = no se
     *                            ingreso y el encabezado muestra el ingreso del dia
     * @param stockAnterior       stock digitado a mano que quedo de un dia previo; null = se deduce del historial
     *                            (ingresado - procesado en dias anteriores)
     * @param stockAnteriorFecha  dia al que corresponde ese stock
     * @param ingresosDia         el ingreso de este proceso por fecha de cosecha; null = todo es del dia
     * @param ingresosAnteriores  el ingreso anterior por fecha de cosecha; null = sin detalle
     * @param descuentoOtrasDia   jabas que procesaron HOY las otras plantas y se descuentan de este stock (0 = no
     *                            se descuenta nada: avances independientes)
     * @param descuentoOtrasAnterior lo mismo, de los dias previos de la campana
     */
    public record Contexto(
            LocalDate fechaProceso,
            BigDecimal ingresoDia,
            BigDecimal ingresoAnterior,
            BigDecimal acumuladoAnterior,
            BigDecimal proyeccion,
            BigDecimal stockAnterior,
            LocalDate stockAnteriorFecha,
            List<Lote> ingresosDia,
            List<Lote> ingresosAnteriores,
            BigDecimal descuentoOtrasDia,
            BigDecimal descuentoOtrasAnterior
    ) {
        /** Sin descuento de otras plantas. */
        public Contexto(LocalDate fechaProceso, BigDecimal ingresoDia, BigDecimal ingresoAnterior,
                        BigDecimal acumuladoAnterior, BigDecimal proyeccion, BigDecimal stockAnterior,
                        LocalDate stockAnteriorFecha, List<Lote> ingresosDia, List<Lote> ingresosAnteriores) {
            this(fechaProceso, ingresoDia, ingresoAnterior, acumuladoAnterior, proyeccion, stockAnterior,
                    stockAnteriorFecha, ingresosDia, ingresosAnteriores, null, null);
        }

        /** Sin detalle por fecha de cosecha. */
        public Contexto(LocalDate fechaProceso, BigDecimal ingresoDia, BigDecimal ingresoAnterior,
                        BigDecimal acumuladoAnterior, BigDecimal proyeccion, BigDecimal stockAnterior,
                        LocalDate stockAnteriorFecha) {
            this(fechaProceso, ingresoDia, ingresoAnterior, acumuladoAnterior, proyeccion, stockAnterior,
                    stockAnteriorFecha, null, null);
        }

        /** Sin proyeccion ni stock digitados. */
        public Contexto(LocalDate fechaProceso, BigDecimal ingresoDia, BigDecimal ingresoAnterior,
                        BigDecimal acumuladoAnterior) {
            this(fechaProceso, ingresoDia, ingresoAnterior, acumuladoAnterior, null, null, null);
        }

        /** Con proyeccion pero sin stock digitado. */
        public Contexto(LocalDate fechaProceso, BigDecimal ingresoDia, BigDecimal ingresoAnterior,
                        BigDecimal acumuladoAnterior, BigDecimal proyeccion) {
            this(fechaProceso, ingresoDia, ingresoAnterior, acumuladoAnterior, proyeccion, null, null);
        }

        /**
         * Stock que quedo de dias previos: el digitado a mano manda; si no hay, se deduce del historial
         * (ingresado - procesado - lo que procesaron las otras plantas, si se descuenta).
         */
        BigDecimal stockAnteriorEfectivo() {
            return stockAnterior != null
                    ? stockAnterior
                    : ingresoAnteriorNz().subtract(acumuladoAnteriorNz()).subtract(descuentoOtrasAnteriorNz());
        }

        BigDecimal descuentoOtrasDiaNz() {
            return descuentoOtrasDia == null ? BigDecimal.ZERO : descuentoOtrasDia;
        }

        BigDecimal descuentoOtrasAnteriorNz() {
            return descuentoOtrasAnterior == null ? BigDecimal.ZERO : descuentoOtrasAnterior;
        }

        BigDecimal ingresoDiaNz() {
            return ingresoDia == null ? BigDecimal.ZERO : ingresoDia;
        }

        BigDecimal ingresoAnteriorNz() {
            return ingresoAnterior == null ? BigDecimal.ZERO : ingresoAnterior;
        }

        BigDecimal acumuladoAnteriorNz() {
            return acumuladoAnterior == null ? BigDecimal.ZERO : acumuladoAnterior;
        }
    }

    // ----------------------------------------------------------------------
    // Salida
    // ----------------------------------------------------------------------

    /** rendimiento = jabas / personas redondeado; null si no hay personas. */
    public record FilaModulo(
            String modulo,
            int personas,
            BigDecimal jabas,
            BigDecimal rendimiento,
            String observacion,
            boolean almuerzo
    ) {
    }

    /** Una celda de "TOTAL JABAS POR HORA": abarca {@code filas} filas del bloque desde {@code primeraFila}. */
    public record Subtotal(int primeraFila, int filas, BigDecimal total) {
    }

    public record BloqueHora(
            int numero,
            LocalTime inicio,
            LocalTime fin,
            BigDecimal totalHora,
            BigDecimal acumulado,
            List<FilaModulo> filas,
            List<Subtotal> subtotales
    ) {
        /** Todos los modulos salieron a almorzar: se dibuja la barra "ALMUERZO DEL PERSONAL", sin numero de hora. */
        public boolean todoAlmuerzo() {
            return !filas.isEmpty() && filas.stream().allMatch(FilaModulo::almuerzo);
        }
    }

    public enum Estatus { PROCESADO, STOCK }

    /** Una fila de la tabla de ingresos: lo disponible de una fecha de cosecha al iniciar el dia y su estado. */
    public record LoteIngreso(LocalDate fecha, BigDecimal jabas, Estatus estatus) {
    }

    /** resaltado = el modulo es de una planta distinta de la principal. */
    public record ResumenSupervisor(String supervisor, String modulo, String variedades, BigDecimal jabas,
                                    boolean resaltado) {
    }

    /** deficitAnterior: lo procesado en dias previos por encima de lo ingresado (0 normalmente). */
    public record Resultado(
            List<BloqueHora> bloques,
            BigDecimal proyeccion,
            BigDecimal ingresoDia,
            BigDecimal stockAnterior,
            LocalDate stockAnteriorFecha,
            BigDecimal procesadoDia,
            BigDecimal acumuladoAnterior,
            BigDecimal totalAcumulado,
            BigDecimal stock,
            List<LoteIngreso> ingresos,
            BigDecimal deficitAnterior,
            List<ResumenSupervisor> supervisores,
            BigDecimal totalSupervisores,
            /** true = la proyeccion (o meta) se digito; false = {@code proyeccion} es solo el ingreso del dia. */
            boolean proyeccionDigitada
    ) {
    }

    public static final String SIN_SUPERVISOR = "SIN SUPERVISOR";

    /**
     * Numera las horas de produccion 1, 2, 3... La hora en que TODO el personal almuerza no es produccion:
     * no ocupa numero (queda en 0) y la siguiente hora continua la cuenta.
     */
    public static List<HoraVid> numerar(List<HoraVid> horas) {
        List<HoraVid> out = new ArrayList<>();
        int n = 0;
        for (HoraVid h : horas) {
            int numero = h.todoAlmuerzo() ? 0 : ++n;
            out.add(new HoraVid(numero, h.inicio(), h.fin(), h.fechaCosecha(), h.totalAjustado(), h.modulos()));
        }
        return out;
    }

    /**
     * Las horas de UNA planta: solo sus modulos, y se omiten las horas en que no trabajo. La numeracion es la del
     * corte (las dos plantas dicen "3ra hora" para el mismo corte). El total ajustado a mano es uno por corte y no
     * se puede repartir: solo se conserva si TODOS los modulos del corte son de esta planta; si no, cada planta usa
     * la suma de sus modulos.
     */
    public static List<HoraVid> porPlanta(List<HoraVid> horas, Long plantaId) {
        List<HoraVid> out = new ArrayList<>();
        for (HoraVid h : horas) {
            List<ModuloHora> propios = h.modulos().stream()
                    .filter(m -> Objects.equals(m.planta().id(), plantaId))
                    .toList();
            if (propios.isEmpty()) {
                continue;
            }
            boolean todosPropios = propios.size() == h.modulos().size();
            out.add(new HoraVid(h.numero(), h.inicio(), h.fin(), h.fechaCosecha(),
                    todosPropios ? h.totalAjustado() : null, propios));
        }
        return out;
    }

    // ----------------------------------------------------------------------
    // Calculo
    // ----------------------------------------------------------------------

    public static Resultado calcular(List<HoraVid> horas, Contexto ctx) {
        List<BloqueHora> bloques = new ArrayList<>();
        BigDecimal acumulado = BigDecimal.ZERO;

        for (HoraVid h : horas) {
            acumulado = acumulado.add(h.total());
            List<FilaModulo> filas = h.modulos().stream()
                    .map(m -> new FilaModulo(m.modulo(), m.personas(), m.jabasNz(),
                            rendimiento(m.jabasNz(), m.personas()), m.observacion(), m.almuerzo()))
                    .toList();
            bloques.add(new BloqueHora(h.numero(), h.inicio(), h.fin(), h.total(), acumulado, filas, subtotales(h)));
        }
        BigDecimal procesado = acumulado;

        // Resumen por supervisor + modulo: incluye TODOS los modulos que aparecen.
        Map<String, BigDecimal> jabasSup = new LinkedHashMap<>();
        Map<String, Set<String>> variedadesSup = new LinkedHashMap<>();
        Map<String, String[]> nombres = new LinkedHashMap<>();
        Map<String, Planta> plantas = new LinkedHashMap<>();
        // Las variedades son las del ULTIMO corte que produjo (no las de todo el dia); las jabas, las del dia.
        int ultimaConProduccion = -1;
        for (int i = 0; i < horas.size(); i++) {
            if (horas.get(i).modulos().stream().anyMatch(m -> m.jabasNz().signum() > 0)) {
                ultimaConProduccion = i;
            }
        }
        for (int i = 0; i < horas.size(); i++) {
            for (ModuloHora m : horas.get(i).modulos()) {
                String sup = m.supervisor() == null || m.supervisor().isBlank() ? SIN_SUPERVISOR : m.supervisor().strip();
                String clave = sup + "\u0000" + m.modulo();
                nombres.putIfAbsent(clave, new String[]{sup, m.modulo()});
                plantas.putIfAbsent(clave, m.planta());
                jabasSup.merge(clave, m.jabasNz(), BigDecimal::add);
                Set<String> vars = variedadesSup.computeIfAbsent(clave, k -> new LinkedHashSet<>());
                if (i == ultimaConProduccion && m.variedad() != null && !m.variedad().isBlank() && m.jabasNz().signum() > 0) {
                    for (String v : m.variedad().split("/")) {
                        if (!v.isBlank()) vars.add(v.strip());
                    }
                }
            }
        }
        List<ResumenSupervisor> supervisores = new ArrayList<>();
        BigDecimal totalSup = BigDecimal.ZERO;
        // Primero la planta principal, luego las demas; dentro de cada una, en orden de aparicion.
        List<Map.Entry<String, BigDecimal>> orden = new ArrayList<>(jabasSup.entrySet());
        orden.sort(Comparator.comparingInt(e -> plantas.get(e.getKey()).orden()));
        for (Map.Entry<String, BigDecimal> e : orden) {
            String[] n = nombres.get(e.getKey());
            supervisores.add(new ResumenSupervisor(n[0], n[1], String.join("/", variedadesSup.get(e.getKey())),
                    e.getValue(), !plantas.get(e.getKey()).principal()));
            totalSup = totalSup.add(e.getValue());
        }

        BigDecimal totalAcumulado = ctx.acumuladoAnteriorNz().add(procesado);
        BigDecimal stockAnterior = ctx.stockAnteriorEfectivo();
        BigDecimal stock = stockAnterior.add(ctx.ingresoDiaNz()).subtract(procesado).subtract(ctx.descuentoOtrasDiaNz());
        BigDecimal deficit = stockAnterior.signum() < 0 ? stockAnterior.negate() : BigDecimal.ZERO;

        return new Resultado(
                bloques,
                ctx.proyeccion() != null ? ctx.proyeccion() : ctx.ingresoDiaNz(),
                ctx.ingresoDiaNz(),
                stockAnterior,
                ctx.stockAnterior() != null ? ctx.stockAnteriorFecha() : null,
                procesado,
                ctx.acumuladoAnteriorNz(),
                totalAcumulado,
                stock,
                estatusIngresos(ctx, procesado.add(ctx.descuentoOtrasDiaNz()).add(deficit)),
                deficit,
                supervisores,
                totalSup,
                ctx.proyeccion() != null);
    }

    /**
     * Una celda por planta. Si el total de la hora se ajusto a mano y no coincide con la suma, no se sabe
     * como repartir la diferencia: queda una sola celda con el total ajustado.
     */
    private static List<Subtotal> subtotales(HoraVid h) {
        List<ModuloHora> mods = h.modulos();
        boolean ajustado = h.totalAjustado() != null && h.totalAjustado().compareTo(h.totalCalculado()) != 0;
        if (ajustado || mods.isEmpty()) {
            return List.of(new Subtotal(0, mods.size(), h.total()));
        }
        List<Subtotal> out = new ArrayList<>();
        int desde = 0;
        BigDecimal suma = BigDecimal.ZERO;
        for (int i = 0; i < mods.size(); i++) {
            suma = suma.add(mods.get(i).jabasNz());
            boolean cierra = i == mods.size() - 1
                    || !Objects.equals(mods.get(i).planta().id(), mods.get(i + 1).planta().id());
            if (cierra) {
                out.add(new Subtotal(desde, i - desde + 1, suma));
                desde = i + 1;
                suma = BigDecimal.ZERO;
            }
        }
        // Una sola planta: la celda muestra el total efectivo de la hora.
        return out.size() == 1 ? List.of(new Subtotal(0, mods.size(), h.total())) : out;
    }

    /**
     * Tabla de ingresos: que habia disponible por fecha de cosecha al iniciar el dia (stock previo mas lo que
     * ingreso) y su estado, consumiendo primero la fruta mas antigua.
     *
     * @param porConsumir lo procesado hoy (mas lo de otras plantas si se descuenta, y el deficit anterior si lo hubiera)
     */
    private static List<LoteIngreso> estatusIngresos(Contexto ctx, BigDecimal porConsumir) {
        TreeMap<LocalDate, BigDecimal> disponibles = new TreeMap<>();
        BigDecimal previo = ctx.stockAnteriorEfectivo();
        LocalDate ayer = ctx.fechaProceso().minusDays(1);
        if (previo.signum() > 0) {
            if (ctx.stockAnterior() != null) {
                disponibles.merge(ctx.stockAnteriorFecha() != null ? ctx.stockAnteriorFecha() : ayer, previo, BigDecimal::add);
            } else if (ctx.ingresosAnteriores() != null && !ctx.ingresosAnteriores().isEmpty()) {
                BigDecimal consumido = ctx.acumuladoAnteriorNz().add(ctx.descuentoOtrasAnteriorNz());
                for (Lote l : ordenados(ctx.ingresosAnteriores())) {
                    BigDecimal usa = consumido.min(l.jabas());
                    consumido = consumido.subtract(usa);
                    BigDecimal queda = l.jabas().subtract(usa);
                    if (queda.signum() > 0) {
                        disponibles.merge(l.fecha(), queda, BigDecimal::add);
                    }
                }
            } else {
                disponibles.merge(ayer, previo, BigDecimal::add);
            }
        }
        List<Lote> hoy = ctx.ingresosDia() != null
                ? ctx.ingresosDia()
                : List.of(new Lote(ctx.fechaProceso(), ctx.ingresoDiaNz()));
        for (Lote l : hoy) {
            if (l.jabas() != null && l.jabas().signum() > 0) {
                disponibles.merge(l.fecha(), l.jabas(), BigDecimal::add);
            }
        }

        List<LoteIngreso> out = new ArrayList<>();
        BigDecimal pendiente = porConsumir;
        for (Map.Entry<LocalDate, BigDecimal> e : disponibles.entrySet()) {
            BigDecimal usa = pendiente.max(BigDecimal.ZERO).min(e.getValue());
            pendiente = pendiente.subtract(usa);
            out.add(new LoteIngreso(e.getKey(), e.getValue(),
                    usa.compareTo(e.getValue()) >= 0 ? Estatus.PROCESADO : Estatus.STOCK));
        }
        return out;
    }

    private static List<Lote> ordenados(List<Lote> lotes) {
        return lotes.stream().sorted(Comparator.comparing(Lote::fecha)).toList();
    }

    /** Rend/persona SIEMPRE se calcula (jabas / personas); nunca se digita. */
    static BigDecimal rendimiento(BigDecimal jabas, int personas) {
        if (personas <= 0) {
            return null;
        }
        return jabas.divide(BigDecimal.valueOf(personas), 0, RoundingMode.HALF_UP);
    }
}
