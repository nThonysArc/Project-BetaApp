package pe.betaagroindustrial.avance.reporte.vid;

import org.junit.jupiter.api.Test;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Contexto;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Estatus;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.HoraVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Lote;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.LoteIngreso;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ModuloHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Planta;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Resultado;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static pe.betaagroindustrial.avance.reporte.vid.DatosVid.*;

/** Fresco y Congelado como avances separados de un mismo corte. */
class AvancePorPlantaTest {

    static final Planta FRESCO = new Planta(1L, "Fresco", 1, true);
    static final Planta CONGELADO = new Planta(2L, "Congelado", 2, false);

    private static BigDecimal n(long v) {
        return BigDecimal.valueOf(v);
    }

    private static ModuloHora mod(long id, String nombre, int jabas, String sup, Planta planta) {
        return new ModuloHora(id, nombre, "Sweet Globe", 10, n(jabas), sup, null, false, planta);
    }

    /** 1ra hora: Fresco 300 + Congelado 100. 2da hora: solo Fresco 200. 3ra hora: solo Congelado 50. */
    private final List<HoraVid> dia = AvanceVid.numerar(List.of(
            new HoraVid(0, t(8, 0), t(9, 0), D28, null,
                    List.of(mod(1, "MODULO 1", 300, "ANA", FRESCO), mod(5, "CONGELADO 1", 100, "EVA", CONGELADO))),
            new HoraVid(0, t(9, 0), t(10, 0), D28, null, List.of(mod(1, "MODULO 1", 200, "ANA", FRESCO))),
            new HoraVid(0, t(10, 0), t(11, 0), D28, null, List.of(mod(5, "CONGELADO 1", 50, "EVA", CONGELADO)))));

    @Test
    void cadaPlantaSoloVeSusModulosYSusHoras() {
        List<HoraVid> fresco = AvanceVid.porPlanta(dia, 1L);
        List<HoraVid> congelado = AvanceVid.porPlanta(dia, 2L);

        assertEquals(2, fresco.size());
        assertEquals(n(500), fresco.stream().map(HoraVid::total).reduce(BigDecimal.ZERO, BigDecimal::add));
        assertEquals(2, congelado.size());
        assertEquals(n(150), congelado.stream().map(HoraVid::total).reduce(BigDecimal.ZERO, BigDecimal::add));
        // La numeracion es la del corte: Congelado trabajo en la 1ra y la 3ra, y asi lo dice.
        assertEquals(List.of(1, 3), congelado.stream().map(HoraVid::numero).toList());
        assertEquals(List.of(1, 2), fresco.stream().map(HoraVid::numero).toList());
    }

    @Test
    void elTotalAjustadoSoloSeConservaSiTodoElCorteEsDeLaPlanta() {
        List<HoraVid> horas = List.of(
                new HoraVid(1, t(8, 0), t(9, 0), D28, n(999),
                        List.of(mod(1, "MODULO 1", 300, "ANA", FRESCO), mod(5, "CONGELADO 1", 100, "EVA", CONGELADO))),
                new HoraVid(2, t(9, 0), t(10, 0), D28, n(777), List.of(mod(1, "MODULO 1", 200, "ANA", FRESCO))));

        List<HoraVid> fresco = AvanceVid.porPlanta(horas, 1L);

        assertNull(fresco.get(0).totalAjustado(), "el corte mezcla plantas: no se puede repartir el ajuste");
        assertEquals(n(300), fresco.get(0).total());
        assertEquals(n(777), fresco.get(1).totalAjustado());
    }

    @Test
    void elResumenDeSupervisoresDeCongeladoNoIncluyeALosDeFresco() {
        Resultado r = AvanceVid.calcular(AvanceVid.porPlanta(dia, 2L), new Contexto(D28, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));

        assertEquals(1, r.supervisores().size());
        assertEquals("EVA", r.supervisores().get(0).supervisor());
        assertEquals(r.procesadoDia(), r.totalSupervisores());
    }

    // ---- Descuento de Congelado en el stock de Fresco (el interruptor) ----------------------------

    @Test
    void sinDescuentoFrescoNoSeEntera() {
        // Reporte del 04/12: ingreso a Fresco 40,986 y 33,840 procesados; Congelado procesa aparte 7,169.
        List<HoraVid> fresco = List.of(hora(1, t(8, 0), t(9, 0), D28, modulo(1, 10, 33840, "ANA", null)));

        Resultado r = AvanceVid.calcular(fresco, new Contexto(D28, n(40986), BigDecimal.ZERO, BigDecimal.ZERO));

        assertEquals(n(7146), r.stock());
    }

    @Test
    void conDescuentoLoProcesadoEnCongeladoSeRestaDelStockDeFresco() {
        List<HoraVid> fresco = List.of(hora(1, t(8, 0), t(9, 0), D28, modulo(1, 10, 33840, "ANA", null)));
        Contexto ctx = new Contexto(D28, n(50225), BigDecimal.ZERO, BigDecimal.ZERO, null, null, null,
                List.of(new Lote(D28, n(50225))), List.of(), n(7169), BigDecimal.ZERO);

        Resultado r = AvanceVid.calcular(fresco, ctx);

        assertEquals(n(33840), r.procesadoDia(), "PROCESADO sigue siendo solo lo de Fresco");
        assertEquals(n(50225 - 33840 - 7169), r.stock());
    }

    @Test
    void conDescuentoLaFrutaDeCongeladoTambienConsumeLasFechasMasAntiguas() {
        List<HoraVid> fresco = List.of(hora(1, t(8, 0), t(9, 0), D28, modulo(1, 10, 100, "ANA", null)));
        Contexto sin = new Contexto(D28, n(500), BigDecimal.ZERO, BigDecimal.ZERO, null, n(200), D27,
                List.of(new Lote(D28, n(500))), List.of());
        Contexto con = new Contexto(D28, n(500), BigDecimal.ZERO, BigDecimal.ZERO, null, n(200), D27,
                List.of(new Lote(D28, n(500))), List.of(), n(150), BigDecimal.ZERO);

        // Sin descuento: de las 200 de ayer, 100 se procesaron y siguen en STOCK.
        assertEquals(Estatus.STOCK, AvanceVid.calcular(fresco, sin).ingresos().get(0).estatus());
        // Con descuento: 100 de Fresco + 150 de Congelado agotan las 200 de ayer y toman 50 de hoy.
        List<LoteIngreso> ing = AvanceVid.calcular(fresco, con).ingresos();
        assertEquals(Estatus.PROCESADO, ing.get(0).estatus());
        assertEquals(Estatus.STOCK, ing.get(1).estatus());
    }

    @Test
    void elDescuentoDeDiasAnterioresSeDeduceDelHistorial() {
        Contexto ctx = new Contexto(D28, n(0), n(1000), n(300), null, null, null, null, null, BigDecimal.ZERO, n(200));

        Resultado r = AvanceVid.calcular(List.of(), ctx);

        assertEquals(n(500), r.stockAnterior());
    }

    @Test
    void siFrescoQuedaNegativoSeAvisaPeroNoEnCongeladoPorMeta() {
        List<HoraVid> fresco = List.of(hora(1, t(8, 0), t(9, 0), D28, modulo(1, 10, 33840, "ANA", null)));
        Contexto ctx = new Contexto(D28, n(40986), BigDecimal.ZERO, BigDecimal.ZERO, null, null, null,
                List.of(new Lote(D28, n(40986))), List.of(), n(7169), BigDecimal.ZERO);
        Resultado r = AvanceVid.calcular(fresco, ctx);

        assertEquals(n(-23), r.stock());
        assertTrue(ValidadorAvanceVid.validarResultado(r, true).stream()
                .anyMatch(a -> a.codigo().equals(ValidadorAvanceVid.STOCK_NEGATIVO)));
        // Un avance por meta de proceso no maneja stock: nunca avisa de stock negativo.
        assertFalse(ValidadorAvanceVid.validarResultado(r, false).stream()
                .anyMatch(a -> a.codigo().equals(ValidadorAvanceVid.STOCK_NEGATIVO)));
    }

    // ---- Meta de proceso (Congelado) --------------------------------------------------------------

    @Test
    void laMetaDigitadaSeMarcaYSinMetaNo() {
        List<HoraVid> congelado = AvanceVid.porPlanta(dia, 2L);

        Resultado con = AvanceVid.calcular(congelado, new Contexto(D28, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, n(10000)));
        Resultado sin = AvanceVid.calcular(congelado, new Contexto(D28, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));

        assertTrue(con.proyeccionDigitada());
        assertEquals(n(10000), con.proyeccion());
        assertFalse(sin.proyeccionDigitada());
    }
}
