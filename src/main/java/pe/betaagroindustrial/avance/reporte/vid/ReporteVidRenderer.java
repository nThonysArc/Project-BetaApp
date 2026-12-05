package pe.betaagroindustrial.avance.reporte.vid;

import pe.betaagroindustrial.avance.planta.LayoutAvance;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.LoteIngreso;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Subtotal;
import pe.betaagroindustrial.avance.reporte.ReporteExcelRenderer;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.BloqueHora;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.FilaModulo;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.Resultado;
import pe.betaagroindustrial.avance.reporte.vid.AvanceVid.ResumenSupervisor;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dibuja el "Avance por hora de seleccion" de Vid como PNG, reproduciendo la plantilla de Excel
 * que hoy se llena a mano (guinda, filas por modulo, bloques por hora, cuadros de PROCESADO,
 * resumen por supervisor).
 *
 * Solo DIBUJA: todos los numeros llegan calculados en {@link Resultado}. Las coordenadas estan
 * en "unidades de plantilla" (1 unidad = 2 px de la captura original de 1680 px de ancho), asi
 * que a escala 2.0 la imagen sale del mismo tamano que la plantilla. Se mide primero y se pinta
 * despues, de modo que la imagen crece sola con cada hora. Las horas se muestran en
 * formato de 24 h ("14:15"), como en el avance que hoy arma el equipo.
 */
public final class ReporteVidRenderer {

    /**
     * logo y fotos son opcionales (null = se omiten). layout null = "ingresos y stock". etiquetaTotal es el texto
     * que cierra el resumen por supervisor ("TOTAL ICA FRESCO"); null = "TOTAL".
     */
    public record Entrada(
            String titulo,
            LocalDate fechaProceso,
            Resultado resultado,
            byte[] logo,
            byte[] fotoIzquierda,
            byte[] fotoDerecha,
            LayoutAvance layout,
            String etiquetaTotal
    ) {
        public Entrada(String titulo, LocalDate fechaProceso, Resultado resultado, byte[] logo,
                       byte[] fotoIzquierda, byte[] fotoDerecha) {
            this(titulo, fechaProceso, resultado, logo, fotoIzquierda, fotoDerecha, null, null);
        }

        boolean porMeta() {
            return layout == LayoutAvance.META_PROCESO;
        }
    }

    // ---- Paleta de la plantilla ------------------------------------------------------------
    private static final Color GUINDA = new Color(184, 17, 52);
    private static final Color GUINDA_OSCURO = new Color(172, 16, 49);
    private static final Color GUINDA_LINEA = new Color(120, 10, 35);
    private static final Color ROSA = new Color(247, 233, 236);
    private static final Color ROSA_FUERTE = new Color(236, 200, 208);
    private static final Color ROSA_BORDE = new Color(214, 170, 180);
    /** Supervisores de una planta distinta de la principal. */
    private static final Color ROSA_RESALTE = new Color(230, 153, 153);
    private static final Color NEGRO = Color.BLACK;
    /** Rejilla de la plantilla: negro suave y fino en TODAS las celdas (tambien el borde derecho). */
    private static final Color GRILLA = new Color(30, 30, 30);
    private static final double GRUESO = 1.3;
    private static final double FINO = 0.5;
    private static final Color BLANCO = Color.WHITE;

    // ---- Geometria (unidades de plantilla) -------------------------------------------------
    /** Borde derecho de la tabla (las columnas E se miden desde la izquierda del lienzo original). */
    private static final double ANCHO = 840;
    /** La plantilla deja margen a ambos lados: se corre el cuerpo a la izquierda y el lienzo es mas angosto. */
    private static final double DESPLAZAMIENTO = -60;
    private static final double LIENZO = 822;
    /** Una hora con pocos modulos no se achica por debajo de esto (como las filas altas de la plantilla). */
    private static final double MIN_BLOQUE = 38.5;
    private static final float FUENTE_DATO = 7.4f;
    private static final float FUENTE_OBS = 6.4f;
    /** Bordes de columna de la tabla: HORA | MODULO | PERSONAS | JABAS/HORA | TOTAL | ACUM | REND | OBS. */
    private static final double[] E = {131, 179.5, 249.5, 339, 412.5, 491.5, 571.5, 641, 840};
    private static final int C_HORA = 0, C_MODULO = 1, C_PERSONAS = 2, C_JABAS = 3, C_TOTAL = 4,
            C_ACUM = 5, C_REND = 6, C_OBS = 7;

    private static final double ALTO_ENCABEZADO = 30;
    private static final double ALTO_FILA = 33;
    private static final double LINEA_OBS = 10.8;

    private static final Font REGULAR = cargar("DejaVuSans.ttf", Font.PLAIN);
    private static final Font NEGRITA = cargar("DejaVuSans-Bold.ttf", Font.BOLD);

    private ReporteVidRenderer() {
    }

    public static byte[] renderizarPng(Entrada e, double escala) {
        BufferedImage medida = new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB);
        Graphics2D gm = medida.createGraphics();
        configurar(gm);
        double alto = pintar(gm, e);
        gm.dispose();

        escala = ReporteExcelRenderer.escalaSegura(LIENZO, alto, escala);
        int pw = (int) Math.round(LIENZO * escala);
        int ph = (int) Math.ceil(alto * escala);
        BufferedImage img = new BufferedImage(pw, ph, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        configurar(g);
        g.setColor(BLANCO);
        g.fillRect(0, 0, pw, ph);
        g.scale(escala, escala);
        pintar(g, e);
        g.dispose();

        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "png", out);
            return out.toByteArray();
        } catch (IOException ex) {
            throw new UncheckedIOException("Error al generar la imagen del reporte VID", ex);
        }
    }

    // ======================================================================
    // Dibujo (devuelve el alto total usado)
    // ======================================================================

    private static double pintar(Graphics2D g, Entrada e) {
        Resultado r = e.resultado();

        cabecera(g, e);
        AffineTransform original = g.getTransform();
        g.translate(DESPLAZAMIENTO, 0);
        double finIndicadores = e.porMeta() ? indicadoresMeta(g, r) : indicadores(g, r);
        double yTabla = Math.max(166, finIndicadores + 28);
        double finTabla = tabla(g, r, yTabla);
        double finPie = pie(g, r, finTabla, e.porMeta());
        double finResumen = resumenSupervisores(g, r, finTabla + 80, e.etiquetaTotal());
        g.setTransform(original);
        return Math.max(finResumen, finPie) + 24;
    }

    /** Se dibuja en coordenadas finales del lienzo (antes de correr el cuerpo). */
    private static void cabecera(Graphics2D g, Entrada e) {
        imagen(g, e.logo(), 26, 8, 102, 48);
        imagen(g, e.fotoIzquierda(), 140, 8, 60, 52);
        imagen(g, e.fotoDerecha(), 668, 6, 62, 52);
        texto(g, e.titulo(), 0, 22, 862, 30, 1, true, 15.1f, NEGRO, 0);

        texto(g, "FECHA PROCESO:", 32, 76, 100, 15, 0, true, 8.5f, NEGRO, 0);
        caja(g, 122, 77, 72, 13.5, BLANCO, NEGRO, 0.8);
        texto(g, fechaLarga(e.fechaProceso()), 122, 77, 72, 13.5, 1, true, 8.3f, NEGRO, 0);
    }

    /** Proyeccion, tabla de ingresos por fecha de cosecha, procesado y stock total. */
    private static double indicadores(Graphics2D g, Resultado r) {
        double y = renglonIndicador(g, 77, "PROYECCION", num(r.proyeccion()), "JABAS");

        y += 8;
        double h = 14.5;
        String[] enc = {"FECHA", "JABAS", "ESTATUS"};
        double[] x = {491.5, 641, 731.5, 840};
        for (int c = 0; c < enc.length; c++) {
            caja(g, x[c], y, x[c + 1] - x[c], h, GUINDA, GRILLA, FINO);
            texto(g, enc[c], x[c], y, x[c + 1] - x[c], h, 1, true, 7.9f, BLANCO, 0);
        }
        y += h;
        for (LoteIngreso l : r.ingresos()) {
            String[] fila = {fechaCorta(l.fecha()), num(l.jabas()), l.estatus().name()};
            for (int c = 0; c < fila.length; c++) {
                caja(g, x[c], y, x[c + 1] - x[c], 13.5, BLANCO, GRILLA, FINO);
                texto(g, fila[c], x[c], y, x[c + 1] - x[c], 13.5, 1, true, 7.7f, NEGRO, 0);
            }
            y += 13.5;
        }

        y = renglonIndicador(g, y + 8, "PROCESADO", num(r.procesadoDia()), null);
        return renglonIndicador(g, y + 8, "STOCK TOTAL", num(r.stock()), "JABAS");
    }

    /**
     * Avance por meta de proceso (Congelado): la meta (si se digito) y lo procesado. Sin tabla de ingresos ni
     * stock total: lo que falta para la meta sale en el pie.
     */
    private static double indicadoresMeta(Graphics2D g, Resultado r) {
        double y = 77;
        if (r.proyeccionDigitada()) {
            y = renglonIndicador(g, y, "PROYECCION DE PROCESO", num(r.proyeccion()), "JABAS") + 8;
        }
        return renglonIndicador(g, y, "PROCESADO", num(r.procesadoDia()), r.proyeccionDigitada() ? "JABAS" : null);
    }

    /** unidad null = la fila no lleva tercera celda. */
    private static double renglonIndicador(Graphics2D g, double y, String etiqueta, String valor, String unidad) {
        double h = 13.5;
        caja(g, 491.5, y, 149.5, h, GUINDA, GRILLA, FINO);
        texto(g, etiqueta, 491.5, y, 149.5, h, 1, true, 7.9f, BLANCO, 0);
        caja(g, 641, y, 90.5, h, BLANCO, GRILLA, FINO);
        texto(g, valor, 641, y, 90.5, h, 1, true, 7.7f, NEGRO, 0);
        if (unidad != null) {
            caja(g, 731.5, y, 108.5, h, BLANCO, GRILLA, FINO);
            texto(g, unidad, 731.5, y, 108.5, h, 1, true, 7.7f, NEGRO, 0);
        }
        return y + h;
    }

    private static double tabla(Graphics2D g, Resultado r, double y0) {
        double x0 = E[0];

        // Encabezado guinda
        caja(g, x0, y0, ANCHO - x0, ALTO_ENCABEZADO, GUINDA, null, 0);
        String[] enc = {"HORA", "MODULO", "PERSONAS", "JABAS / HORA", "TOTAL JABAS\nPOR HORA", "ACUMULADO", "REND/\nPERSONA", "OBSERVACIONES"};
        for (int c = 0; c < enc.length; c++) {
            texto(g, enc[c], E[c], y0, E[c + 1] - E[c], ALTO_ENCABEZADO, 1, true, 7.65f, BLANCO, 11);
        }

        double y = y0 + ALTO_ENCABEZADO;
        List<Double> cortes = new ArrayList<>();
        // Tramos de linea vertical que NO se dibujan (celdas combinadas): {indice de columna, y1, y2}
        List<double[]> omitir = new ArrayList<>();
        double yUltimo = y;
        for (BloqueHora b : r.bloques()) {
            yUltimo = y;
            y = bloque(g, b, y, omitir);
            cortes.add(y);
        }

        // La rejilla se dibuja DESPUES de todos los rellenos: si no, el relleno de la hora siguiente
        // tapa la mitad del borde de la anterior (asi se "comian" los marcos).
        for (int c = 1; c < E.length - 1; c++) {
            lineaVertical(g, c, y0, y, omitir);
        }
        linea(g, x0, y0, ANCHO, y0, GRILLA, FINO, false);                 // borde superior
        linea(g, ANCHO, y0, ANCHO, y, GRILLA, FINO, false);               // borde derecho
        linea(g, x0, y0 + ALTO_ENCABEZADO, ANCHO, y0 + ALTO_ENCABEZADO, GRILLA, FINO, false);
        for (int i = 0; i < cortes.size() - 1; i++) {                      // separadores entre horas
            linea(g, x0, cortes.get(i), ANCHO, cortes.get(i), GRILLA, FINO, false);
        }
        linea(g, x0, y0, x0, yUltimo, GRILLA, FINO, false);               // lado izquierdo
        // Ultima hora: marco grueso a la izquierda y abajo, como en la plantilla
        linea(g, x0, yUltimo, x0, y, NEGRO, GRUESO, false);
        linea(g, x0, y, ANCHO, y, NEGRO, cortes.isEmpty() ? FINO : 0.9, false);
        return y;
    }

    /** Linea vertical de la columna c entre y1 y y2, saltando los tramos combinados (barra / recuadro de almuerzo). */
    private static void lineaVertical(Graphics2D g, int c, double y1, double y2, List<double[]> omitir) {
        List<double[]> huecos = new ArrayList<>();
        for (double[] o : omitir) {
            if ((int) o[0] == c) {
                huecos.add(o);
            }
        }
        huecos.sort((p, q) -> Double.compare(p[1], q[1]));
        double desde = y1;
        for (double[] h : huecos) {
            if (h[1] > desde) {
                linea(g, E[c], desde, E[c], h[1], GRILLA, FINO, false);
            }
            desde = Math.max(desde, h[2]);
        }
        if (desde < y2) {
            linea(g, E[c], desde, E[c], y2, GRILLA, FINO, false);
        }
    }

    /** Almuerzo GENERAL: un solo recuadro combinado desde la columna HORA hasta OBSERVACIONES, sin numero de hora. */
    private static double recuadroAlmuerzoGeneral(Graphics2D g, BloqueHora b, double y, List<double[]> omitir) {
        List<String> lineas = new ArrayList<>();
        lineas.add("ALMUERZO DE PERSONAL");
        for (FilaModulo f : b.filas()) {
            if (f.observacion() != null && !f.observacion().isBlank() && !lineas.contains(f.observacion().strip())) {
                lineas.add(f.observacion().strip());
            }
        }
        double h = Math.max(MIN_BLOQUE + 4, lineas.size() * LINEA_OBS + 20);
        caja(g, E[0], y, ANCHO - E[0], h, ROSA, null, 0);
        double arriba = y + (h - lineas.size() * LINEA_OBS) / 2;
        for (int i = 0; i < lineas.size(); i++) {
            texto(g, lineas.get(i), E[0], arriba + i * LINEA_OBS, ANCHO - E[0], LINEA_OBS, 1,
                    i == 0 || lineaDestacada(lineas.get(i)), i == 0 ? 8.6f : FUENTE_OBS, NEGRO, 0);
        }
        for (int c = C_MODULO; c < E.length - 1; c++) {
            omitir.add(new double[]{c, y, y + h});
        }
        return y + h;
    }

    private static double bloque(Graphics2D g, BloqueHora b, double y, List<double[]> omitir) {
        if (b.todoAlmuerzo()) {
            return recuadroAlmuerzoGeneral(g, b, y, omitir);
        }
        List<FilaModulo> filas = b.filas();
        double[] alturas = new double[Math.max(1, filas.size())];
        double total = 0;
        for (int i = 0; i < alturas.length; i++) {
            int lineas = i < filas.size() ? lineasObs(g, filas.get(i)) : 1;
            alturas[i] = lineas <= 1 ? ALTO_FILA : Math.max(ALTO_FILA, lineas * LINEA_OBS + 20);
            total += alturas[i];
        }

        if (total < MIN_BLOQUE) {
            double k = MIN_BLOQUE / total;
            for (int i = 0; i < alturas.length; i++) {
                alturas[i] *= k;
            }
            total = MIN_BLOQUE;
        }

        caja(g, E[0], y, ANCHO - E[0], total, ROSA, null, 0);

        // Numero de hora, fuera de la tabla, a la altura de la primera fila
        texto(g, String.valueOf(b.numero()), 0, y, 2 * 106, alturas[0], 1, true, 8.6f, NEGRO, 0);
        // Rango horario, centrado en el bloque
        texto(g, rangoHora(b.inicio(), b.fin()), E[C_HORA], y, E[C_MODULO] - E[C_HORA], total, 1, true, 7.2f, NEGRO, 12);
        // Total por planta (celdas combinadas por grupo) y acumulado de la hora (una sola celda)
        for (Subtotal s : b.subtotales()) {
            double desde = y;
            for (int i = 0; i < s.primeraFila(); i++) {
                desde += alturas[i];
            }
            double altoGrupo = 0;
            for (int i = s.primeraFila(); i < s.primeraFila() + s.filas(); i++) {
                altoGrupo += alturas[i];
            }
            texto(g, num(s.total()), E[C_TOTAL], desde, E[C_ACUM] - E[C_TOTAL], s.filas() == 0 ? total : altoGrupo,
                    1, false, FUENTE_DATO, NEGRO, 0);
            if (s.primeraFila() > 0) {
                linea(g, E[C_TOTAL], desde, E[C_ACUM], desde, GRILLA, FINO, false);
            }
        }
        texto(g, num(b.acumulado()), E[C_ACUM], y, E[C_REND] - E[C_ACUM], total, 1, false, FUENTE_DATO, NEGRO, 0);

        double yy = y;
        for (int i = 0; i < filas.size(); i++) {
            FilaModulo f = filas.get(i);
            double h = alturas[i];
            texto(g, f.modulo(), E[C_MODULO], yy, E[C_PERSONAS] - E[C_MODULO], h, 1, false, FUENTE_DATO, NEGRO, 0);
            if (f.almuerzo()) {
                // Este modulo salio a almorzar: recuadro combinado PERSONAS + JABAS/HORA, sin cifras.
                texto(g, "ALMUERZO DE PERSONAL", E[C_PERSONAS], yy, E[C_TOTAL] - E[C_PERSONAS], h, 1, true, FUENTE_DATO, NEGRO, 0);
                omitir.add(new double[]{C_JABAS, yy, yy + h});
            } else {
                texto(g, String.valueOf(f.personas()), E[C_PERSONAS], yy, E[C_JABAS] - E[C_PERSONAS], h, 1, false, FUENTE_DATO, NEGRO, 0);
                texto(g, num(f.jabas()), E[C_JABAS], yy, E[C_TOTAL] - E[C_JABAS], h, 1, false, FUENTE_DATO, NEGRO, 0);
                texto(g, f.rendimiento() == null ? "0" : f.rendimiento().toPlainString(),
                        E[C_REND], yy, E[C_OBS] - E[C_REND], h, 1, false, FUENTE_DATO, NEGRO, 0);
            }
            observacion(g, textoObs(f), E[C_OBS] + 4, yy, E[C_OBS + 1] - E[C_OBS] - 8, h);

            if (i < filas.size() - 1) {
                double yb = yy + h;
                // MODULO..JABAS: punteado; REND y OBSERVACIONES: linea fina continua
                linea(g, E[C_MODULO], yb, E[C_TOTAL], yb, GRILLA, FINO, true);
                linea(g, E[C_REND], yb, ANCHO, yb, GRILLA, FINO, false);
            }
            yy += h;
        }
        return y + total;
    }

    /** TOTAL / ACUMULADO ANTERIOR / TOTAL ACUMULADO / STOCK. */
    private static double pie(Graphics2D g, Resultado r, double yTabla, boolean porMeta) {
        // Como en la plantilla: TOTAL = ultima hora; ACUMULADO ANTERIOR = lo acumulado hasta la hora previa;
        // TOTAL ACUMULADO = procesado del dia.
        List<BloqueHora> bq = r.bloques();
        // La barra de almuerzo no es una hora de produccion: TOTAL es la ultima hora que si produjo.
        BloqueHora ultimaProd = null;
        for (BloqueHora b : bq) {
            if (!b.todoAlmuerzo()) {
                ultimaProd = b;
            }
        }
        BigDecimal ultimaHora = ultimaProd == null ? BigDecimal.ZERO : ultimaProd.totalHora();
        BigDecimal acumuladoPrevio = ultimaProd == null ? BigDecimal.ZERO : ultimaProd.acumulado().subtract(ultimaProd.totalHora());
        List<String[]> filas = new ArrayList<>(List.of(
                new String[]{"TOTAL", num(ultimaHora)},
                new String[]{"ACUMULADO ANTERIOR", num(acumuladoPrevio)},
                new String[]{"TOTAL ACUMULADO", num(r.procesadoDia())}));
        if (!porMeta) {
            filas.add(new String[]{"STOCK", num(r.stock())});
        } else if (r.proyeccionDigitada()) {
            // Lo que falta para la meta de proceso (sin meta digitada no hay nada que restar).
            filas.add(new String[]{"STOCK", num(r.proyeccion().subtract(r.procesadoDia()))});
        }
        double y = yTabla;
        for (String[] f : filas) {
            caja(g, E[C_MODULO], y, E[C_TOTAL] - E[C_MODULO], 13, GUINDA_OSCURO, null, 0);
            texto(g, f[0], E[C_MODULO], y, E[C_JABAS] - E[C_MODULO], 13, 1, true, 7.8f, BLANCO, 0);
            texto(g, f[1], E[C_JABAS], y, E[C_TOTAL] - E[C_JABAS], 13, 1, true, 7.8f, BLANCO, 0);
            linea(g, E[C_MODULO], y, E[C_TOTAL], y, GRILLA, FINO, false);
            y += 13;
        }
        linea(g, E[C_MODULO], y, E[C_TOTAL], y, GRILLA, FINO, false);
        linea(g, E[C_JABAS], yTabla, E[C_JABAS], y, GRILLA, FINO, false);
        caja(g, E[C_MODULO], yTabla, E[C_TOTAL] - E[C_MODULO], y - yTabla, null, GRILLA, FINO);

        return y;
    }

    /** Un renglon por supervisor + modulo: nombre, modulo, variedad, jabas. Incluye TODOS los modulos. */
    private static double resumenSupervisores(Graphics2D g, Resultado r, double y0, String etiquetaTotal) {
        double[] x = {80, E[C_MODULO], E[C_PERSONAS], E[C_JABAS], E[C_TOTAL]};
        double enc = 16;
        String[] titulos = {"SUPERVISOR", "MODULO", "VARIEDAD", "JABAS"};
        for (int c = 0; c < titulos.length; c++) {
            caja(g, x[c], y0, x[c + 1] - x[c], enc, GUINDA, GRILLA, FINO);
            texto(g, titulos[c], x[c], y0, x[c + 1] - x[c], enc, 1, true, 7.6f, BLANCO, 0);
        }
        double h = 18;
        double y = y0 + enc;
        for (ResumenSupervisor s : r.supervisores()) {
            String[] fila = {s.supervisor(), s.modulo(), mayus(s.variedades()), num(s.jabas())};
            Color[] fondo = {s.resaltado() ? ROSA_RESALTE : ROSA, ROSA, ROSA_FUERTE, ROSA};
            for (int c = 0; c < fila.length; c++) {
                caja(g, x[c], y, x[c + 1] - x[c], h, fondo[c], GRILLA, FINO);
                texto(g, fila[c], x[c], y, x[c + 1] - x[c], h, 1, c == 0 || c == 2, c == 1 || c == 3 ? FUENTE_DATO : 6.6f, NEGRO, 0);
            }
            y += h;
        }

        caja(g, x[2], y, x[3] - x[2], 14, ROSA, GRILLA, FINO);
        caja(g, x[3], y, x[4] - x[3], 14, ROSA, GRILLA, FINO);
        String cierre = etiquetaTotal == null || etiquetaTotal.isBlank() ? "TOTAL" : etiquetaTotal.strip();
        texto(g, cierre, x[2], y, x[3] - x[2], 14, 1, true, cierre.length() > 14 ? 6.2f : 7.2f, NEGRO, 0);
        texto(g, num(r.totalSupervisores()), x[3], y, x[4] - x[3], 14, 1, true, 7.2f, NEGRO, 0);
        return y + 14;
    }

    // ======================================================================
    // Utilidades de dibujo
    // ======================================================================

    private static String textoObs(FilaModulo f) {
        if (f.observacion() != null && !f.observacion().isBlank()) {
            return f.observacion().strip();
        }
        return "";
    }

    /** Lineas que van en negrita en la plantilla (cierre de proceso y almuerzo del personal). */
    private static boolean lineaDestacada(String l) {
        String u = l.stripLeading().toUpperCase(Locale.ROOT);
        return u.startsWith("ALMUERZO DEL PERSONAL") || u.startsWith("FIN DE PROCESO");
    }

    /** Observacion centrada en la celda; las lineas de cierre/almuerzo salen en negrita. */
    private static void observacion(Graphics2D g, String s, double x, double y, double w, double h) {
        if (s == null || s.isEmpty()) {
            return;
        }
        List<String> lineas = envolver(g, s, REGULAR.deriveFont(FUENTE_OBS), w);
        double arriba = y + (h - lineas.size() * LINEA_OBS) / 2;
        for (int i = 0; i < lineas.size(); i++) {
            String l = lineas.get(i);
            texto(g, l, x, arriba + i * LINEA_OBS, w + 8, LINEA_OBS, 1, lineaDestacada(l), FUENTE_OBS, NEGRO, 0);
        }
    }

    private static int lineasObs(Graphics2D g, FilaModulo f) {
        return envolver(g, textoObs(f), REGULAR.deriveFont(FUENTE_OBS), E[C_OBS + 1] - E[C_OBS] - 8).size();
    }

    /** Parte el texto en lineas que quepan en {@code ancho}; respeta saltos de linea explicitos. */
    private static List<String> envolver(Graphics2D g, String texto, Font f, double ancho) {
        List<String> out = new ArrayList<>();
        if (texto == null || texto.isEmpty()) {
            out.add("");
            return out;
        }
        FontMetrics fm = g.getFontMetrics(f);
        for (String parrafo : texto.split("\n", -1)) {
            StringBuilder actual = new StringBuilder();
            for (String palabra : parrafo.split("\\s+")) {
                String prueba = actual.length() == 0 ? palabra : actual + " " + palabra;
                if (fm.stringWidth(prueba) <= ancho || actual.length() == 0) {
                    actual = new StringBuilder(prueba);
                } else {
                    out.add(actual.toString());
                    actual = new StringBuilder(palabra);
                }
            }
            out.add(actual.toString());
        }
        return out;
    }

    /**
     * Texto en una celda. align: 0 izquierda, 1 centro, 2 derecha; centrado vertical.
     * interlineado: separacion entre lineas (0 = la natural de la fuente).
     */
    private static void texto(Graphics2D g, String s, double x, double y, double w, double h,
                              int align, boolean negrita, float tam, Color color, double interlineado) {
        if (s == null || s.isEmpty()) {
            return;
        }
        Font f = (negrita ? NEGRITA : REGULAR).deriveFont(tam);
        FontMetrics fm = g.getFontMetrics(f);
        List<String> lineas = envolver(g, s, f, w);
        double paso = interlineado > 0 ? interlineado : fm.getHeight();
        double alto = (lineas.size() - 1) * paso + fm.getAscent() * 0.72;
        double base = y + (h - alto) / 2 + fm.getAscent() * 0.72;
        g.setFont(f);
        g.setColor(color);
        for (String l : lineas) {
            double px = switch (align) {
                case 1 -> x + (w - fm.stringWidth(l)) / 2;
                case 2 -> x + w - fm.stringWidth(l);
                default -> x;
            };
            g.drawString(l, (float) px, (float) base);
            base += paso;
        }
    }

    private static void caja(Graphics2D g, double x, double y, double w, double h, Color fondo, Color borde, double grosor) {
        if (fondo != null) {
            g.setColor(fondo);
            g.fill(new java.awt.geom.Rectangle2D.Double(x, y, w, h));
        }
        if (borde != null) {
            g.setColor(borde);
            g.setStroke(new BasicStroke((float) grosor));
            g.draw(new java.awt.geom.Rectangle2D.Double(x, y, w, h));
        }
    }

    private static void linea(Graphics2D g, double x1, double y1, double x2, double y2, Color c, double grosor, boolean punteada) {
        if (grosor <= 0) {
            return;
        }
        g.setColor(c);
        g.setStroke(punteada
                ? new BasicStroke((float) grosor, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{1f, 1f}, 0f)
                : new BasicStroke((float) grosor));
        g.draw(new java.awt.geom.Line2D.Double(x1, y1, x2, y2));
    }

    /** Dibuja la imagen ajustada dentro de la caja, sin deformarla. */
    private static void imagen(Graphics2D g, byte[] bytes, double x, double y, double w, double h) {
        if (bytes == null) {
            return;
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) {
                return;
            }
            double k = Math.min(w / img.getWidth(), h / img.getHeight());
            double iw = img.getWidth() * k;
            double ih = img.getHeight() * k;
            g.drawImage(img, (int) Math.round(x + (w - iw) / 2), (int) Math.round(y + (h - ih) / 2),
                    (int) Math.round(iw), (int) Math.round(ih), null);
        } catch (IOException ignorada) {
            // las imagenes son opcionales
        }
    }

    private static void configurar(Graphics2D g) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS, RenderingHints.VALUE_FRACTIONALMETRICS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
    }

    private static Font cargar(String archivo, int estilo) {
        try (InputStream in = ReporteVidRenderer.class.getResourceAsStream("/reporte/fonts/" + archivo)) {
            if (in != null) {
                return Font.createFont(Font.TRUETYPE_FONT, in);
            }
        } catch (Exception ignorada) {
            // se usa la fuente del sistema
        }
        return new Font(Font.SANS_SERIF, estilo, 12);
    }

    // ======================================================================
    // Formatos
    // ======================================================================

    /** "4,014": con separador de miles (totales, acumulados, PROCESADO). */
    static String num(BigDecimal v) {
        DecimalFormat df = new DecimalFormat("#,##0", DecimalFormatSymbols.getInstance(Locale.US));
        df.setRoundingMode(RoundingMode.HALF_UP);
        return df.format(v == null ? BigDecimal.ZERO : v);
    }


    /** "08:50 AM\nA\n09:50 AM": siempre 12 h con AM/PM correcto (13:00 es "01:00 PM"). */
    static String rangoHora(LocalTime ini, LocalTime fin) {
        return hora24(ini) + "\nA\n" + hora24(fin);
    }

    static String hora24(LocalTime t) {
        return t == null ? "" : String.format("%02d:%02d", t.getHour(), t.getMinute());
    }

    static String fechaLarga(LocalDate f) {
        return f == null ? "" : String.format("%02d/%02d/%d", f.getDayOfMonth(), f.getMonthValue(), f.getYear());
    }

    private static final String[] MESES = {"ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic"};

    /** "28-dic" */
    static String fechaCorta(LocalDate f) {
        return f == null ? "" : String.format("%02d-%s", f.getDayOfMonth(), MESES[f.getMonthValue() - 1]);
    }

    private static String mayus(String s) {
        return s == null ? "" : s.toUpperCase(Locale.forLanguageTag("es-PE"));
    }
}
