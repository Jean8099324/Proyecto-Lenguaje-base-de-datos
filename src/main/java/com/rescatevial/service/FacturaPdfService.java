
package com.rescatevial.service;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;

import com.rescatevial.domain.Factura;

/*
 * PANTALLA 24: FACTURACION
 *
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * SERVICIO ENCARGADO DE GENERAR FACTURAS
 * EN FORMATO PDF UTILIZANDO APACHE PDFBOX
 * Y LOS DATOS REGISTRADOS EN ORACLE.
 *
 * CARACTERISTICAS:
 *
 * - DOCUMENTO TAMAÑO A4.
 * - LOGO CORPORATIVO ORIGINAL.
 * - CONSECUTIVO GENERADO POR ORACLE.
 * - ENCABEZADO COMPACTO.
 * - DATOS DEL EMISOR Y RECEPTOR.
 * - DETALLE DE SERVICIOS Y REPUESTOS.
 * - RESUMEN DEL COMPROBANTE.
 * - INFORMACION DE PAGOS.
 * - PAGINACION AUTOMATICA.
 * - GENERACION DEL PDF EN MEMORIA.
 */

@Service
public class FacturaPdfService {

        private static final Logger log = LoggerFactory.getLogger(FacturaPdfService.class);

        /*
         * PALETA DE COLORES CORPORATIVOS
         */

        private static final Color PRIMARY = new Color(11, 31, 51);

        private static final Color PRIMARY_LIGHT = new Color(21, 58, 91);

        private static final Color ACCENT = new Color(230, 57, 70);

        private static final Color BACKGROUND = new Color(244, 247, 250);

        private static final Color TEXT = new Color(23, 32, 42);

        private static final Color MUTED = new Color(108, 120, 133);

        private static final Color BORDER = new Color(227, 232, 237);

        private static final Color SUCCESS = new Color(25, 135, 84);

        private static final Color WARNING = new Color(151, 107, 0);

        private static final Color WHITE = Color.WHITE;

        /*
         * CONFIGURACION DEL DOCUMENTO A4
         */

        private static final float ANCHO = PDRectangle.A4.getWidth();

        private static final float ALTO = PDRectangle.A4.getHeight();

        private static final float MARGEN = 24;

        private static final float DERECHA = ANCHO - MARGEN;

        private static final float ANCHO_UTIL = ANCHO - MARGEN * 2;

        private static final float LIMITE_INFERIOR = 65;

        private static final float TAMANO_TEXTO = 8;

        private static final float INTERLINEADO = 10;

        /*
         * POSICIONES DE LAS COLUMNAS
         */

        private static final float COLUMNA_CODIGO = MARGEN + 4;

        private static final float COLUMNA_CANTIDAD = MARGEN + 103;

        private static final float COLUMNA_DESCRIPCION = MARGEN + 115;

        private static final float COLUMNA_PRECIO = DERECHA - 105;

        private static final float COLUMNA_SUBTOTAL = DERECHA - 4;

        private static final float ANCHO_DESCRIPCION = COLUMNA_PRECIO - COLUMNA_DESCRIPCION - 100;

        /*
         * ESTADOS DE FACTURACION
         */

        private static final Long FACTURA_PENDIENTE = 82L;

        private static final Long FACTURA_PAGADA = 83L;

        private static final Long FACTURA_ANULADA = 84L;

        /*
         * CONFIGURACION DEL LOGO CORPORATIVO
         */

        @Value("${rescatevial.factura.logo:classpath:/static/img/logo-factura.png}")
        private Resource logoEmpresa;

        /*
         * INFORMACION DEL EMISOR
         */

        @Value("${rescatevial.factura.empresa:RESCATE VIAL CR}")
        private String nombreEmpresa = "RESCATE VIAL CR";

        @Value("${rescatevial.factura.identificacion:}")
        private String identificacionEmpresa;

        @Value("${rescatevial.factura.correo:}")
        private String correoEmpresa;

        @Value("${rescatevial.factura.telefono:}")
        private String telefonoEmpresa;

        @Value("${rescatevial.factura.direccion:Costa Rica}")
        private String direccionEmpresa = "Costa Rica";

        @Value("${rescatevial.factura.actividad:Asistencia vial y servicios automotrices}")
        private String actividadEmpresa = "Asistencia vial y servicios automotrices";

        /*
         * SERVICIO DE FACTURACION
         */

        private final FacturaService facturaService;

        public FacturaPdfService(
                        FacturaService facturaService) {

                this.facturaService = facturaService;
        }

        /*
         * INFORMACION COMPLEMENTARIA DE LA FACTURA
         */

        public record DatosFacturaPdf(

                        String nombreCliente,

                        String identificacionCliente,

                        String correoCliente,

                        String telefonoCliente,

                        String direccionCliente,

                        String placa,

                        String vehiculo,

                        Long idIncidente,

                        Long idProforma,

                        String condicionVenta,

                        String medioPago,

                        String observaciones,

                        BigDecimal totalPagado

        ) {
        }

        /*
         * DETALLE ORIGINAL DE LA VENTA
         */

        public record LineaFacturaPdf(

                        String codigo,

                        String descripcion,

                        BigDecimal cantidad,

                        BigDecimal precioUnitario

        ) {

                public BigDecimal subtotal() {

                        if (cantidad == null
                                        || precioUnitario == null) {

                                throw new IllegalStateException(
                                                "El detalle de facturación no es válido.");
                        }

                        return cantidad.multiply(precioUnitario);
                }
        }

        /*
         * GENERAR FACTURA POR IDENTIFICADOR
         *
         * CONSERVA LA COMPATIBILIDAD CON LOS
         * CONTROLADORES EXISTENTES.
         */

        public byte[] generarPdf(Long idFactura)
                        throws SQLException, IOException {

                return generarPdf(
                                idFactura,
                                null,
                                List.of());
        }

        /*
         * GENERAR FACTURA COMPLETA
         */

        public byte[] generarPdf(

                        Long idFactura,

                        DatosFacturaPdf datos,

                        List<LineaFacturaPdf> detalles

        ) throws SQLException, IOException {

                if (idFactura == null || idFactura <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador de la factura no es válido.");
                }

                /*
                 * CONSULTAR FACTURA REGISTRADA EN ORACLE
                 */

                Factura factura = facturaService.buscarPorId(idFactura);

                if (factura == null) {

                        throw new IllegalArgumentException(
                                        "No se encontró la factura solicitada.");
                }

                validarFactura(factura);

                List<LineaFacturaPdf> lineas = detalles == null
                                ? List.of()
                                : List.copyOf(detalles);

                validarDetalles(lineas);

                validarImportes(factura, datos, lineas);

                /*
                 * UTILIZAR EL CONSECUTIVO ORIGINAL.
                 *
                 * NO SE GENERA UN NUEVO CONSECUTIVO
                 * AL VISUALIZAR O DESCARGAR EL PDF.
                 */

                String consecutivo = obtenerConsecutivo(factura);

                log.info(
                                "PDF SERVICE - GENERANDO FACTURA: {}",
                                consecutivo);

                try (

                                PDDocument documento = new PDDocument();

                                ByteArrayOutputStream salida = new ByteArrayOutputStream()

                ) {

                        documento.getDocumentInformation()
                                        .setTitle("Factura " + consecutivo);

                        documento.getDocumentInformation()
                                        .setAuthor(nombreEmpresa);

                        documento.getDocumentInformation()
                                        .setSubject("Documento de facturación");

                        documento.getDocumentInformation()
                                        .setCreator("Sistema Rescate Vial CR");

                        PDType1Font normal = new PDType1Font(
                                        Standard14Fonts.FontName.HELVETICA);

                        PDType1Font negrita = new PDType1Font(
                                        Standard14Fonts.FontName.HELVETICA_BOLD);

                        PDImageXObject logo = cargarLogo(documento);

                        generarPaginas(
                                        documento,
                                        factura,
                                        datos,
                                        lineas,
                                        consecutivo,
                                        logo,
                                        normal,
                                        negrita);

                        agregarPiesDePagina(
                                        documento,
                                        consecutivo,
                                        normal);

                        documento.save(salida);

                        log.info(
                                        "PDF SERVICE - FACTURA GENERADA: {} | PAGINAS: {}",
                                        consecutivo,
                                        documento.getNumberOfPages());

                        return salida.toByteArray();

                } catch (IOException e) {

                        log.error(
                                        "PDF SERVICE - ERROR AL GENERAR FACTURA: {}",
                                        consecutivo,
                                        e);

                        throw e;
                }
        }

        /*
         * OBTENER CONSECUTIVO DE FACTURACION
         *
         * EL IDENTIFICADOR ES ASIGNADO POR ORACLE
         * MEDIANTE LA FUNCION DE SECUENCIA Y EL
         * TRIGGER DE INSERCION DE FACTURAS.
         */

        private String obtenerConsecutivo(Factura factura) {

                if (factura.getIdFactura() == null
                                || factura.getIdFactura() <= 0) {

                        throw new IllegalStateException(
                                        "La factura no tiene un consecutivo válido.");
                }

                return factura.getIdFactura().toString();
        }

        /*
         * GENERAR PAGINAS DEL DOCUMENTO
         */

        private void generarPaginas(

                        PDDocument documento,

                        Factura factura,

                        DatosFacturaPdf datos,

                        List<LineaFacturaPdf> detalles,

                        String consecutivo,

                        PDImageXObject logo,

                        PDType1Font normal,

                        PDType1Font negrita

        ) throws IOException {

                int indice = 0;

                int posicionDescripcion = 0;

                boolean primeraPagina = true;

                boolean resumenGenerado = false;

                while (!resumenGenerado) {

                        PDPage pagina = new PDPage(PDRectangle.A4);

                        documento.addPage(pagina);

                        try (

                                        PDPageContentStream contenido = new PDPageContentStream(
                                                        documento,
                                                        pagina)

                        ) {

                                float y;

                                if (primeraPagina) {

                                        y = dibujarEncabezado(
                                                        contenido,
                                                        factura,
                                                        datos,
                                                        consecutivo,
                                                        logo,
                                                        normal,
                                                        negrita);

                                } else {

                                        y = dibujarEncabezadoContinuacion(
                                                        contenido,
                                                        consecutivo,
                                                        logo,
                                                        normal,
                                                        negrita);
                                }

                                /*
                                 * ENCABEZADO DEL DETALLE
                                 */

                                if (indice < detalles.size()
                                                || primeraPagina) {

                                        y = dibujarEncabezadoTabla(
                                                        contenido,
                                                        negrita,
                                                        y);
                                }

                                /*
                                 * INFORMAR SI EL DESGLOSE
                                 * TODAVIA NO ESTA DISPONIBLE.
                                 */

                                if (detalles.isEmpty()
                                                && primeraPagina) {

                                        escribirTexto(
                                                        contenido,
                                                        normal,
                                                        8,
                                                        MARGEN + 4,
                                                        y - 12,
                                                        "Desglose de venta no disponible.",
                                                        MUTED);

                                        y -= 23;
                                }

                                /*
                                 * RECORRER LOS SERVICIOS Y REPUESTOS
                                 */

                                while (indice < detalles.size()) {

                                        LineaFacturaPdf detalle = detalles.get(indice);

                                        List<String> descripcion = dividirTexto(
                                                        normal,
                                                        TAMANO_TEXTO,
                                                        detalle.descripcion(),
                                                        ANCHO_DESCRIPCION);

                                        int disponibles = (int) ((y - LIMITE_INFERIOR - 6)
                                                        / INTERLINEADO);

                                        if (disponibles < 1) {

                                                break;
                                        }

                                        int restantes = descripcion.size()
                                                        - posicionDescripcion;

                                        int cantidadLineas = Math.min(
                                                        disponibles,
                                                        restantes);

                                        List<String> fragmento = descripcion.subList(
                                                        posicionDescripcion,
                                                        posicionDescripcion
                                                                        + cantidadLineas);

                                        y = dibujarDetalle(
                                                        contenido,
                                                        normal,
                                                        detalle,
                                                        fragmento,
                                                        y,
                                                        posicionDescripcion == 0);

                                        posicionDescripcion += cantidadLineas;

                                        /*
                                         * CONTINUAR DESCRIPCION EN OTRA
                                         * PAGINA SIN REPETIR IMPORTES.
                                         */

                                        if (posicionDescripcion < descripcion.size()) {

                                                break;
                                        }

                                        indice++;

                                        posicionDescripcion = 0;
                                }

                                /*
                                 * MOSTRAR EL RESUMEN AL FINAL
                                 * DEL DETALLE DE LA FACTURA.
                                 */

                                if (indice >= detalles.size()) {

                                        float alturaResumen = calcularAlturaResumen(
                                                        normal,
                                                        datos);

                                        if (y - alturaResumen >= LIMITE_INFERIOR) {

                                                dibujarResumen(
                                                                contenido,
                                                                factura,
                                                                datos,
                                                                normal,
                                                                negrita,
                                                                y - 12);

                                                resumenGenerado = true;
                                        }
                                }

                                primeraPagina = false;
                        }
                }
        }

        /*
         * DIBUJAR ENCABEZADO PRINCIPAL
         */

        private float dibujarEncabezado(

                        PDPageContentStream contenido,

                        Factura factura,

                        DatosFacturaPdf datos,

                        String consecutivo,

                        PDImageXObject logo,

                        PDType1Font normal,

                        PDType1Font negrita

        ) throws IOException {

                float superior = ALTO - MARGEN;

                /*
                 * LOGO Y NOMBRE CORPORATIVO
                 */

                if (logo != null) {

                        contenido.drawImage(
                                        logo,
                                        MARGEN,
                                        superior - 42,
                                        42,
                                        42);
                }

                float posicionMarca = logo == null
                                ? MARGEN
                                : MARGEN + 50;

                escribirTexto(
                                contenido,
                                negrita,
                                15,
                                posicionMarca,
                                superior - 15,
                                "Rescate Vial CR",
                                PRIMARY);

                escribirTexto(
                                contenido,
                                normal,
                                7,
                                posicionMarca,
                                superior - 28,
                                "Sistema Integral de Asistencia Vial",
                                MUTED);

                /*
                 * INFORMACION DEL EMISOR
                 */

                float yEmpresa = superior - 8;

                yEmpresa = escribirBloqueDerecha(
                                contenido,
                                negrita,
                                9,
                                yEmpresa,
                                nombreEmpresa,
                                265);

                yEmpresa = escribirBloqueDerecha(
                                contenido,
                                normal,
                                7.5f,
                                yEmpresa,
                                actividadEmpresa,
                                265);

                if (tieneTexto(identificacionEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(
                                        contenido,
                                        normal,
                                        7.5f,
                                        yEmpresa,
                                        "Identificación: "
                                                        + identificacionEmpresa,
                                        265);
                }

                if (tieneTexto(direccionEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(
                                        contenido,
                                        normal,
                                        7.5f,
                                        yEmpresa,
                                        direccionEmpresa,
                                        265);
                }

                if (tieneTexto(correoEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(
                                        contenido,
                                        normal,
                                        7.5f,
                                        yEmpresa,
                                        correoEmpresa,
                                        265);
                }

                if (tieneTexto(telefonoEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(
                                        contenido,
                                        normal,
                                        7.5f,
                                        yEmpresa,
                                        "Tel.: " + telefonoEmpresa,
                                        265);
                }

                float y = Math.min(
                                superior - 55,
                                yEmpresa - 4);

                /*
                 * TITULO DEL DOCUMENTO
                 */

                y = dibujarBarra(
                                contenido,
                                negrita,
                                y,
                                "Factura",
                                PRIMARY,
                                20,
                                11);

                /*
                 * DATOS DEL COMPROBANTE
                 */

                y = dibujarSubtitulo(
                                contenido,
                                negrita,
                                y - 2,
                                "Datos del comprobante");

                String fecha = factura.getFechaFactura() == null
                                ? "No registrada"
                                : factura.getFechaFactura().format(
                                                DateTimeFormatter.ofPattern(
                                                                "dd/MM/yyyy"));

                y = dibujarDosDatos(
                                contenido,
                                normal,
                                negrita,
                                y,
                                "Consecutivo:",
                                consecutivo,
                                "Fecha de emisión:",
                                unirDatos(
                                                fecha,
                                                factura.getHoraFactura()));

                y = dibujarDosDatos(
                                contenido,
                                normal,
                                negrita,
                                y,
                                "Condición de venta:",
                                datos == null
                                                ? "No registrada"
                                                : valorTexto(datos.condicionVenta()),
                                "Moneda:",
                                "CRC - Colones");

                y = dibujarDosDatos(
                                contenido,
                                normal,
                                negrita,
                                y,
                                "Estado:",
                                nombreEstado(factura.getIdEstado()),
                                "Venta:",
                                valorIdentificador(factura.getIdVenta()));

                /*
                 * DATOS DEL RECEPTOR
                 */

                y = dibujarSubtitulo(
                                contenido,
                                negrita,
                                y - 4,
                                "Datos del receptor");

                y = dibujarDosDatos(
                                contenido,
                                normal,
                                negrita,
                                y,
                                "Nombre:",
                                datos == null
                                                ? "No disponible"
                                                : valorTexto(datos.nombreCliente()),
                                "Identificación:",
                                datos == null
                                                ? "No disponible"
                                                : valorTexto(
                                                                datos.identificacionCliente()));

                if (datos != null) {

                        y = dibujarDosDatos(
                                        contenido,
                                        normal,
                                        negrita,
                                        y,
                                        "Correo:",
                                        valorTexto(datos.correoCliente()),
                                        "Teléfono:",
                                        valorTexto(datos.telefonoCliente()));

                        if (tieneTexto(datos.direccionCliente())) {

                                y = escribirLineaCompacta(
                                                contenido,
                                                normal,
                                                y,
                                                "Dirección: "
                                                                + datos.direccionCliente());
                        }

                        y = dibujarDosDatos(
                                        contenido,
                                        normal,
                                        negrita,
                                        y,
                                        "Vehículo:",
                                        valorTexto(datos.vehiculo()),
                                        "Placa:",
                                        valorTexto(datos.placa()));

                        y = dibujarDosDatos(
                                        contenido,
                                        normal,
                                        negrita,
                                        y,
                                        "Incidente:",
                                        valorIdentificador(datos.idIncidente()),
                                        "Proforma:",
                                        valorIdentificador(datos.idProforma()));
                }

                /*
                 * EVITAR QUE DATOS EXCEPCIONALMENTE LARGOS
                 * IMPIDAN LA PAGINACION DEL DOCUMENTO.
                 */

                if (y < LIMITE_INFERIOR + 70) {

                        throw new IllegalStateException(
                                        "Los datos del encabezado exceden el espacio disponible.");
                }

                return y - 6;
        }

        /*
         * ENCABEZADO DE PAGINAS ADICIONALES
         */

        private float dibujarEncabezadoContinuacion(

                        PDPageContentStream contenido,

                        String consecutivo,

                        PDImageXObject logo,

                        PDType1Font normal,

                        PDType1Font negrita

        ) throws IOException {

                float y = ALTO - MARGEN;

                if (logo != null) {

                        contenido.drawImage(
                                        logo,
                                        MARGEN,
                                        y - 30,
                                        30,
                                        30);
                }

                escribirTexto(
                                contenido,
                                negrita,
                                12,
                                logo == null
                                                ? MARGEN
                                                : MARGEN + 38,
                                y - 12,
                                nombreEmpresa,
                                PRIMARY);

                escribirDerecha(
                                contenido,
                                normal,
                                9,
                                DERECHA,
                                y - 12,
                                "Factura N.º " + consecutivo,
                                TEXT);

                escribirDerecha(
                                contenido,
                                normal,
                                8,
                                DERECHA,
                                y - 25,
                                "Continuación del comprobante",
                                MUTED);

                linea(
                                contenido,
                                MARGEN,
                                y - 36,
                                DERECHA,
                                y - 36,
                                BORDER,
                                0.6f);

                return y - 44;
        }

        /*
         * ENCABEZADO DE LA TABLA
         */

        private float dibujarEncabezadoTabla(

                        PDPageContentStream contenido,

                        PDType1Font negrita,

                        float y

        ) throws IOException {

                y = dibujarBarra(
                                contenido,
                                negrita,
                                y,
                                "Detalle del comprobante",
                                PRIMARY_LIGHT,
                                17,
                                9);

                rectangulo(
                                contenido,
                                MARGEN,
                                y - 16,
                                ANCHO_UTIL,
                                16,
                                BACKGROUND);

                float textoY = y - 11;

                escribirTexto(
                                contenido,
                                negrita,
                                8,
                                COLUMNA_CODIGO,
                                textoY,
                                "Código",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                8,
                                COLUMNA_CANTIDAD,
                                textoY,
                                "Cantidad",
                                TEXT);

                escribirTexto(
                                contenido,
                                negrita,
                                8,
                                COLUMNA_DESCRIPCION,
                                textoY,
                                "Descripción",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                8,
                                COLUMNA_PRECIO,
                                textoY,
                                "Precio unitario",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                8,
                                COLUMNA_SUBTOTAL,
                                textoY,
                                "Subtotal",
                                TEXT);

                linea(
                                contenido,
                                MARGEN,
                                y - 16,
                                DERECHA,
                                y - 16,
                                BORDER,
                                0.5f);

                return y - 16;
        }

        /*
         * DIBUJAR DETALLE DE VENTA
         */

        private float dibujarDetalle(

                        PDPageContentStream contenido,

                        PDType1Font normal,

                        LineaFacturaPdf detalle,

                        List<String> descripcion,

                        float y,

                        boolean mostrarImportes

        ) throws IOException {

                float altura = descripcion.size()
                                * INTERLINEADO + 6;

                float textoY = y - 10;

                if (mostrarImportes) {

                        escribirTexto(
                                        contenido,
                                        normal,
                                        7.5f,
                                        COLUMNA_CODIGO,
                                        textoY,
                                        ajustarTexto(
                                                        normal,
                                                        7.5f,
                                                        valorTexto(detalle.codigo()),
                                                        52),
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        8,
                                        COLUMNA_CANTIDAD,
                                        textoY,
                                        formatoCantidad(detalle.cantidad()),
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        8,
                                        COLUMNA_PRECIO,
                                        textoY,
                                        formatoNumero(
                                                        detalle.precioUnitario()),
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        8,
                                        COLUMNA_SUBTOTAL,
                                        textoY,
                                        formatoNumero(detalle.subtotal()),
                                        TEXT);
                }

                for (int i = 0; i < descripcion.size(); i++) {

                        escribirTexto(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_DESCRIPCION,
                                        textoY - i * INTERLINEADO,
                                        descripcion.get(i),
                                        TEXT);
                }

                linea(
                                contenido,
                                MARGEN,
                                y - altura,
                                DERECHA,
                                y - altura,
                                BORDER,
                                0.4f);

                return y - altura;
        }

        /*
         * CALCULAR ALTURA DEL RESUMEN
         */

        private float calcularAlturaResumen(

                        PDType1Font normal,

                        DatosFacturaPdf datos

        ) throws IOException {

                int cantidadLineas = 0;

                if (datos != null) {

                        if (tieneTexto(datos.observaciones())) {

                                cantidadLineas += dividirTexto(
                                                normal,
                                                8,
                                                datos.observaciones(),
                                                ANCHO_UTIL).size();
                        }

                        if (tieneTexto(datos.medioPago())) {

                                cantidadLineas += dividirTexto(
                                                normal,
                                                8,
                                                datos.medioPago(),
                                                ANCHO_UTIL).size();
                        }
                }

                float altura = 220 + cantidadLineas * 11;

                /*
                 * EVITAR CICLOS INFINITOS SI LAS
                 * OBSERVACIONES SON DEMASIADO EXTENSAS.
                 */

                if (altura > ALTO
                                - MARGEN
                                - LIMITE_INFERIOR
                                - 60) {

                        throw new IllegalArgumentException(
                                        "Las observaciones exceden el espacio disponible.");
                }

                return altura;
        }

        /*
         * DIBUJAR RESUMEN DEL COMPROBANTE
         */

        private void dibujarResumen(

                        PDPageContentStream contenido,

                        Factura factura,

                        DatosFacturaPdf datos,

                        PDType1Font normal,

                        PDType1Font negrita,

                        float y

        ) throws IOException {

                y = dibujarBarra(
                                contenido,
                                negrita,
                                y,
                                "Resumen del comprobante",
                                PRIMARY_LIGHT,
                                17,
                                9);

                float izquierdaTotales = MARGEN + ANCHO_UTIL * 0.48f;

                y -= 13;

                /*
                 * INFORMACION GENERAL
                 */

                escribirTexto(
                                contenido,
                                negrita,
                                8,
                                MARGEN + 4,
                                y,
                                "Moneda:",
                                TEXT);

                escribirTexto(
                                contenido,
                                normal,
                                8,
                                MARGEN + 65,
                                y,
                                "CRC - Colones",
                                TEXT);

                escribirTexto(
                                contenido,
                                negrita,
                                8,
                                MARGEN + 4,
                                y - 13,
                                "Estado:",
                                TEXT);

                escribirTexto(
                                contenido,
                                negrita,
                                8,
                                MARGEN + 65,
                                y - 13,
                                nombreEstado(factura.getIdEstado()),
                                colorEstado(factura.getIdEstado()));

                /*
                 * SUBTOTAL
                 */

                dibujarImporte(
                                contenido,
                                normal,
                                izquierdaTotales,
                                y,
                                "Subtotal:",
                                factura.getSubtotal(),
                                TEXT);

                y -= 13;

                /*
                 * DEDUCCIONES
                 */

                dibujarImporte(
                                contenido,
                                normal,
                                izquierdaTotales,
                                y,
                                "Deducciones:",
                                factura.getTotalDeducciones(),
                                TEXT);

                y -= 13;

                /*
                 * IMPUESTOS
                 */

                dibujarImporte(
                                contenido,
                                normal,
                                izquierdaTotales,
                                y,
                                "Impuestos:",
                                factura.getTotalImpuestos(),
                                TEXT);

                y -= 7;

                linea(
                                contenido,
                                izquierdaTotales,
                                y,
                                DERECHA,
                                y,
                                PRIMARY,
                                0.7f);

                y -= 14;

                /*
                 * TOTAL FACTURADO
                 */

                dibujarImporte(
                                contenido,
                                negrita,
                                izquierdaTotales,
                                y,
                                "TOTAL EN CRC:",
                                factura.getTotalFactura(),
                                PRIMARY);

                y -= 15;

                /*
                 * INFORMACION DE PAGOS
                 */

                if (datos != null
                                && datos.totalPagado() != null) {

                        BigDecimal totalPagado = datos.totalPagado();

                        dibujarImporte(
                                        contenido,
                                        normal,
                                        izquierdaTotales,
                                        y,
                                        "Total pagado:",
                                        totalPagado,
                                        SUCCESS);

                        y -= 15;

                        if (!FACTURA_ANULADA.equals(
                                        factura.getIdEstado())) {

                                BigDecimal saldo = factura.getTotalFactura()
                                                .subtract(totalPagado);

                                dibujarImporte(
                                                contenido,
                                                negrita,
                                                izquierdaTotales,
                                                y,
                                                "SALDO PENDIENTE:",
                                                saldo,
                                                PRIMARY);

                                y -= 15;
                        }

                } else {

                        escribirTexto(
                                        contenido,
                                        normal,
                                        8,
                                        izquierdaTotales,
                                        y,
                                        "Información de pagos no disponible.",
                                        MUTED);

                        y -= 15;
                }

                /*
                 * OBSERVACIONES
                 */

                if (datos != null
                                && tieneTexto(datos.observaciones())) {

                        y = dibujarSubtitulo(
                                        contenido,
                                        negrita,
                                        y - 3,
                                        "Observaciones");

                        y = escribirLineaCompacta(
                                        contenido,
                                        normal,
                                        y,
                                        datos.observaciones());
                }

                /*
                 * MEDIOS DE PAGO
                 */

                y = dibujarSubtitulo(
                                contenido,
                                negrita,
                                y - 5,
                                "Medios de pago registrados");

                if (datos != null
                                && tieneTexto(datos.medioPago())) {

                        escribirLineaCompacta(
                                        contenido,
                                        normal,
                                        y,
                                        datos.medioPago());

                } else {

                        String mensaje;

                        if (datos != null
                                        && datos.totalPagado() != null
                                        && datos.totalPagado().signum() == 0) {

                                mensaje = "No se registran pagos para esta factura.";

                        } else {

                                mensaje = "Información de medios de pago no disponible.";
                        }

                        escribirLineaCompacta(
                                        contenido,
                                        normal,
                                        y,
                                        mensaje);
                }
        }

        /*
         * DIBUJAR IMPORTE FINANCIERO
         */

        private void dibujarImporte(

                        PDPageContentStream contenido,

                        PDType1Font fuente,

                        float x,

                        float y,

                        String etiqueta,

                        BigDecimal monto,

                        Color color

        ) throws IOException {

                escribirTexto(
                                contenido,
                                fuente,
                                9,
                                x,
                                y,
                                etiqueta,
                                color);

                escribirDerecha(
                                contenido,
                                fuente,
                                9,
                                DERECHA - 4,
                                y,
                                formatoNumero(monto),
                                color);
        }

        /*
         * DIBUJAR BARRA CORPORATIVA
         */

        private float dibujarBarra(

                        PDPageContentStream contenido,

                        PDType1Font fuente,

                        float y,

                        String titulo,

                        Color color,

                        float altura,

                        float tamano

        ) throws IOException {

                rectangulo(
                                contenido,
                                MARGEN,
                                y - altura,
                                ANCHO_UTIL,
                                altura,
                                color);

                float anchoTexto = medirTexto(
                                fuente,
                                tamano,
                                titulo);

                escribirTexto(
                                contenido,
                                fuente,
                                tamano,
                                MARGEN
                                                + (ANCHO_UTIL - anchoTexto) / 2,
                                y - altura / 2 - tamano / 3,
                                titulo,
                                WHITE);

                return y - altura;
        }

        /*
         * DIBUJAR SUBTITULO GRIS
         */

        private float dibujarSubtitulo(

                        PDPageContentStream contenido,

                        PDType1Font negrita,

                        float y,

                        String titulo

        ) throws IOException {

                rectangulo(
                                contenido,
                                MARGEN,
                                y - 13,
                                ANCHO_UTIL,
                                13,
                                BACKGROUND);

                escribirTexto(
                                contenido,
                                negrita,
                                8,
                                MARGEN + 4,
                                y - 9,
                                titulo,
                                TEXT);

                return y - 16;
        }

        /*
         * DIBUJAR DOS DATOS EN UNA MISMA FILA
         *
         * SIN CUADROS NI BORDES INDIVIDUALES.
         */

        private float dibujarDosDatos(

                        PDPageContentStream contenido,

                        PDType1Font normal,

                        PDType1Font negrita,

                        float y,

                        String etiquetaIzquierda,

                        String valorIzquierda,

                        String etiquetaDerecha,

                        String valorDerecha

        ) throws IOException {

                float mitad = ANCHO_UTIL / 2;

                float xIzquierda = MARGEN + 4;

                float xDerecha = MARGEN + mitad + 4;

                float espacioEtiqueta = 88;

                float anchoValor = mitad - espacioEtiqueta - 12;

                List<String> izquierda = dividirTexto(
                                normal,
                                7.5f,
                                valorIzquierda,
                                anchoValor);

                List<String> derecha = dividirTexto(
                                normal,
                                7.5f,
                                valorDerecha,
                                anchoValor);

                escribirTexto(
                                contenido,
                                negrita,
                                7.5f,
                                xIzquierda,
                                y - 7,
                                etiquetaIzquierda,
                                TEXT);

                escribirTexto(
                                contenido,
                                negrita,
                                7.5f,
                                xDerecha,
                                y - 7,
                                etiquetaDerecha,
                                TEXT);

                for (int i = 0; i < izquierda.size(); i++) {

                        escribirTexto(
                                        contenido,
                                        normal,
                                        7.5f,
                                        xIzquierda + espacioEtiqueta,
                                        y - 7 - i * 10,
                                        izquierda.get(i),
                                        TEXT);
                }

                for (int i = 0; i < derecha.size(); i++) {

                        escribirTexto(
                                        contenido,
                                        normal,
                                        7.5f,
                                        xDerecha + espacioEtiqueta,
                                        y - 7 - i * 10,
                                        derecha.get(i),
                                        TEXT);
                }

                return y - Math.max(
                                izquierda.size(),
                                derecha.size()) * 10 - 2;
        }

        /*
         * AGREGAR PIE DE PAGINA CORPORATIVO
         */

        private void agregarPiesDePagina(

                        PDDocument documento,

                        String consecutivo,

                        PDType1Font normal

        ) throws IOException {

                int totalPaginas = documento.getNumberOfPages();

                for (int i = 0; i < totalPaginas; i++) {

                        PDPage pagina = documento.getPage(i);

                        try (

                                        PDPageContentStream contenido = new PDPageContentStream(
                                                        documento,
                                                        pagina,
                                                        PDPageContentStream.AppendMode.APPEND,
                                                        true,
                                                        true)

                        ) {

                                rectangulo(
                                                contenido,
                                                MARGEN,
                                                20,
                                                ANCHO_UTIL,
                                                34,
                                                PRIMARY);

                                rectangulo(
                                                contenido,
                                                MARGEN,
                                                52,
                                                ANCHO_UTIL,
                                                2,
                                                ACCENT);

                                escribirTexto(
                                                contenido,
                                                normal,
                                                8,
                                                MARGEN + 8,
                                                40,
                                                "RESCATE VIAL CR - Gracias por su confianza.",
                                                WHITE);

                                escribirTexto(
                                                contenido,
                                                normal,
                                                7,
                                                MARGEN + 8,
                                                29,
                                                "Documento interno de facturación",
                                                WHITE);

                                escribirDerecha(
                                                contenido,
                                                normal,
                                                7,
                                                DERECHA - 8,
                                                40,
                                                "Factura N.º " + consecutivo,
                                                WHITE);

                                escribirDerecha(
                                                contenido,
                                                normal,
                                                7,
                                                DERECHA - 8,
                                                29,
                                                "Página "
                                                                + (i + 1)
                                                                + " de "
                                                                + totalPaginas,
                                                WHITE);
                        }
                }
        }

        /*
         * CARGAR LOGO CORPORATIVO
         */

        private PDImageXObject cargarLogo(

                        PDDocument documento

        ) throws IOException {

                if (logoEmpresa == null
                                || !logoEmpresa.exists()) {

                        log.warn(
                                        "PDF SERVICE - LOGO CORPORATIVO NO ENCONTRADO");

                        return null;
                }

                try (

                                InputStream entrada = logoEmpresa.getInputStream()

                ) {

                        return PDImageXObject.createFromByteArray(
                                        documento,
                                        entrada.readAllBytes(),
                                        "logo-factura");
                }
        }

        /*
         * ESCRIBIR TEXTO COMPACTO
         */

        private float escribirLineaCompacta(

                        PDPageContentStream contenido,

                        PDType1Font fuente,

                        float y,

                        String texto

        ) throws IOException {

                List<String> lineas = dividirTexto(
                                fuente,
                                8,
                                texto,
                                ANCHO_UTIL - 8);

                for (String linea : lineas) {

                        escribirTexto(
                                        contenido,
                                        fuente,
                                        8,
                                        MARGEN + 4,
                                        y - 8,
                                        linea,
                                        TEXT);

                        y -= 11;
                }

                return y;
        }

        /*
         * ESCRIBIR BLOQUE ALINEADO A LA DERECHA
         */

        private float escribirBloqueDerecha(

                        PDPageContentStream contenido,

                        PDType1Font fuente,

                        float tamano,

                        float y,

                        String texto,

                        float ancho

        ) throws IOException {

                List<String> lineas = dividirTexto(
                                fuente,
                                tamano,
                                texto,
                                ancho);

                for (String linea : lineas) {

                        escribirDerecha(
                                        contenido,
                                        fuente,
                                        tamano,
                                        DERECHA,
                                        y,
                                        linea,
                                        TEXT);

                        y -= tamano + 2;
                }

                return y;
        }

        /*
         * ESCRIBIR TEXTO EN EL PDF
         */

        private void escribirTexto(

                        PDPageContentStream contenido,

                        PDType1Font fuente,

                        float tamano,

                        float x,

                        float y,

                        String texto,

                        Color color

        ) throws IOException {

                String textoSeguro = limpiarTexto(fuente, texto);

                contenido.setNonStrokingColor(color);

                contenido.beginText();

                contenido.setFont(fuente, tamano);

                contenido.newLineAtOffset(x, y);

                contenido.showText(textoSeguro);

                contenido.endText();
        }

        /*
         * ESCRIBIR TEXTO ALINEADO A LA DERECHA
         */

        private void escribirDerecha(

                        PDPageContentStream contenido,

                        PDType1Font fuente,

                        float tamano,

                        float derecha,

                        float y,

                        String texto,

                        Color color

        ) throws IOException {

                String textoSeguro = limpiarTexto(fuente, texto);

                float anchoTexto = medirTexto(
                                fuente,
                                tamano,
                                textoSeguro);

                escribirTexto(
                                contenido,
                                fuente,
                                tamano,
                                derecha - anchoTexto,
                                y,
                                textoSeguro,
                                color);
        }

        /*
         * MEDIR ANCHO DEL TEXTO
         */

        private float medirTexto(

                        PDType1Font fuente,

                        float tamano,

                        String texto

        ) throws IOException {

                return fuente.getStringWidth(
                                limpiarTexto(fuente, texto))
                                / 1000f * tamano;
        }

        /*
         * AJUSTAR TEXTO AL ANCHO DISPONIBLE
         */

        private String ajustarTexto(

                        PDType1Font fuente,

                        float tamano,

                        String texto,

                        float anchoMaximo

        ) throws IOException {

                String valor = limpiarTexto(fuente, texto);

                if (medirTexto(
                                fuente,
                                tamano,
                                valor) <= anchoMaximo) {

                        return valor;
                }

                while (!valor.isEmpty()
                                && medirTexto(
                                                fuente,
                                                tamano,
                                                valor + "...") > anchoMaximo) {

                        valor = valor.substring(
                                        0,
                                        valor.length() - 1);
                }

                return valor + "...";
        }

        /*
         * DIVIDIR TEXTOS EXTENSOS
         */

        private List<String> dividirTexto(

                        PDType1Font fuente,

                        float tamano,

                        String texto,

                        float anchoMaximo

        ) throws IOException {

                List<String> lineas = new ArrayList<>();

                String valor = limpiarTexto(fuente, texto);

                if (valor.isBlank()) {

                        return List.of("");
                }

                StringBuilder actual = new StringBuilder();

                for (String palabra : valor.split("\\s+")) {

                        String candidato = actual.isEmpty()
                                        ? palabra
                                        : actual + " " + palabra;

                        if (medirTexto(
                                        fuente,
                                        tamano,
                                        candidato) <= anchoMaximo) {

                                actual.setLength(0);

                                actual.append(candidato);

                        } else {

                                if (!actual.isEmpty()) {

                                        lineas.add(actual.toString());

                                        actual.setLength(0);
                                }

                                for (int i = 0; i < palabra.length(); i++) {

                                        char caracter = palabra.charAt(i);

                                        String fragmento = actual.toString()
                                                        + caracter;

                                        if (!actual.isEmpty()
                                                        && medirTexto(
                                                                        fuente,
                                                                        tamano,
                                                                        fragmento) > anchoMaximo) {

                                                lineas.add(
                                                                actual.toString());

                                                actual.setLength(0);
                                        }

                                        actual.append(caracter);
                                }
                        }
                }

                if (!actual.isEmpty()) {

                        lineas.add(actual.toString());
                }

                return lineas;
        }

        /*
         * LIMPIAR CARACTERES NO COMPATIBLES
         * CON LAS FUENTES ESTANDAR DE PDFBOX
         */

        private String limpiarTexto(

                        PDType1Font fuente,

                        String texto

        ) {

                if (texto == null) {

                        return "";
                }

                String valor = texto.replaceAll("\\s+", " ")
                                .trim();

                StringBuilder resultado = new StringBuilder();

                valor.codePoints().forEach(codigo -> {

                        String caracter = new String(
                                        Character.toChars(codigo));

                        try {

                                fuente.encode(caracter);

                                resultado.append(caracter);

                        } catch (IOException
                                        | IllegalArgumentException e) {

                                resultado.append("?");
                        }
                });

                return resultado.toString();
        }

        /*
         * DIBUJAR LINEA HORIZONTAL
         */

        private void linea(

                        PDPageContentStream contenido,

                        float x1,

                        float y1,

                        float x2,

                        float y2,

                        Color color,

                        float grosor

        ) throws IOException {

                contenido.setStrokingColor(color);

                contenido.setLineWidth(grosor);

                contenido.moveTo(x1, y1);

                contenido.lineTo(x2, y2);

                contenido.stroke();
        }

        /*
         * DIBUJAR RECTANGULO
         *
         * UTILIZADO SOLAMENTE PARA LAS BARRAS
         * Y LOS ENCABEZADOS DEL DOCUMENTO.
         */

        private void rectangulo(

                        PDPageContentStream contenido,

                        float x,

                        float y,

                        float ancho,

                        float alto,

                        Color color

        ) throws IOException {

                contenido.setNonStrokingColor(color);

                contenido.addRect(
                                x,
                                y,
                                ancho,
                                alto);

                contenido.fill();
        }

        /*
         * VALIDAR INFORMACION DE LA FACTURA
         */

        private void validarFactura(Factura factura) {

                obtenerConsecutivo(factura);

                if (factura.getSubtotal() == null
                                || factura.getTotalDeducciones() == null
                                || factura.getTotalImpuestos() == null
                                || factura.getTotalFactura() == null) {

                        throw new IllegalStateException(
                                        "La factura contiene importes incompletos.");
                }

                if (factura.getSubtotal().signum() < 0
                                || factura.getTotalDeducciones().signum() < 0
                                || factura.getTotalImpuestos().signum() < 0
                                || factura.getTotalFactura().signum() < 0) {

                        throw new IllegalStateException(
                                        "La factura contiene importes negativos.");
                }
        }

        /*
         * VALIDAR DETALLES DE FACTURACION
         */

        private void validarDetalles(

                        List<LineaFacturaPdf> detalles

        ) {

                for (LineaFacturaPdf detalle : detalles) {

                        if (detalle == null
                                        || !tieneTexto(detalle.descripcion())
                                        || detalle.cantidad() == null
                                        || detalle.cantidad().signum() <= 0
                                        || detalle.precioUnitario() == null
                                        || detalle.precioUnitario().signum() < 0) {

                                throw new IllegalArgumentException(
                                                "Existe un detalle de venta inválido.");
                        }
                }
        }

        /*
         * VALIDAR CONSISTENCIA FINANCIERA
         */

        private void validarImportes(

                        Factura factura,

                        DatosFacturaPdf datos,

                        List<LineaFacturaPdf> detalles

        ) {

                BigDecimal totalCalculado = factura.getSubtotal()
                                .subtract(
                                                factura.getTotalDeducciones())
                                .add(
                                                factura.getTotalImpuestos());

                if (totalCalculado.compareTo(
                                factura.getTotalFactura()) != 0) {

                        throw new IllegalStateException(
                                        "El total de la factura no coincide con sus importes.");
                }

                if (!detalles.isEmpty()) {

                        BigDecimal subtotalDetalles = detalles.stream()
                                        .map(LineaFacturaPdf::subtotal)
                                        .reduce(
                                                        BigDecimal.ZERO,
                                                        BigDecimal::add);

                        if (subtotalDetalles.compareTo(
                                        factura.getSubtotal()) != 0) {

                                throw new IllegalStateException(
                                                "El detalle de venta no coincide con el subtotal.");
                        }
                }

                if (datos != null
                                && datos.totalPagado() != null) {

                        if (datos.totalPagado().signum() < 0
                                        || datos.totalPagado().compareTo(
                                                        factura.getTotalFactura()) > 0) {

                                throw new IllegalStateException(
                                                "El importe pagado no es válido.");
                        }

                        if (FACTURA_PAGADA.equals(
                                        factura.getIdEstado())
                                        && datos.totalPagado().compareTo(
                                                        factura.getTotalFactura()) != 0) {

                                throw new IllegalStateException(
                                                "El estado de la factura no coincide con los pagos.");
                        }
                }
        }

        /*
         * FORMATEAR IMPORTES MONETARIOS
         */

        private String formatoNumero(BigDecimal monto) {

                if (monto == null) {

                        return "No disponible";
                }

                DecimalFormatSymbols simbolos = new DecimalFormatSymbols(
                                Locale.forLanguageTag("es-CR"));

                simbolos.setDecimalSeparator(',');

                simbolos.setGroupingSeparator('.');

                DecimalFormat formato = new DecimalFormat(
                                "#,##0.00##",
                                simbolos);

                return formato.format(monto);
        }

        /*
         * FORMATEAR CANTIDADES
         */

        private String formatoCantidad(

                        BigDecimal cantidad

        ) {

                if (cantidad == null) {

                        return "";
                }

                return cantidad.stripTrailingZeros()
                                .toPlainString()
                                .replace('.', ',');
        }

        /*
         * OBTENER ESTADO DE FACTURACION
         */

        private String nombreEstado(Long idEstado) {

                if (FACTURA_PENDIENTE.equals(idEstado)) {

                        return "PENDIENTE DE PAGO";
                }

                if (FACTURA_PAGADA.equals(idEstado)) {

                        return "FACTURA PAGADA";
                }

                if (FACTURA_ANULADA.equals(idEstado)) {

                        return "FACTURA ANULADA";
                }

                return "ESTADO: "
                                + valorIdentificador(idEstado);
        }

        /*
         * OBTENER COLOR DEL ESTADO
         */

        private Color colorEstado(Long idEstado) {

                if (FACTURA_PAGADA.equals(idEstado)) {

                        return SUCCESS;
                }

                if (FACTURA_ANULADA.equals(idEstado)) {

                        return ACCENT;
                }

                if (FACTURA_PENDIENTE.equals(idEstado)) {

                        return WARNING;
                }

                return MUTED;
        }

        /*
         * VALIDAR TEXTO
         */

        private boolean tieneTexto(String valor) {

                return valor != null
                                && !valor.isBlank();
        }

        /*
         * OBTENER TEXTO SEGURO
         */

        private String valorTexto(String valor) {

                return tieneTexto(valor)
                                ? valor.trim()
                                : "No disponible";
        }

        /*
         * OBTENER IDENTIFICADOR SEGURO
         */

        private String valorIdentificador(Long valor) {

                return valor == null
                                ? "No disponible"
                                : valor.toString();
        }

        /*
         * UNIR INFORMACION
         */

        private String unirDatos(String... valores) {

                List<String> resultado = new ArrayList<>();

                for (String valor : valores) {

                        if (tieneTexto(valor)) {

                                resultado.add(valor.trim());
                        }
                }

                return String.join(" ", resultado);
        }
}
