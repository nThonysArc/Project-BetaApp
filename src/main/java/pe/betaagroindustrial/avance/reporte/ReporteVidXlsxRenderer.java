package pe.betaagroindustrial.avance.reporte;

import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.LoteIngreso;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Subtotal;
import pe.betaagroindustrial.avance.reporte.XlsxMinimo.Estilo;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.BloqueHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.FilaModulo;
import pe.betaagroindustrial.avance.planta.LayoutAvance;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.HoraVid;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ModuloHora;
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
            byte[] fotoDerecha,
            LayoutAvance layout,
            String etiquetaTotal
    ) {
        public Entrada(String titulo, LocalDate fechaProceso, Resultado resultado, List<HoraVid> horas,
                       byte[] logo, byte[] fotoIzquierda, byte[] fotoDerecha) {
            this(titulo, fechaProceso, resultado, horas, logo, fotoIzquierda, fotoDerecha, null, null);
        }

        boolean porMeta() {
            return layout == LayoutAvance.META_PROCESO;
        }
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
            ROSA_RESALTE = "E69999",
            LINEA = "343434", NEGRO = "000000", BLANCO = "FFFFFF", GRIS = "7F7F7F";

    private static final String[] MESES = {"ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"};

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

        int sSupEnc = x.estilo(est(7.5, true, BLANCO, GUINDA, LINEA, "center", false, null));
        int sSupNom = x.estilo(est(6.5, true, NEGRO, ROSA, LINEA, "center", true, null));
        int sSupNomResaltado = x.estilo(est(7, true, NEGRO, ROSA_RESALTE, LINEA, "center", true, null));
        int sSupMod = x.estilo(est(7.5, false, NEGRO, ROSA, NEGRO, "center", false, null));
        int sSupVar = x.estilo(est(6.5, true, NEGRO, ROSA_FUERTE, LINEA, "center", true, null));
        int sSupJab = x.estilo(est(7.5, false, NEGRO, ROSA, LINEA, "center", false, "#,##0"));
        int sSupEtiq = x.estilo(est(7, true, NEGRO, ROSA, LINEA, "center", false, null));
        int sSupTotJab = x.estilo(est(7, true, NEGRO, ROSA, LINEA, "center", false, "#,##0"));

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
        boolean meta = e.porMeta();
        int filaProy = row;
        // Por meta de proceso, la meta solo aparece si se digito; sin ella el primer renglon es PROCESADO.
        boolean conProy = !meta || r.proyeccionDigitada();
        if (conProy) {
            indicador(x, row, meta ? "PROYECCION DE PROCESO" : "PROYECCION", sIndEtiq);
            x.numero(row, OBS1, d(r.proyeccion()), sIndValMiles);
            x.texto(row, OBS2, "JABAS", sIndTxt);
            row++;
            y += ALTO_IND;
        }

        if (conProy) {
            x.altoFila(row, alto(8));
            row++;
            y += 8;
        }
        if (!meta) {
            indicador(x, row, "FECHA", sIndEtiq);
            x.texto(row, OBS1, "JABAS", sIndEtiq);
            x.texto(row, OBS2, "ESTATUS", sIndEtiq);
            row++;
            y += ALTO_IND;
        }
        int lotesIni = row;
        List<LoteIngreso> lotes = meta ? List.<LoteIngreso>of() : r.ingresos();
        int filaProc = lotesIni + lotes.size() + (meta ? 0 : 1); // tras los ingresos y una fila de separacion
        for (LoteIngreso l : lotes) {
            x.altoFila(row, alto(ALTO_IND));
            x.combinar(row, ACUM, row, REND, sIndTxt);
            x.texto(row, ACUM, fechaCorta(l.fecha()), sIndTxt);
            x.numero(row, OBS1, d(l.jabas()), sIndValMiles);
            // PROCESADO cuando lo procesado alcanza para consumir esta fecha y todas las anteriores.
            String consumido = abs(filaProc, OBS1)
                    + (r.deficitAnterior().signum() == 0 ? "" : "+" + r.deficitAnterior().toPlainString());
            x.formulaTexto(row, OBS2, "IF(" + consumido + ">=SUM(" + abs(lotesIni, OBS1) + ":" + ref(row, OBS1)
                    + "),\"PROCESADO\",\"STOCK\")", l.estatus().name(), sIndTxt);
            row++;
            y += ALTO_IND;
        }

        x.altoFila(row, alto(8));
        row++;
        y += 8;
        indicador(x, row, "PROCESADO", sIndEtiq);
        row++;
        y += ALTO_IND;

        int filaStock = -1;
        if (!meta) {
            x.altoFila(row, alto(8));
            row++;
            y += 8;
            filaStock = row;
            indicador(x, row, "STOCK TOTAL", sIndEtiq);
            x.texto(row, OBS2, "JABAS", sIndTxt);
            row++;
            y += ALTO_IND;
        }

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
        String refUltTotal = null; // suma de las celdas de total de la ultima hora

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
                    x.numero(fr, JABAS, d(f.jabas()), sMiles);
                    // Rend/persona SIEMPRE se calcula (jabas / personas); nunca se digita.
                    x.formula(fr, REND, "IF(" + ref(fr, PERSONAS) + ">0,ROUND(" + ref(fr, JABAS) + "/" + ref(fr, PERSONAS) + ",0),0)",
                            f.rendimiento() == null ? 0 : d(f.rendimiento()), sEntero);
                }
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

            StringBuilder refTotal = new StringBuilder();
            for (Subtotal s : b.subtotales()) {
                int desde = top + s.primeraFila();
                int hasta = desde + Math.max(1, s.filas()) - 1;
                BigDecimal suma = BigDecimal.ZERO;
                for (int k = s.primeraFila(); k < s.primeraFila() + s.filas(); k++) {
                    suma = suma.add(nz(filas.get(k).jabas()));
                }
                x.combinar(desde, TOTAL, hasta, TOTAL, sMiles);
                if (igual(suma, s.total())) {
                    x.formula(desde, TOTAL, "SUM(" + ref(desde, JABAS) + ":" + ref(hasta, JABAS) + ")", d(s.total()), sMiles);
                } else {
                    x.numero(desde, TOTAL, d(s.total()), sMiles); // total ajustado a mano en el sistema
                }
                refTotal.append(refTotal.length() == 0 ? "" : "+").append(ref(desde, TOTAL));
            }
            x.combinar(top, ACUM, bot, ACUM, sMiles);
            String formAcum = refAcumPrev == null ? refTotal.toString() : refAcumPrev + "+" + refTotal;
            x.formula(top, ACUM, formAcum, d(b.acumulado()), sMiles);
            refAcumPrev = ref(top, ACUM);

            ultTop = top;
            ultTotal = b.totalHora();
            refUltTotal = refTotal.toString();
        }
        int tFin = Math.max(row - 1, tIni);

        // ---------------------------------------------------------------- pie de totales
        int pie0 = row;
        // Por meta de proceso, el STOCK es lo que falta para la meta (y no hay fila si no se digito).
        int filasPie = meta && !r.proyeccionDigitada() ? 3 : 4;
        String[] etiquetas = {"TOTAL", "ACUMULADO ANTERIOR", "TOTAL ACUMULADO", "STOCK"};
        for (int i = 0; i < filasPie; i++) {
            x.altoFila(pie0 + i, alto(13));
            x.combinar(pie0 + i, MODULO, pie0 + i, PERSONAS, sPieEtiq);
            x.texto(pie0 + i, MODULO, etiquetas[i], sPieEtiq);
        }
        int pieTotal = pie0, pieAnt = pie0 + 1, pieAcum = pie0 + 2, pieStock = pie0 + 3;
        BigDecimal acumuladoPrevio = refAcumPrev == null ? BigDecimal.ZERO : r.procesadoDia().subtract(ultTotal);
        if (ultTop >= 0) {
            x.formula(pieTotal, JABAS, refUltTotal, d(ultTotal), sPieVal);
            x.formula(pieAcum, JABAS, refAcumPrev, d(r.procesadoDia()), sPieVal);
        } else {
            x.numero(pieTotal, JABAS, 0, sPieVal);
            x.numero(pieAcum, JABAS, d(r.procesadoDia()), sPieVal);
        }
        x.formula(pieAnt, JABAS, ref(pieAcum, JABAS) + "-" + ref(pieTotal, JABAS), d(acumuladoPrevio), sPieVal);
        if (meta) {
            if (r.proyeccionDigitada()) {
                x.formula(pieStock, JABAS, ref(filaProy, OBS1) + "-" + ref(pieAcum, JABAS),
                        d(r.proyeccion().subtract(r.procesadoDia())), sPieVal);
            }
        } else {
            x.formula(pieStock, JABAS, ref(filaStock, OBS1), d(r.stock()), sPieVal);
        }
        row += filasPie;

        // PROCESADO y STOCK TOTAL del encabezado se calculan a partir del pie y de la tabla de ingresos
        x.formula(filaProc, OBS1, ref(pieAcum, JABAS), d(r.procesadoDia()), sIndValMiles);
        if (!meta) {
            String ingresado = r.ingresos().isEmpty()
                    ? "0"
                    : "SUM(" + ref(lotesIni, OBS1) + ":" + ref(lotesIni + r.ingresos().size() - 1, OBS1) + ")";
            x.formula(filaStock, OBS1,
                    ingresado + "-" + ref(filaProc, OBS1)
                            + (r.deficitAnterior().signum() == 0 ? "" : "-" + r.deficitAnterior().toPlainString()),
                    d(r.stock()), sIndValMiles);
        }

        // ---------------------------------------------------------------- resumen por supervisor
        x.altoFila(row, alto(21.5));
        row++;
        x.altoFila(row, alto(16));
        x.combinar(row, A, row, HORA, sSupEnc);
        x.texto(row, A, "SUPERVISOR", sSupEnc);
        x.texto(row, MODULO, "MODULO", sSupEnc);
        x.texto(row, PERSONAS, "VARIEDAD", sSupEnc);
        x.texto(row, JABAS, "JABAS", sSupEnc);
        row++;

        List<ResumenSupervisor> sups = r.supervisores();
        int zIni = row;
        String rangoMod = abs(tIni, MODULO) + ":" + abs(tFin, MODULO);
        String rangoSup = abs(tIni, SUP) + ":" + abs(tFin, SUP);
        String rangoJab = abs(tIni, JABAS) + ":" + abs(tFin, JABAS);
        for (ResumenSupervisor s : sups) {
            x.altoFila(row, alto(20));
            int estiloNombre = s.resaltado() ? sSupNomResaltado : sSupNom;
            x.combinar(row, A, row, HORA, estiloNombre);
            x.texto(row, A, s.supervisor(), estiloNombre);
            x.texto(row, MODULO, s.modulo(), sSupMod);
            x.texto(row, PERSONAS, s.variedades() == null ? "" : s.variedades().toUpperCase(Locale.forLanguageTag("es-PE")), sSupVar);
            x.formula(row, JABAS, "SUMIFS(" + rangoJab + "," + rangoMod + "," + abs(row, MODULO) + "," + rangoSup + ","
                    + "\"" + s.supervisor().replace("\"", "\"\"") + "\")", d(s.jabas()), sSupJab);
            row++;
        }

        x.altoFila(row, alto(14));
        x.texto(row, PERSONAS, e.etiquetaTotal() == null || e.etiquetaTotal().isBlank() ? "TOTAL" : e.etiquetaTotal().strip(),
                sSupEtiq);
        if (sups.isEmpty()) {
            x.numero(row, JABAS, 0, sSupTotJab);
        } else {
            x.formula(row, JABAS, "SUM(" + ref(zIni, JABAS) + ":" + ref(row - 1, JABAS) + ")",
                    d(r.totalSupervisores()), sSupTotJab);
        }

        return x.generar();
    }

    // ====================================================================== utilidades

    /** Etiqueta (G:H combinadas) de una fila de indicadores. */
    private static void indicador(XlsxMinimo x, int fila, String etiqueta, int sEtiq) {
        x.altoFila(fila, alto(ALTO_IND));
        x.combinar(fila, ACUM, fila, REND, sEtiq);
        x.texto(fila, ACUM, etiqueta, sEtiq);
    }

    private static Estilo est(double tam, boolean negrita, String color, String relleno, String borde,
                              String horizontal, boolean ajustar, String formato) {
        return new Estilo(pt(tam), negrita, color, relleno, borde, horizontal, "center", ajustar, formato);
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
}
