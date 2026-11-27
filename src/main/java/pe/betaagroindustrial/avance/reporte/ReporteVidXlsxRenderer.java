package pe.betaagroindustrial.avance.reporte;

import pe.betaagroindustrial.avance.reporte.XlsxMinimo.Estilo;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.BloqueHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.FilaModulo;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.HoraVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ModuloHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ProcesadoDia;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Resultado;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ResumenSupervisor;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static pe.betaagroindustrial.avance.reporte.XlsxMinimo.ref;

/**
 * Exporta el "Avance por hora de seleccion" de Vid a un libro de Excel con el mismo diseno que la
 * imagen (guinda, bloques por hora, cuadros de PROCESADO, resumen por supervisor).
 *
 * Los datos base (personas, jabas por modulo, proyeccion, ingreso, stock anterior) son valores
 * editables; todo lo calculado (rend/persona, total por hora, acumulado, pie de totales, PROCESADO,
 * STOCK y el resumen por supervisor) son FORMULAS: se corrige un dato en Excel y todo se recalcula.
 * Si el sistema tiene un total de hora ajustado a mano que no coincide con la suma de los modulos,
 * esa celda queda como valor fijo (igual que en el Excel de Arandano).
 *
 * Los numeros ya vienen calculados en {@link Resultado}; aqui solo se ubican en celdas y se les pone
 * su formula equivalente, con el resultado en cache para que se vea bien aun antes de recalcular.
 * La columna K (SUPERVISOR) es de control: permite que el resumen por supervisor sea una formula
 * (SUMIFS por modulo + supervisor) y no un numero pegado.
 */
public final class ReporteVidXlsxRenderer {

    /** logo y fotos son opcionales (null = se omiten). {@code horas} debe venir en el mismo orden que los bloques. */
    public record Entrada(
            String titulo,
            LocalDate fechaProceso,
            Resultado resultado,
            List<HoraVid> horas,
            byte[] logo,
            byte[] fotoIzquierda,
            byte[] fotoDerecha
    ) {
    }

    /** Ampliacion respecto a la imagen: en Excel se lee mejor mas grande. */
    private static final double S = 1.4;

    /** Anchos (unidades de la plantilla): margen | HORA | MODULO | PERSONAS | JABAS/HORA | TOTAL | ACUM | REND | OBS(2). */
    private static final double[] ANCHOS = {51, 48.5, 70, 89.5, 73.5, 79, 80, 69.5, 90.5, 108.5};
    /** x (en el lienzo de la imagen) donde empieza la columna A: sirve para ubicar logo y fotos. */
    private static final double X0 = 20;
    private static final int A = 0, HORA = 1, MODULO = 2, PERSONAS = 3, JABAS = 4, TOTAL = 5, ACUM = 6,
            REND = 7, OBS1 = 8, OBS2 = 9, SUP = 10;

    private static final double ALTO_ENCABEZADO = 30, ALTO_FILA = 33, MIN_BLOQUE = 38.5, LINEA_OBS = 10.8, ALTO_IND = 13.5;
    /** Caracteres que caben por linea en la celda de observaciones (estimado, para dar altura a la fila). */
    private static final int CARACTERES_OBS = 52;

    private static final String GUINDA = "B81134", GUINDA_OSCURO = "AC1031", ROSA = "F7E9EC", ROSA_FUERTE = "ECC8D0",
            LINEA = "343434", NEGRO = "000000", BLANCO = "FFFFFF", GRIS = "7F7F7F";

    private static final String[] MESES = {"Ene", "Feb", "Mar", "Abr", "May", "Jun", "Jul", "Ago", "Sep", "Oct", "Nov", "Dic"};

    private ReporteVidXlsxRenderer() {
    }

    private static double alto(double unidades) {
        return unidades * 0.75 * S;
    }

    private static double pt(double tam) {
        return Math.max(5, Math.round(tam * 2) / 2.0);
    }

    private static String abs(int fila, int col) {
        String a = ref(fila, col);
        int i = 0;
        while (i < a.length() && Character.isLetter(a.charAt(i))) i++;
        return "$" + a.substring(0, i) + "$" + a.substring(i);
    }

    private static double d(BigDecimal v) {
        return v == null ? 0 : v.doubleValue();
    }

    private static boolean igual(BigDecimal a, BigDecimal b) {
        return a.subtract(b).abs().compareTo(new BigDecimal("0.005")) < 0;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    public static byte[] renderizar(Entrada e) {
        Resultado r = e.resultado();
        XlsxMinimo x = new XlsxMinimo("Avance");

        for (int i = 0; i < ANCHOS.length; i++) {
            x.anchoCol(i, ANCHOS[i] * S / 7);
        }
        x.anchoCol(SUP, 17);

        // ---------------------------------------------------------------- estilos
        int sTitulo = x.estilo(est(15, true, NEGRO, null, null, "center", false, null));
        int sEtiq = x.estilo(est(8.5, true, NEGRO, null, null, "left", false, null));
        int sFecha = x.estilo(est(8.3, true, NEGRO, BLANCO, NEGRO, "center", false, null));
        int sIndEtiq = x.estilo(est(8, true, BLANCO, GUINDA, LINEA, "center", false, null));
        int sIndVal = x.estilo(est(8, true, NEGRO, BLANCO, LINEA, "center", false, "0"));
        int sIndValMiles = x.estilo(est(8, true, NEGRO, BLANCO, LINEA, "center", false, "#,##0"));
        int sIndTxt = x.estilo(est(8, true, NEGRO, BLANCO, LINEA, "center", false, null));
        int sEnc = x.estilo(est(7.5, true, BLANCO, GUINDA, GUINDA, "center", true, null));

        int sNumHora = x.estilo(est(9, true, NEGRO, null, null, "center", false, null));
        int sHora = x.estilo(est(7.5, true, NEGRO, ROSA, LINEA, "center", true, null));
        int sTxt = x.estilo(est(7.5, false, NEGRO, ROSA, LINEA, "center", false, null));
        int sEntero = x.estilo(est(7.5, false, NEGRO, ROSA, LINEA, "center", false, "0"));
        int sMiles = x.estilo(est(7.5, false, NEGRO, ROSA, LINEA, "center", false, "#,##0"));
        int sObs = x.estilo(est(6.5, false, NEGRO, ROSA, LINEA, "center", true, null));
        int sAlmuerzo = x.estilo(est(7.5, true, NEGRO, ROSA, LINEA, "center", true, null));
        int sAlmuerzoGeneral = x.estilo(est(8.5, true, NEGRO, ROSA, LINEA, "center", true, null));
        int sControl = x.estilo(est(6, false, GRIS, null, null, "left", false, null));

        int sPieEtiq = x.estilo(est(8, true, BLANCO, GUINDA_OSCURO, LINEA, "center", false, null));
        int sPieVal = x.estilo(est(8, true, BLANCO, GUINDA_OSCURO, LINEA, "center", false, "#,##0"));

        int sSupNom = x.estilo(est(6.5, true, NEGRO, ROSA, LINEA, "center", true, null));
        int sSupMod = x.estilo(est(7.5, false, NEGRO, ROSA, NEGRO, "center", false, null));
        int sSupVar = x.estilo(est(6.5, true, NEGRO, ROSA_FUERTE, LINEA, "center", true, null));
        int sSupJab = x.estilo(est(7.5, false, NEGRO, ROSA, LINEA, "center", false, "0"));
        int sSupEtiq = x.estilo(est(6.5, true, NEGRO, ROSA, LINEA, "center", false, null));
        int sSupTotJab = x.estilo(est(7, false, NEGRO, ROSA, LINEA, "center", false, "0"));

        int sBarra = x.estilo(est(8, true, BLANCO, GUINDA, LINEA, "left", false, null));
        int sDiaEtiq = x.estilo(est(6.5, true, BLANCO, GUINDA, LINEA, "center", true, null));
        int sDiaVal = x.estilo(est(7.5, false, NEGRO, BLANCO, LINEA, "center", false, "#,##0"));
        int sDiaJabas = x.estilo(est(7.5, false, NEGRO, BLANCO, LINEA, "center", false, null));
        int sDiaTotVal = x.estilo(est(8, true, BLANCO, GUINDA, LINEA, "center", false, "#,##0"));
        int sDiaTotJabas = x.estilo(est(8, false, BLANCO, GUINDA, LINEA, "center", false, null));

        // ---------------------------------------------------------------- encabezado superior
        int row = 0;
        x.altoFila(row, alto(70));
        x.combinar(row, HORA, row, OBS2, sTitulo);
        x.texto(row, HORA, e.titulo() == null ? "" : e.titulo().toUpperCase(Locale.forLanguageTag("es-PE")), sTitulo);
        imagen(x, e.logo(), 26, 8, 102, 48);
        imagen(x, e.fotoIzquierda(), 140, 8, 60, 52);
        imagen(x, e.fotoDerecha(), 668, 6, 62, 52);
        row++;
        x.altoFila(row, alto(7));
        row++;
        double y = 77;

        // ---------------------------------------------------------------- indicadores (arriba a la derecha)
        int filaProy = row;
        indicador(x, row++, "PROYECCION", sIndEtiq, sIndTxt);
        x.numero(filaProy, OBS1, d(r.proyeccion()), sIndVal);
        y += ALTO_IND;

        int filaStockAnt = -1;
        if (r.stockAnterior().signum() > 0) {
            filaStockAnt = row;
            indicador(x, row, r.stockAnteriorFecha() == null ? "STOCK ANTERIOR" : "STOCK ANTERIOR " + fechaCorta(r.stockAnteriorFecha()),
                    sIndEtiq, sIndTxt);
            x.numero(row, OBS1, d(r.stockAnterior()), sIndVal);
            row++;
            y += ALTO_IND;
        }

        int filaIngreso = row;
        indicador(x, row, "INGRESO HASTA EL MOMENTO", sIndEtiq, sIndTxt);
        x.numero(row, OBS1, d(r.ingresoDia()), sIndVal);
        row++;
        y += ALTO_IND;

        if (conArrastre(r)) {
            List<ProcesadoDia> dias = new ArrayList<>(r.porDia());
            dias.sort((a, b) -> b.fecha().compareTo(a.fecha()));
            for (ProcesadoDia dia : dias) {
                if (dia.jabas().signum() == 0) {
                    continue;
                }
                indicador(x, row, fechaCorta(dia.fecha()), sIndEtiq, sIndTxt);
                x.numero(row, OBS1, d(dia.jabas()), sIndVal);
                row++;
                y += ALTO_IND;
            }
        }

        x.altoFila(row, alto(5));
        row++;
        y += 5;
        int filaProc = row;
        indicador(x, row, "PROCESADO", sIndEtiq, sIndTxt);
        row++;
        y += ALTO_IND;

        x.altoFila(row, alto(5));
        row++;
        y += 5;
        int filaStock = row;
        indicador(x, row, "STOCK TOTAL", sIndEtiq, sIndTxt);
        row++;
        y += ALTO_IND;

        // FECHA PROCESO, a la izquierda de la primera fila de indicadores
        x.combinar(filaProy, A, filaProy, HORA, sEtiq);
        x.texto(filaProy, A, "FECHA PROCESO:", sEtiq);
        x.texto(filaProy, MODULO, fechaLarga(e.fechaProceso()), sFecha);

        double yTabla = Math.max(166, y + 28);
        if (yTabla - y > 0.5) {
            x.altoFila(row, alto(yTabla - y));
            row++;
        }

        // ---------------------------------------------------------------- tabla
        x.altoFila(row, alto(ALTO_ENCABEZADO));
        String[] enc = {"HORA", "MODULO", "PERSONAS", "JABAS / HORA", "TOTAL JABAS\nPOR HORA", "ACUMULADO", "REND/\nPERSONA"};
        for (int i = 0; i < enc.length; i++) {
            x.texto(row, HORA + i, enc[i], sEnc);
        }
        x.combinar(row, OBS1, row, OBS2, sEnc);
        x.texto(row, OBS1, "OBSERVACIONES", sEnc);
        x.texto(row, SUP, "SUPERVISOR", sControl);
        row++;

        int tIni = row;
        if (r.bloques().isEmpty()) {
            x.altoFila(row, alto(34));
            x.combinar(row, HORA, row, OBS2, sAlmuerzoGeneral);
            x.texto(row, HORA, "SIN CORTES REGISTRADOS", sAlmuerzoGeneral);
            row++;
        }

        int ultTop = -1;          // ultima hora de PRODUCCION (la barra de almuerzo no cuenta)
        BigDecimal ultTotal = BigDecimal.ZERO;
        String refAcumPrev = null;

        for (int i = 0; i < r.bloques().size(); i++) {
            BloqueHora b = r.bloques().get(i);
            HoraVid h = i < e.horas().size() ? e.horas().get(i) : null;

            if (b.todoAlmuerzo()) {
                List<String> lineas = new ArrayList<>();
                lineas.add("ALMUERZO DE PERSONAL");
                for (FilaModulo f : b.filas()) {
                    if (f.observacion() != null && !f.observacion().isBlank() && !lineas.contains(f.observacion().strip())) {
                        lineas.add(f.observacion().strip());
                    }
                }
                x.altoFila(row, alto(Math.max(MIN_BLOQUE + 4, lineas.size() * LINEA_OBS + 20)));
                x.combinar(row, HORA, row, OBS2, sAlmuerzoGeneral);
                x.texto(row, HORA, String.join("\n", lineas), sAlmuerzoGeneral);
                row++;
                continue;
            }

            List<FilaModulo> filas = b.filas();
            int n = Math.max(1, filas.size());
            double[] alturas = new double[n];
            double total = 0;
            for (int k = 0; k < n; k++) {
                int lineas = k < filas.size() ? lineasObs(filas.get(k).observacion()) : 1;
                alturas[k] = lineas <= 1 ? ALTO_FILA : Math.max(ALTO_FILA, lineas * LINEA_OBS + 20);
                total += alturas[k];
            }
            if (total < MIN_BLOQUE) {
                double k = MIN_BLOQUE / total;
                for (int j = 0; j < n; j++) {
                    alturas[j] *= k;
                }
            }

            int top = row;
            BigDecimal sumaJabas = BigDecimal.ZERO;
            for (int k = 0; k < n; k++) {
                int fr = row + k;
                x.altoFila(fr, alto(alturas[k]));
                x.combinar(fr, OBS1, fr, OBS2, sObs);
                if (k >= filas.size()) {
                    x.vacia(fr, MODULO, sTxt);
                    continue;
                }
                FilaModulo f = filas.get(k);
                x.texto(fr, MODULO, f.modulo(), sTxt);
                if (f.almuerzo()) {
                    x.combinar(fr, PERSONAS, fr, JABAS, sAlmuerzo);
                    x.texto(fr, PERSONAS, "ALMUERZO DE PERSONAL", sAlmuerzo);
                    x.vacia(fr, REND, sTxt);
                } else {
                    x.numero(fr, PERSONAS, f.personas(), sEntero);
                    x.numero(fr, JABAS, d(f.jabas()), sEntero);
                    // Rend/persona SIEMPRE se calcula (jabas / personas); nunca se digita.
                    x.formula(fr, REND, "IF(" + ref(fr, PERSONAS) + ">0,ROUND(" + ref(fr, JABAS) + "/" + ref(fr, PERSONAS) + ",0),0)",
                            f.rendimiento() == null ? 0 : d(f.rendimiento()), sEntero);
                }
                sumaJabas = sumaJabas.add(nz(f.jabas()));
                if (f.observacion() != null && !f.observacion().isBlank()) {
                    x.texto(fr, OBS1, f.observacion().strip(), sObs);
                }
                x.texto(fr, SUP, supervisorDe(h, k), sControl);
            }
            int bot = row + n - 1;
            row += n;

            // Numero de hora (margen), rango horario, total y acumulado (celdas combinadas por bloque)
            x.combinar(top, A, bot, A, sNumHora);
            x.texto(top, A, String.valueOf(b.numero()), sNumHora);
            x.combinar(top, HORA, bot, HORA, sHora);
            x.texto(top, HORA, hora24(b.inicio()) + "\nA\n" + hora24(b.fin()), sHora);

            x.combinar(top, TOTAL, bot, TOTAL, sMiles);
            if (igual(sumaJabas, b.totalHora())) {
                x.formula(top, TOTAL, "SUM(" + ref(top, JABAS) + ":" + ref(bot, JABAS) + ")", d(b.totalHora()), sMiles);
            } else {
                x.numero(top, TOTAL, d(b.totalHora()), sMiles); // total ajustado a mano en el sistema
            }
            x.combinar(top, ACUM, bot, ACUM, sMiles);
            String formAcum = refAcumPrev == null ? ref(top, TOTAL) : refAcumPrev + "+" + ref(top, TOTAL);
            x.formula(top, ACUM, formAcum, d(b.acumulado()), sMiles);
            refAcumPrev = ref(top, ACUM);

            ultTop = top;
            ultTotal = b.totalHora();
        }
        int tFin = Math.max(row - 1, tIni);

        // ---------------------------------------------------------------- pie de totales
        int pie0 = row;
        String[] etiquetas = {"TOTAL", "ACUMULADO ANTERIOR", "TOTAL ACUMULADO", "STOCK"};
        for (int i = 0; i < 4; i++) {
            x.altoFila(pie0 + i, alto(13));
            x.combinar(pie0 + i, MODULO, pie0 + i, PERSONAS, sPieEtiq);
            x.texto(pie0 + i, MODULO, etiquetas[i], sPieEtiq);
        }
        int pieTotal = pie0, pieAnt = pie0 + 1, pieAcum = pie0 + 2, pieStock = pie0 + 3;
        BigDecimal acumuladoPrevio = refAcumPrev == null ? BigDecimal.ZERO : r.procesadoDia().subtract(ultTotal);
        if (ultTop >= 0) {
            x.formula(pieTotal, JABAS, ref(ultTop, TOTAL), d(ultTotal), sPieVal);
            x.formula(pieAcum, JABAS, refAcumPrev, d(r.procesadoDia()), sPieVal);
        } else {
            x.numero(pieTotal, JABAS, 0, sPieVal);
            x.numero(pieAcum, JABAS, d(r.procesadoDia()), sPieVal);
        }
        x.formula(pieAnt, JABAS, ref(pieAcum, JABAS) + "-" + ref(pieTotal, JABAS), d(acumuladoPrevio), sPieVal);
        x.formula(pieStock, JABAS, ref(filaStock, OBS1), d(r.stock()), sPieVal);
        row += 4;

        // PROCESADO y STOCK TOTAL del encabezado se calculan a partir del pie
        x.formula(filaProc, OBS1, ref(pieAcum, JABAS), d(r.procesadoDia()), sIndValMiles);
        String baseStock = filaStockAnt >= 0
                ? ref(filaStockAnt, OBS1)
                : (r.stockAnterior().signum() == 0 ? null : "(" + r.stockAnterior().toPlainString() + ")");
        x.formula(filaStock, OBS1,
                (baseStock == null ? "" : baseStock + "+") + ref(filaIngreso, OBS1) + "-" + ref(pieAcum, JABAS),
                d(r.stock()), sIndVal);

        // ---------------------------------------------------------------- cuadro PROCESADO por dia + resumen por supervisor
        boolean arrastre = conArrastre(r);
        x.altoFila(row, alto(21.5));
        row++;
        if (arrastre) {
            x.altoFila(row, alto(12.5));
            x.combinar(row, REND, row, OBS1, sBarra);
            x.texto(row, REND, "PROCESADO", sBarra);
            row++;
            x.altoFila(row, alto(8));
            row++;
        }

        List<ResumenSupervisor> sups = r.supervisores();
        List<ProcesadoDia> porDia = r.porDia();
        int filasZona = Math.max(sups.size(), arrastre ? porDia.size() + 1 : 0);
        int zIni = row;
        String rangoMod = abs(tIni, MODULO) + ":" + abs(tFin, MODULO);
        String rangoSup = abs(tIni, SUP) + ":" + abs(tFin, SUP);
        String rangoJab = abs(tIni, JABAS) + ":" + abs(tFin, JABAS);
        for (int k = 0; k < filasZona; k++) {
            int fr = zIni + k;
            x.altoFila(fr, alto(24));
            if (k < sups.size()) {
                ResumenSupervisor s = sups.get(k);
                x.combinar(fr, A, fr, HORA, sSupNom);
                x.texto(fr, A, s.supervisor(), sSupNom);
                x.texto(fr, MODULO, s.modulo(), sSupMod);
                x.texto(fr, PERSONAS, s.variedades() == null ? "" : s.variedades().toUpperCase(Locale.forLanguageTag("es-PE")), sSupVar);
                x.formula(fr, JABAS, "SUMIFS(" + rangoJab + "," + rangoMod + "," + abs(fr, MODULO) + "," + rangoSup + ","
                        + "\"" + s.supervisor().replace("\"", "\"\"") + "\")", d(s.jabas()), sSupJab);
                x.texto(fr, TOTAL, "JABAS", sSupEtiq);
            }
            if (arrastre) {
                if (k < porDia.size()) {
                    ProcesadoDia dia = porDia.get(k);
                    x.texto(fr, REND, "PROCESADO\n" + fechaPunto(dia.fecha()), sDiaEtiq);
                    x.numero(fr, OBS1, d(dia.jabas()), sDiaVal);
                    x.texto(fr, OBS2, "JABAS", sDiaJabas);
                } else if (k == porDia.size()) {
                    x.formula(fr, OBS1, ref(pieAcum, JABAS), d(r.procesadoDia()), sDiaTotVal);
                    x.texto(fr, OBS2, "JABAS", sDiaTotJabas);
                }
            }
        }
        row = zIni + filasZona;

        // TOTAL del resumen por supervisor
        x.altoFila(row, alto(12));
        row++;
        int filaTotSup = row;
        x.altoFila(filaTotSup, alto(12));
        x.texto(filaTotSup, PERSONAS, "TOTAL", sSupEtiq);
        if (sups.isEmpty()) {
            x.numero(filaTotSup, JABAS, 0, sSupTotJab);
        } else {
            x.formula(filaTotSup, JABAS, "SUM(" + ref(zIni, JABAS) + ":" + ref(zIni + sups.size() - 1, JABAS) + ")",
                    d(r.totalSupervisores()), sSupTotJab);
        }
        x.texto(filaTotSup, TOTAL, "JABAS", sSupEtiq);

        return x.generar();
    }

    // ====================================================================== utilidades

    /** Etiqueta (G:H combinadas) + valor (I) + "JABAS" (J) de una fila de indicadores. */
    private static void indicador(XlsxMinimo x, int fila, String etiqueta, int sEtiq, int sTxt) {
        x.altoFila(fila, alto(ALTO_IND));
        x.combinar(fila, ACUM, fila, REND, sEtiq);
        x.texto(fila, ACUM, etiqueta, sEtiq);
        x.texto(fila, OBS2, "JABAS", sTxt);
    }

    private static Estilo est(double tam, boolean negrita, String color, String relleno, String borde,
                              String horizontal, boolean ajustar, String formato) {
        return new Estilo(pt(tam), negrita, color, relleno, borde, horizontal, "center", ajustar, formato);
    }

    /** Hay arrastre cuando lo procesado proviene de mas de una fecha de cosecha (misma regla que la imagen). */
    private static boolean conArrastre(Resultado r) {
        return r.porDia().size() > 1;
    }

    private static String supervisorDe(HoraVid h, int indice) {
        if (h == null || indice >= h.modulos().size()) {
            return AvanceVid.SIN_SUPERVISOR;
        }
        ModuloHora m = h.modulos().get(indice);
        return m.supervisor() == null || m.supervisor().isBlank() ? AvanceVid.SIN_SUPERVISOR : m.supervisor().strip();
    }

    private static int lineasObs(String obs) {
        if (obs == null || obs.isBlank()) {
            return 1;
        }
        int lineas = 0;
        for (String p : obs.strip().split("\n", -1)) {
            lineas += Math.max(1, (int) Math.ceil(p.length() / (double) CARACTERES_OBS));
        }
        return lineas;
    }

    /** Ubica una imagen (coordenadas del lienzo de la imagen) ajustada dentro de su caja, sin deformarla. */
    private static void imagen(XlsxMinimo x, byte[] png, double cx, double cy, double w, double h) {
        if (png == null || png.length == 0) {
            return;
        }
        BufferedImage img;
        try {
            img = ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException ex) {
            return;
        }
        if (img == null) {
            return;
        }
        double k = Math.min(w / img.getWidth(), h / img.getHeight());
        double fw = img.getWidth() * k, fh = img.getHeight() * k;
        double px = cx + (w - fw) / 2, py = cy + (h - fh) / 2;
        double inicio = X0;
        int col = ANCHOS.length - 1;
        double desde = inicio;
        for (int i = 0; i < ANCHOS.length; i++) {
            if (px < inicio + ANCHOS[i]) {
                col = i;
                desde = inicio;
                break;
            }
            inicio += ANCHOS[i];
            desde = inicio;
        }
        x.imagen(png, col, 0, Math.max(0, px - desde) * S, py * S, fw * S, fh * S);
    }

    static String hora24(LocalTime t) {
        return t == null ? "" : String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    static String fechaLarga(LocalDate f) {
        return f == null ? "" : String.format("%02d/%02d/%d", f.getDayOfMonth(), f.getMonthValue(), f.getYear());
    }

    static String fechaCorta(LocalDate f) {
        return f == null ? "" : String.format("%02d-%s", f.getDayOfMonth(), MESES[f.getMonthValue() - 1]);
    }

    static String fechaPunto(LocalDate f) {
        return f == null ? "" : String.format("%02d.%02d", f.getDayOfMonth(), f.getMonthValue());
    }
}
