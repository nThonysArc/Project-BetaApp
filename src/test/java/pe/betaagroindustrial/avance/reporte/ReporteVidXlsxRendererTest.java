package pe.betaagroindustrial.avance.reporte;

import org.junit.jupiter.api.Test;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Contexto;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.HoraVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ModuloHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Resultado;

import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

class ReporteVidXlsxRendererTest {

    private static final LocalDate D27 = LocalDate.of(2025, 12, 27);
    private static final LocalDate D28 = LocalDate.of(2025, 12, 28);

    private static ModuloHora mod(long id, int personas, int jabas, String sup, String obs) {
        return new ModuloHora(id, "MODULO " + id, "Sweet Globe", personas, BigDecimal.valueOf(jabas), sup, obs, false);
    }

    private static ModuloHora almuerzo(long id, int personas, String sup) {
        return new ModuloHora(id, "MODULO " + id, "Sweet Globe", personas, BigDecimal.ZERO, sup, null, true);
    }

    private static HoraVid hora(LocalTime ini, LocalTime fin, LocalDate dia, BigDecimal ajustado, ModuloHora... m) {
        return new HoraVid(0, ini, fin, dia, ajustado, List.of(m));
    }

    private static LocalTime t(int h, int m) {
        return LocalTime.of(h, m);
    }

    /** Dia con arrastre (27 y 28), almuerzo de un modulo, almuerzo general, supervisor cambiado y un total ajustado. */
    private static ReporteVidXlsxRenderer.Entrada entradaCompleta() {
        List<HoraVid> horas = AvanceVid.numerar(List.of(
                hora(t(7, 0), t(8, 0), D27, null, mod(1, 10, 500, "ANA", "Arranque"), mod(2, 8, 400, "LUIS", null)),
                hora(t(8, 0), t(9, 0), D27, null, mod(1, 10, 520, "ANA", null), almuerzo(2, 8, "LUIS")),
                hora(t(9, 0), t(10, 0), D28, null, almuerzo(1, 10, "ANA"), almuerzo(2, 8, "LUIS")),
                hora(t(10, 0), t(11, 0), D28, new BigDecimal("1000"), mod(1, 10, 480, "LUIS", "Cambio de supervisor"), mod(2, 8, 450, null, null))));
        Resultado r = AvanceVid.calcular(horas, new Contexto(D28, new BigDecimal("3000"), new BigDecimal("2000"),
                new BigDecimal("1500"), new BigDecimal("3200"), new BigDecimal("500"), D27));
        return new ReporteVidXlsxRenderer.Entrada("AVANCE POR HORA DE SELECCIÓN VID 2025", D28, r, horas, null, null, null);
    }

    private static Map<String, String> descomprimir(byte[] xlsx) throws Exception {
        Map<String, String> partes = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zip.getNextEntry()) != null) {
                partes.put(e.getName(), new String(zip.readAllBytes(), StandardCharsets.UTF_8));
            }
        }
        return partes;
    }

    private static void esXmlValido(String xml) throws Exception {
        try (InputStream in = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8))) {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(in);
        }
    }

    @Test
    void generaUnLibroValidoConTodasSusPartes() throws Exception {
        Map<String, String> partes = descomprimir(ReporteVidXlsxRenderer.renderizar(entradaCompleta()));

        assertThat(partes).containsKeys("[Content_Types].xml", "xl/workbook.xml", "xl/styles.xml", "xl/worksheets/sheet1.xml");
        for (String xml : partes.values()) {
            esXmlValido(xml);
        }
    }

    @Test
    void lasCeldasCombinadasNoSeSuperponen() throws Exception {
        String hoja = descomprimir(ReporteVidXlsxRenderer.renderizar(entradaCompleta())).get("xl/worksheets/sheet1.xml");
        Matcher m = Pattern.compile("<mergeCell ref=\"([A-Z]+)(\\d+):([A-Z]+)(\\d+)\"/>").matcher(hoja);

        List<int[]> rangos = new ArrayList<>();
        while (m.find()) {
            rangos.add(new int[]{col(m.group(1)), Integer.parseInt(m.group(2)), col(m.group(3)), Integer.parseInt(m.group(4))});
        }
        assertThat(rangos).isNotEmpty();
        for (int i = 0; i < rangos.size(); i++) {
            for (int j = i + 1; j < rangos.size(); j++) {
                int[] a = rangos.get(i), b = rangos.get(j);
                boolean solapa = a[0] <= b[2] && b[0] <= a[2] && a[1] <= b[3] && b[1] <= a[3];
                assertThat(solapa).as("combinadas solapadas: %s y %s", java.util.Arrays.toString(a), java.util.Arrays.toString(b)).isFalse();
            }
        }
    }

    @Test
    void losTotalesSonFormulasYElAjusteManualQuedaComoValor() throws Exception {
        String hoja = descomprimir(ReporteVidXlsxRenderer.renderizar(entradaCompleta())).get("xl/worksheets/sheet1.xml");

        assertThat(hoja).contains("<f>SUM(");                 // total por hora
        assertThat(hoja).contains("ROUND(");                  // rend/persona
        assertThat(hoja).contains("SUMIFS(");                 // resumen por supervisor
        // La hora 4 tiene total ajustado (1000) que NO es la suma de sus modulos (930): queda como valor fijo
        assertThat(hoja).contains("<v>1000</v>");
    }

    @Test
    void elCacheDeLasFormulasCoincideConElCalculoDelSistema() throws Exception {
        ReporteVidXlsxRenderer.Entrada e = entradaCompleta();
        String hoja = descomprimir(ReporteVidXlsxRenderer.renderizar(e)).get("xl/worksheets/sheet1.xml");
        Resultado r = e.resultado();

        // procesado = 900 + 520 + 0 + 1000 (ajustado); stock = 500 anterior + 3000 ingreso - procesado
        assertThat(r.procesadoDia()).isEqualByComparingTo("2420");
        assertThat(hoja).contains("<v>" + r.procesadoDia().toPlainString() + "</v>");
        assertThat(hoja).contains("<v>" + r.stock().toPlainString() + "</v>");
    }

    @Test
    void elEstatusDeLosIngresosEsUnaFormulaYCadaPlantaSumaSusFilas() throws Exception {
        AvanceVid.Planta congelado = new AvanceVid.Planta(2L, "Congelado", 2, false);
        List<HoraVid> horas = AvanceVid.numerar(List.of(hora(t(7, 0), t(8, 0), D28, null,
                mod(1, 10, 500, "ANA", null),
                new ModuloHora(5L, "CONGELADO 1", "Sweet Globe", 10, BigDecimal.valueOf(300), "EVA", null, false, congelado))));
        Resultado r = AvanceVid.calcular(horas, new Contexto(D28, new BigDecimal("3000"), BigDecimal.ZERO, BigDecimal.ZERO));

        String hoja = descomprimir(ReporteVidXlsxRenderer.renderizar(new ReporteVidXlsxRenderer.Entrada(
                "AVANCE", D28, r, horas, null, null, null))).get("xl/worksheets/sheet1.xml");

        esXmlValido(hoja);
        assertThat(hoja).contains("&quot;PROCESADO&quot;,&quot;STOCK&quot;").contains("<v>STOCK</v>");
        assertThat(java.util.regex.Pattern.compile("<f>SUM\\(E\\d+:E\\d+\\)</f>").matcher(hoja).results().count())
                .isEqualTo(3); // una por planta y el total del resumen por supervisor
    }

    @Test
    void elAvancePorMetaMuestraLaMetaYLoQueFaltaSinTablaDeIngresos() throws Exception {
        List<HoraVid> horas = AvanceVid.numerar(List.of(hora(t(7, 0), t(8, 0), D28, null, mod(1, 10, 740, "EVA", null))));
        Resultado r = AvanceVid.calcular(horas, new Contexto(D28, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                new BigDecimal("10000")));

        String hoja = descomprimir(ReporteVidXlsxRenderer.renderizar(new ReporteVidXlsxRenderer.Entrada(
                "AVANCE", D28, r, horas, null, null, null,
                pe.betaagroindustrial.avance.planta.LayoutAvance.META_PROCESO, "TOTAL CONGELADO")))
                .get("xl/worksheets/sheet1.xml");

        esXmlValido(hoja);
        assertThat(hoja).contains("PROYECCION DE PROCESO").contains("TOTAL CONGELADO")
                .doesNotContain("ESTATUS").doesNotContain("STOCK TOTAL");
        assertThat(hoja).contains("<v>9260</v>"); // lo que falta para la meta: 10,000 - 740
    }

    @Test
    void sinCortesNoFalla() throws Exception {
        List<HoraVid> horas = List.of();
        Resultado r = AvanceVid.calcular(horas, new Contexto(D28, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO));
        byte[] xlsx = ReporteVidXlsxRenderer.renderizar(
                new ReporteVidXlsxRenderer.Entrada("AVANCE POR HORA DE SELECCIÓN VID", D28, r, horas, null, null, null));

        String hoja = descomprimir(xlsx).get("xl/worksheets/sheet1.xml");
        esXmlValido(hoja);
        assertThat(hoja).contains("SIN CORTES REGISTRADOS");
    }

    private static int col(String letras) {
        int n = 0;
        for (char c : letras.toCharArray()) {
            n = n * 26 + (c - 'A' + 1);
        }
        return n;
    }
}
