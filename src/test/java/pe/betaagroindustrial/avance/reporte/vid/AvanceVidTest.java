package pe.betaagroindustrial.avance.reporte.vid;

import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.BloqueHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Estatus;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Lote;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.LoteIngreso;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ModuloHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Planta;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Subtotal;
import org.junit.jupiter.api.Test;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Contexto;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.HoraVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Resultado;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static pe.betaagroindustrial.avance.reporte.vid.DatosVid.*;

class AvanceVidTest {

    private static BigDecimal n(long v) {
        return BigDecimal.valueOf(v);
    }

    private static Contexto ctx(long ingresoDia, long ingresoAnterior, long acumuladoAnterior) {
        return new Contexto(D28, n(ingresoDia), n(ingresoAnterior), n(acumuladoAnterior));
    }

    private final List<HoraVid> dosHoras = List.of(
            hora(1, t(8, 0), t(9, 0), D27, modulo(1, 10, 100, "ANA", null), modulo(2, 5, 50, "LUIS", null)),
            hora(2, t(9, 0), t(10, 0), D28, modulo(1, 10, 120, "ANA", null), modulo(2, 5, 30, "LUIS", null)));

    @Test
    void acumuladoCrecePorHoraYElTotalCoincideConLaSumaDeModulos() {
        Resultado r = AvanceVid.calcular(dosHoras, ctx(0, 0, 0));

        assertEquals(n(150), r.bloques().get(0).totalHora());
        assertEquals(n(150), r.bloques().get(0).acumulado());
        assertEquals(n(150), r.bloques().get(1).totalHora());
        assertEquals(n(300), r.bloques().get(1).acumulado());
        assertEquals(n(300), r.procesadoDia());
    }

    @Test
    void rendimientoSiempreEsJabasEntrePersonas() {
        Resultado r = AvanceVid.calcular(dosHoras, ctx(0, 0, 0));

        assertEquals(n(10), r.bloques().get(0).filas().get(0).rendimiento());
        assertEquals(n(10), r.bloques().get(0).filas().get(1).rendimiento());
        assertEquals(n(12), r.bloques().get(1).filas().get(0).rendimiento());
        assertEquals(n(6), r.bloques().get(1).filas().get(1).rendimiento());
    }

    @Test
    void sinPersonasNoHayRendimiento() {
        List<HoraVid> horas = List.of(hora(1, t(8, 0), t(9, 0), D28, modulo(1, 0, 40, "ANA", null)));

        assertNull(AvanceVid.calcular(horas, ctx(0, 0, 0)).bloques().get(0).filas().get(0).rendimiento());
    }

    @Test
    void elResumenPorSupervisorIncluyeTodosLosModulosYCuadraConElTotal() {
        // El Excel original omitia el ultimo modulo y el resumen no sumaba el total.
        List<HoraVid> horas = List.of(hora(1, t(8, 0), t(9, 0), D28,
                modulo(1, 10, 100, "ANA", null), modulo(2, 5, 50, "LUIS", null), modulo(5, 4, 320, "LUIS", null)));

        Resultado r = AvanceVid.calcular(horas, ctx(0, 0, 0));

        assertEquals(3, r.supervisores().size());
        assertEquals(n(470), r.totalSupervisores());
        assertEquals(r.procesadoDia(), r.totalSupervisores());
    }

    @Test
    void unModuloSinSupervisorApareceComoSinSupervisorEnVezDeDesaparecer() {
        List<HoraVid> horas = List.of(hora(1, t(8, 0), t(9, 0), D28, modulo(1, 10, 100, null, null)));

        assertEquals(AvanceVid.SIN_SUPERVISOR, AvanceVid.calcular(horas, ctx(0, 0, 0)).supervisores().get(0).supervisor());
    }

    @Test
    void elResumenMuestraSoloLasVariedadesDelUltimoCorteQueProdujo() {
        List<HoraVid> horas = List.of(
                hora(1, t(8, 0), t(9, 0), D28, new AvanceVid.ModuloHora(1L, "MODULO 1", "Sweet Globe", 10, n(100), "ANA", null, false)),
                hora(2, t(9, 0), t(10, 0), D28, new AvanceVid.ModuloHora(1L, "MODULO 1", "Timco", 10, n(100), "ANA", null, false)));

        AvanceVid.ResumenSupervisor r = AvanceVid.calcular(horas, ctx(0, 0, 0)).supervisores().get(0);
        assertEquals("Timco", r.variedades());
        assertEquals(n(200), r.jabas()); // las jabas siguen siendo las del dia
    }

    @Test
    void dosVariedadesEnLaMismaHoraSeUnenConBarraYElModuloLlevaUnSoloTotal() {
        List<AvanceVid.ModuloHora> filas = AvanceVid.fusionarPorModulo(List.of(
                new AvanceVid.ModuloHora(1L, "MODULO 1", "Sweet Globe", 20, n(300), "ANA", null, false),
                new AvanceVid.ModuloHora(1L, "MODULO 1", "Timco", 20, n(200), "ANA", "fin de proceso", false),
                new AvanceVid.ModuloHora(2L, "MODULO 2", "Timco", 15, n(100), "LUIS", null, false)));

        assertEquals(2, filas.size());
        assertEquals(n(500), filas.get(0).jabas());
        assertEquals(20, filas.get(0).personas()); // el mismo equipo: no se suma
        assertEquals("Sweet Globe/Timco", filas.get(0).variedad());
        assertEquals("fin de proceso", filas.get(0).observacion());

        List<HoraVid> horas = List.of(
                hora(1, t(8, 0), t(9, 0), D28, new AvanceVid.ModuloHora(1L, "MODULO 1", "Sweet Globe", 20, n(400), "ANA", null, false)),
                hora(2, t(9, 0), t(10, 0), D28, filas.toArray(new AvanceVid.ModuloHora[0])));
        Resultado r = AvanceVid.calcular(horas, ctx(0, 0, 0));
        assertEquals(n(600), r.bloques().get(1).totalHora());
        assertEquals(2, r.bloques().get(1).filas().size());
        assertEquals("Sweet Globe/Timco", r.supervisores().get(0).variedades());
        assertEquals("Timco", r.supervisores().get(1).variedades());
    }

    @Test
    void unModuloQueNoTrabajoEnElUltimoCorteNoMuestraVariedades() {
        List<HoraVid> horas = List.of(
                hora(1, t(8, 0), t(9, 0), D28,
                        new AvanceVid.ModuloHora(1L, "MODULO 1", "Sweet Globe", 10, n(100), "ANA", null, false),
                        new AvanceVid.ModuloHora(2L, "MODULO 2", "Timco", 10, n(100), "LUIS", null, false)),
                hora(2, t(9, 0), t(10, 0), D28,
                        new AvanceVid.ModuloHora(1L, "MODULO 1", "Sweet Globe", 10, n(100), "ANA", null, false)));

        Resultado r = AvanceVid.calcular(horas, ctx(0, 0, 0));
        assertEquals("Sweet Globe", r.supervisores().get(0).variedades());
        assertEquals("", r.supervisores().get(1).variedades());
    }

    @Test
    void totalAcumuladoYStockUsanLosDiasAnterioresDeLaCampana() {
        // ingreso del dia 1000 + 500 de dias previos; procesado hoy 300 + 200 previo.
        Resultado r = AvanceVid.calcular(dosHoras, ctx(1000, 500, 200));

        assertEquals(n(1000), r.proyeccion());
        assertEquals(n(200), r.acumuladoAnterior());
        assertEquals(n(500), r.totalAcumulado());
        assertEquals(n(1000), r.stock()); // 500 + 1000 - 500
    }

    @Test
    void laHoraEnQueTodoElPersonalAlmuerzaNoOcupaNumeroYLaSiguienteContinuaLaCuenta() {
        List<HoraVid> horas = AvanceVid.numerar(List.of(
                hora(1, t(8, 0), t(9, 0), D28, modulo(1, 10, 100, "ANA", null)),
                hora(2, t(9, 0), t(10, 0), D28, almuerzo(1, 10), almuerzo(2, 10)),
                hora(3, t(10, 0), t(11, 0), D28, modulo(1, 10, 120, "ANA", null))));

        assertEquals(List.of(1, 0, 2), horas.stream().map(HoraVid::numero).toList());
    }

    @Test
    void unModuloEnAlmuerzoNoHaceDeLaHoraUnaBarraPeroSiLaHoraEntera() {
        Resultado r = AvanceVid.calcular(List.of(
                hora(1, t(8, 0), t(9, 0), D28, almuerzo(1, 10), modulo(2, 10, 100, "ANA", null)),
                hora(2, t(9, 0), t(10, 0), D28, almuerzo(1, 10), almuerzo(2, 10))), ctx(1000, 0, 0));

        assertEquals(false, r.bloques().get(0).todoAlmuerzo());
        assertEquals(true, r.bloques().get(1).todoAlmuerzo());
        assertEquals(n(100), r.procesadoDia()); // el almuerzo no suma produccion
    }

    @Test
    void elStockDigitadoAManoReemplazaAlDeducidoDelHistorial() {
        // El historial diria 500 - 200 = 300, pero el supervisor digito 700 (del 03/11): manda lo digitado.
        LocalDate fecha = LocalDate.of(2026, 11, 4);
        Contexto c = new Contexto(fecha, n(1000), n(500), n(200), null, n(700), fecha.minusDays(1));
        Resultado r = AvanceVid.calcular(dosHoras, c);

        assertEquals(n(700), r.stockAnterior());
        assertEquals(fecha.minusDays(1), r.stockAnteriorFecha());
        assertEquals(n(1000), r.ingresoDia());
        assertEquals(n(1400), r.stock()); // 700 + 1000 - 300 procesado hoy
    }

    @Test
    void sinStockDigitadoSeDeduceDelHistorialYNoLlevaFecha() {
        Resultado r = AvanceVid.calcular(dosHoras, ctx(1000, 500, 200));

        assertEquals(n(300), r.stockAnterior());
        assertNull(r.stockAnteriorFecha());
    }

    @Test
    void elStockDeDiasPreviosQuedaSeparadoDelIngresoDelDia() {
        // Ayer ingresaron 500 y se procesaron 200: quedan 300 de stock. Hoy ingresan 1000 y se procesan 300.
        Resultado r = AvanceVid.calcular(dosHoras, ctx(1000, 500, 200));

        assertEquals(n(300), r.stockAnterior());
        assertEquals(n(1000), r.ingresoDia());
        assertEquals(r.stock(), r.stockAnterior().add(r.ingresoDia()).subtract(r.procesadoDia()));
    }

    @Test
    void unTotalAjustadoManualMandaSobreLaSumaDeModulos() {
        HoraVid ajustada = new HoraVid(1, t(8, 0), t(9, 0), D28, n(999), List.of(modulo(1, 10, 100, "ANA", null)));

        Resultado r = AvanceVid.calcular(List.of(ajustada), ctx(0, 0, 0));

        assertEquals(n(999), r.procesadoDia());
        assertEquals(n(100), r.totalSupervisores());
    }

    @Test
    void laProyeccionDigitadaSeMuestraAparteDelIngreso() {
        Contexto ctx = new Contexto(D28, n(4529), BigDecimal.ZERO, BigDecimal.ZERO, n(4000));
        Resultado r = AvanceVid.calcular(List.of(), ctx);
        assertEquals(0, n(4000).compareTo(r.proyeccion()), "la proyeccion es la digitada, no el ingreso");
        assertEquals(0, n(4529).compareTo(r.stock()), "el stock sigue saliendo del ingreso real");
    }

    @Test
    void sinProyeccionDigitadaSeUsaElIngresoDelDia() {
        Contexto ctx = new Contexto(D28, n(4529), BigDecimal.ZERO, BigDecimal.ZERO);
        Resultado r = AvanceVid.calcular(List.of(), ctx);
        assertEquals(0, n(4529).compareTo(r.proyeccion()));
    }

    // ---- Plantas de proceso -------------------------------------------------------------

    private static final Planta FRESCO = new Planta(1L, "Fresco", 1, true);
    private static final Planta CONGELADO = new Planta(2L, "Congelado", 2, false);

    private static ModuloHora en(Planta planta, long id, int jabas, String supervisor) {
        return new ModuloHora(id, "MODULO " + id, "Sweet Globe", 10, n(jabas), supervisor, null, false, planta);
    }

    /** La ultima hora del avance del 26/11/2026: Fresco 3812, Congelado 1400. */
    private static HoraVid horaConDosPlantas(BigDecimal ajustado) {
        return new HoraVid(1, t(14, 10), t(15, 10), D28, ajustado, List.of(
                en(CONGELADO, 5, 800, "ELVIRA"), en(FRESCO, 1, 1480, "MAIZA"), en(FRESCO, 2, 1287, "NATIVIDAD"),
                en(CONGELADO, 6, 600, "AYDEE"), en(FRESCO, 3, 400, "ANTONI"), en(FRESCO, 4, 645, "MARIA")));
    }

    @Test
    void cadaPlantaSumaPorSeparadoYElAcumuladoEsUnoSolo() {
        BloqueHora b = AvanceVid.calcular(List.of(horaConDosPlantas(null)), ctx(0, 0, 0)).bloques().get(0);

        assertEquals(List.of(new Subtotal(0, 4, n(3812)), new Subtotal(4, 2, n(1400))), b.subtotales());
        assertEquals(n(5212), b.totalHora());
        assertEquals(n(5212), b.acumulado());
        assertEquals(List.of("MODULO 1", "MODULO 2", "MODULO 3", "MODULO 4", "MODULO 5", "MODULO 6"),
                b.filas().stream().map(AvanceVid.FilaModulo::modulo).toList());
    }

    @Test
    void conTotalAjustadoLaHoraMuestraUnaSolaCelda() {
        BloqueHora b = AvanceVid.calcular(List.of(horaConDosPlantas(n(5000))), ctx(0, 0, 0)).bloques().get(0);

        assertEquals(List.of(new Subtotal(0, 6, n(5000))), b.subtotales());
        assertEquals(n(5000), b.acumulado());
    }

    @Test
    void elResumenPorSupervisorDejaAlFinalYResaltaLasOtrasPlantas() {
        Resultado r = AvanceVid.calcular(List.of(horaConDosPlantas(null)), ctx(0, 0, 0));

        assertEquals(List.of(false, false, false, false, true, true),
                r.supervisores().stream().map(AvanceVid.ResumenSupervisor::resaltado).toList());
    }

    // ---- Tabla de ingresos por fecha de cosecha ------------------------------------------

    private static Resultado conIngresos(long procesado, Contexto c) {
        return AvanceVid.calcular(List.of(hora(1, t(8, 0), t(9, 0), D28, modulo(1, 10, (int) procesado, "ANA", null))), c);
    }

    @Test
    void seConsumePrimeroLaFrutaMasAntigua() {
        // Reporte del 26/11: quedaban 1879 del 25, ingresaron 27567 y se procesaron 16187.
        LocalDate hoy = LocalDate.of(2026, 11, 26);
        Resultado r = conIngresos(16187, new Contexto(hoy, n(27567), BigDecimal.ZERO, BigDecimal.ZERO, n(70000),
                n(1879), hoy.minusDays(1)));

        assertEquals(List.of(
                new LoteIngreso(hoy.minusDays(1), n(1879), Estatus.PROCESADO),
                new LoteIngreso(hoy, n(27567), Estatus.STOCK)), r.ingresos());
        assertEquals(n(13259), r.stock());
    }

    @Test
    void sinStockDigitadoLosLotesAnterioresMuestranSuSaldo() {
        LocalDate ayer = D28.minusDays(1);
        // Antes ingresaron 100 (dia -2) y 300 (ayer) y se procesaron 150: quedan 250 de ayer.
        Contexto c = new Contexto(D28, n(500), n(400), n(150), null, null, null,
                List.of(new Lote(D28, n(500))),
                List.of(new Lote(ayer.minusDays(1), n(100)), new Lote(ayer, n(300))));

        Resultado r = conIngresos(250, c);

        assertEquals(List.of(
                new LoteIngreso(ayer, n(250), Estatus.PROCESADO),
                new LoteIngreso(D28, n(500), Estatus.STOCK)), r.ingresos());
        assertEquals(n(500), r.stock());
    }

    @Test
    void losIngresosDelProcesoSeAgrupanPorFechaDeCosecha() {
        Contexto c = new Contexto(D28, n(600), BigDecimal.ZERO, BigDecimal.ZERO, null, null, null,
                List.of(new Lote(D28, n(200)), new Lote(D27, n(100)), new Lote(D28, n(300)), new Lote(D27, n(0))),
                List.of());

        Resultado r = conIngresos(99, c);

        assertEquals(List.of(
                new LoteIngreso(D27, n(100), Estatus.STOCK),
                new LoteIngreso(D28, n(500), Estatus.STOCK)), r.ingresos());
    }

    @Test
    void siAntesSeProcesoMasDeLoIngresadoElDeficitSeDescuentaDeLoDeHoy() {
        Resultado r = conIngresos(300, ctx(1000, 200, 900));

        assertEquals(n(700), r.deficitAnterior());
        assertEquals(List.of(new LoteIngreso(D28, n(1000), Estatus.PROCESADO)), r.ingresos());
        assertEquals(n(0), r.stock());
    }
}
