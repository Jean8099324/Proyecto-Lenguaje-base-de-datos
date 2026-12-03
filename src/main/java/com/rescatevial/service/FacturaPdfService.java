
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

import com.rescatevial.domain.DetalleVenta;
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
         * PALETA EN ESCALA DE GRISES
         * (INSPIRADA EN FACTURAS ELECTRONICAS SOBRIAS)
         */

        private static final Color TITULO = new Color(68, 68, 68);

        private static final Color TEXT = new Color(51, 51, 51);

        private static final Color MUTED = new Color(117, 117, 117);

        private static final Color PANEL = new Color(243, 243, 243);

        private static final Color CABECERA = new Color(229, 229, 229);

        private static final Color TOTAL_FONDO = new Color(218, 218, 218);

        private static final Color BORDER = new Color(222, 222, 222);

        private static final Color SUCCESS = new Color(25, 135, 84);

        /*
         * DIMENSIONES DEL DOCUMENTO
         */

        private static final float ANCHO = PDRectangle.A4.getWidth();

        private static final float ALTO = PDRectangle.A4.getHeight();

        private static final float MARGEN = 30;

        private static final float DERECHA = ANCHO - MARGEN;

        private static final float ANCHO_UTIL = ANCHO - MARGEN * 2;

        private static final float LIMITE_INFERIOR = 65;

        private static final float TAMANO_TEXTO = 8;

        private static final float INTERLINEADO = 10;

        /*
         * COLUMNAS DEL DETALLE
         * (LAS COLUMNAS NUMERICAS SE ALINEAN A LA DERECHA)
         */

        private static final float COLUMNA_CODIGO = MARGEN + 8;

        private static final float COLUMNA_DESCRIPCION = MARGEN + 62;

        private static final float COLUMNA_CANTIDAD = DERECHA - 268;

        private static final float COLUMNA_UNIDAD = DERECHA - 262;

        private static final float COLUMNA_PRECIO = DERECHA - 192;

        private static final float COLUMNA_DESCUENTO = DERECHA - 152;

        private static final float COLUMNA_IVA_PORCENTAJE = DERECHA - 116;

        private static final float COLUMNA_IVA = DERECHA - 64;

        private static final float COLUMNA_TOTAL = DERECHA - 8;

        private static final float ANCHO_DESCRIPCION = COLUMNA_CANTIDAD - 28 - COLUMNA_DESCRIPCION;

        /*
         * RESUMEN: PANEL DE PAGOS Y CUADRO DE TOTALES
         */

        private static final float ANCHO_PAGOS = ANCHO_UTIL * 0.48f;

        private static final float ALTO_FILA_TOTAL = 17;

        /*
         * ESTADOS DE FACTURACION
         */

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
         * CONSTRUIR LINEAS DEL DOCUMENTO DESDE EL DETALLE DE VENTA
         *
         * UTILIZA LOS SERVICIOS Y REPUESTOS REGISTRADOS
         * EN LA VENTA (NO LOS PRECIOS ACTUALES DEL CATALOGO).
         * LO COMPARTEN EL PORTAL DEL CLIENTE Y LA ADMINISTRACION
         * PARA QUE AMBOS VEAN EL MISMO DOCUMENTO.
         */

        public static List<LineaFacturaPdf> lineasDesdeDetallesVenta(
                        List<DetalleVenta> detalles) {

                if (detalles == null || detalles.isEmpty()) {

                        throw new IllegalStateException(
                                        "La factura no contiene detalles registrados.");
                }

                List<LineaFacturaPdf> lineas = new ArrayList<>();

                for (DetalleVenta detalle : detalles) {

                        if (detalle == null) {

                                throw new IllegalStateException(
                                                "Existe un detalle de factura inválido.");
                        }

                        if (!detalle.isActivo()) {

                                continue;
                        }

                        if (!detalle.isTipoValido()
                                        || !detalle.isImporteValido()) {

                                throw new IllegalStateException(
                                                "Existe un concepto de facturación inválido.");
                        }

                        if (detalle.getDescripcion() == null
                                        || detalle.getDescripcion().isBlank()) {

                                throw new IllegalStateException(
                                                "Existe un concepto sin descripción.");
                        }

                        String codigo;

                        if (detalle.isServicio()) {

                                codigo = "SER-"
                                                + detalle.getIdServicioIncidente();

                        } else if (detalle.isRepuesto()) {

                                codigo = String.format(
                                                "REP-%06d",
                                                detalle.getIdRepuesto());

                        } else {

                                throw new IllegalStateException(
                                                "No fue posible identificar el concepto.");
                        }

                        lineas.add(
                                        new LineaFacturaPdf(
                                                        codigo,
                                                        detalle.getDescripcion(),
                                                        detalle.getCantidad(),
                                                        detalle.getPrecioUnitario()));
                }

                if (lineas.isEmpty()) {

                        throw new IllegalStateException(
                                        "La factura no contiene detalles activos.");
                }

                return List.copyOf(lineas);
        }

        /*
         * GENERAR FACTURA POR IDENTIFICADOR
         *
         * CONSERVA LA COMPATIBILIDAD CON LOS
         * CONTROLADORES EXISTENTES.
         */

        /*
         * FACTURA EN PAGINA (PORTAL DEL CLIENTE)
         *
         * MISMOS DATOS QUE EL PDF: EMISOR, FILAS CON CODIGO, UNIDAD,
         * DESCUENTO E IVA, SERVICIOS Y MERCANCIAS, Y TOTAL EN LETRAS.
         * LOS CALCULOS SON LOS MISMOS QUE USA EL DOCUMENTO.
         */

        public record EmisorFactura(String nombre, String identificacion, String telefono,
                        String correo, String direccion, String actividad) {
        }

        public record FilaFactura(String codigo, String descripcion, BigDecimal cantidad, String unidad,
                        BigDecimal precioUnitario, BigDecimal descuento, BigDecimal ivaPorcentaje,
                        BigDecimal iva, BigDecimal total) {
        }

        public record VistaFactura(EmisorFactura emisor, List<FilaFactura> filas, BigDecimal servicios,
                        BigDecimal mercancias, String totalEnLetras) {
        }

        public VistaFactura vistaFactura(
                        BigDecimal subtotal,
                        BigDecimal impuestos,
                        BigDecimal totalFactura,
                        List<LineaFacturaPdf> lineas) {

                BigDecimal tasa = tasaIva(subtotal, impuestos);
                List<FilaFactura> filas = new ArrayList<>();
                BigDecimal servicios = BigDecimal.ZERO;
                BigDecimal mercancias = BigDecimal.ZERO;

                for (LineaFacturaPdf linea : lineas) {
                        BigDecimal importe = linea.subtotal();
                        BigDecimal iva = importe.multiply(tasa)
                                        .setScale(2, java.math.RoundingMode.HALF_UP);
                        filas.add(new FilaFactura(
                                        linea.codigo(),
                                        linea.descripcion(),
                                        linea.cantidad(),
                                        unidadMedida(linea),
                                        linea.precioUnitario(),
                                        BigDecimal.ZERO,
                                        tasa.movePointRight(2).setScale(2, java.math.RoundingMode.HALF_UP),
                                        iva,
                                        importe.add(iva)));
                        if (esRepuesto(linea)) {
                                mercancias = mercancias.add(importe);
                        } else {
                                servicios = servicios.add(importe);
                        }
                }

                EmisorFactura emisor = new EmisorFactura(nombreEmpresa, identificacionEmpresa,
                                telefonoEmpresa, correoEmpresa, direccionEmpresa, actividadEmpresa);

                return new VistaFactura(emisor, filas, servicios, mercancias,
                                montoEnLetras(totalFactura));
        }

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
                                                        posicionDescripcion == 0,
                                                        tasaIva(factura));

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
                                                        factura,
                                                        datos,
                                                        detalles);

                                        if (y - alturaResumen >= LIMITE_INFERIOR) {

                                                dibujarResumen(
                                                                contenido,
                                                                factura,
                                                                datos,
                                                                detalles,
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
         *
         * ESTILO SOBRIO EN ESCALA DE GRISES:
         * MARCA A LA IZQUIERDA, TITULO Y DATOS DEL
         * COMPROBANTE A LA DERECHA, Y PANELES GRISES
         * PARA EL EMISOR Y EL RECEPTOR.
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
                                        superior - 40,
                                        40,
                                        40);
                }

                float posicionMarca = logo == null
                                ? MARGEN
                                : MARGEN + 48;

                escribirTexto(
                                contenido,
                                negrita,
                                14,
                                posicionMarca,
                                superior - 16,
                                "Rescate Vial CR",
                                TITULO);

                escribirTexto(
                                contenido,
                                normal,
                                7,
                                posicionMarca,
                                superior - 28,
                                "Sistema Integral de Asistencia Vial",
                                MUTED);

                /*
                 * TITULO Y DATOS DEL COMPROBANTE
                 */

                escribirDerecha(
                                contenido,
                                negrita,
                                20,
                                DERECHA,
                                superior - 16,
                                "FACTURA",
                                TITULO);

                String fecha = factura.getFechaFactura() == null
                                ? "No registrada"
                                : factura.getFechaFactura().format(
                                                DateTimeFormatter.ofPattern(
                                                                "dd/MM/yyyy"));

                float yDato = superior - 31;

                yDato = escribirDatoDerecha(
                                contenido,
                                normal,
                                negrita,
                                yDato,
                                "Consecutivo:",
                                consecutivo,
                                TEXT);

                yDato = escribirDatoDerecha(
                                contenido,
                                normal,
                                negrita,
                                yDato,
                                "Fecha:",
                                unirDatos(
                                                fecha,
                                                factura.getHoraFactura()),
                                TEXT);

                yDato = escribirDatoDerecha(
                                contenido,
                                normal,
                                negrita,
                                yDato,
                                "Moneda:",
                                "CRC",
                                TEXT);

                /*
                 * CONDICION DE VENTA (POR DEFECTO, CONTADO)
                 */

                String condicionVenta = datos != null
                                && datos.condicionVenta() != null
                                && !datos.condicionVenta().isBlank()
                                                ? datos.condicionVenta().trim()
                                                : "Contado";

                yDato = escribirDatoDerecha(
                                contenido,
                                normal,
                                negrita,
                                yDato,
                                "Condición:",
                                condicionVenta,
                                TEXT);

                float y = Math.min(
                                superior - 48,
                                yDato) - 4;

                linea(
                                contenido,
                                MARGEN,
                                y,
                                DERECHA,
                                y,
                                BORDER,
                                0.6f);

                y -= 10;

                /*
                 * PANEL DEL EMISOR
                 */

                List<String> emisor = new ArrayList<>();

                if (tieneTexto(actividadEmpresa)) {

                        emisor.add(actividadEmpresa.trim());
                }

                if (tieneTexto(identificacionEmpresa)) {

                        emisor.add("Identificación: "
                                        + identificacionEmpresa.trim());
                }

                String contactoEmpresa = unirConSeparador(
                                tieneTexto(telefonoEmpresa)
                                                ? "Tel: " + telefonoEmpresa.trim()
                                                : null,
                                correoEmpresa);

                if (tieneTexto(contactoEmpresa)) {

                        emisor.add(contactoEmpresa);
                }

                if (tieneTexto(direccionEmpresa)) {

                        emisor.add(direccionEmpresa.trim());
                }

                y = dibujarPanel(
                                contenido,
                                normal,
                                negrita,
                                y,
                                "Emisor",
                                nombreEmpresa,
                                emisor);

                y -= 8;

                /*
                 * PANEL DEL RECEPTOR
                 *
                 * LOS DATOS NO DISPONIBLES SE OMITEN
                 * EN LUGAR DE MOSTRAR "NO DISPONIBLE".
                 */

                List<String> receptor = new ArrayList<>();

                String nombreCliente = datos == null
                                ? null
                                : datos.nombreCliente();

                if (datos != null) {

                        if (tieneTexto(datos.identificacionCliente())) {

                                receptor.add("Identificación: "
                                                + datos.identificacionCliente().trim());
                        }

                        String contactoCliente = unirConSeparador(
                                        datos.correoCliente(),
                                        tieneTexto(datos.telefonoCliente())
                                                        ? "Tel: " + datos.telefonoCliente().trim()
                                                        : null);

                        if (tieneTexto(contactoCliente)) {

                                receptor.add(contactoCliente);
                        }

                        if (tieneTexto(datos.direccionCliente())) {

                                receptor.add("Dirección: "
                                                + datos.direccionCliente().trim());
                        }

                        String vehiculo = unirConSeparador(
                                        tieneTexto(datos.vehiculo())
                                                        ? "Vehículo: " + datos.vehiculo().trim()
                                                        : null,
                                        tieneTexto(datos.placa())
                                                        ? "Placa: " + datos.placa().trim()
                                                        : null);

                        if (tieneTexto(vehiculo)) {

                                receptor.add(vehiculo);
                        }

                        String referencias = unirConSeparador(
                                        datos.idIncidente() == null
                                                        ? null
                                                        : "Incidente: " + datos.idIncidente(),
                                        datos.idProforma() == null
                                                        ? null
                                                        : "Proforma: " + datos.idProforma(),
                                        factura.getIdVenta() == null
                                                        ? null
                                                        : "Venta: " + factura.getIdVenta());

                        if (tieneTexto(referencias)) {

                                receptor.add(referencias);
                        }
                }

                y = dibujarPanel(
                                contenido,
                                normal,
                                negrita,
                                y,
                                "Receptor",
                                nombreCliente != null && !nombreCliente.isBlank()
                                                ? nombreCliente.trim()
                                                : "Cliente no disponible",
                                receptor);

                /*
                 * EVITAR QUE DATOS EXCEPCIONALMENTE LARGOS
                 * IMPIDAN LA PAGINACION DEL DOCUMENTO.
                 */

                if (y < LIMITE_INFERIOR + 70) {

                        throw new IllegalStateException(
                                        "Los datos del encabezado exceden el espacio disponible.");
                }

                return y - 12;
        }

        /*
         * ESCRIBIR UN DATO DEL COMPROBANTE ALINEADO A LA DERECHA
         *
         * LA ETIQUETA VA EN NEGRITA Y EL VALOR EN TEXTO NORMAL.
         */

        private float escribirDatoDerecha(

                        PDPageContentStream contenido,

                        PDType1Font normal,

                        PDType1Font negrita,

                        float y,

                        String etiqueta,

                        String valor,

                        Color colorValor

        ) throws IOException {

                float anchoValor = medirTexto(
                                normal,
                                7.5f,
                                valor);

                escribirDerecha(
                                contenido,
                                normal,
                                7.5f,
                                DERECHA,
                                y,
                                valor,
                                colorValor);

                escribirDerecha(
                                contenido,
                                negrita,
                                7.5f,
                                DERECHA - anchoValor - 3,
                                y,
                                etiqueta,
                                TEXT);

                return y - 10;
        }

        /*
         * DIBUJAR PANEL GRIS CON TITULO, NOMBRE Y RENGLONES
         */

        private float dibujarPanel(

                        PDPageContentStream contenido,

                        PDType1Font normal,

                        PDType1Font negrita,

                        float y,

                        String titulo,

                        String nombre,

                        List<String> lineas

        ) throws IOException {

                float anchoTexto = ANCHO_UTIL - 24;

                List<String> nombreLineas = dividirTexto(
                                negrita,
                                8.5f,
                                nombre,
                                anchoTexto);

                List<String> renglones = new ArrayList<>();

                for (String linea : lineas) {

                        renglones.addAll(
                                        dividirTexto(
                                                        normal,
                                                        7.5f,
                                                        linea,
                                                        anchoTexto));
                }

                float alto = 10
                                + 12
                                + nombreLineas.size() * 11
                                + renglones.size() * 10
                                + 4;

                rectangulo(
                                contenido,
                                MARGEN,
                                y - alto,
                                ANCHO_UTIL,
                                alto,
                                PANEL);

                float textoY = y - 17;

                escribirTexto(
                                contenido,
                                negrita,
                                8,
                                MARGEN + 12,
                                textoY,
                                titulo,
                                TITULO);

                textoY -= 12;

                for (String linea : nombreLineas) {

                        escribirTexto(
                                        contenido,
                                        negrita,
                                        8.5f,
                                        MARGEN + 12,
                                        textoY,
                                        linea,
                                        TEXT);

                        textoY -= 11;
                }

                for (String linea : renglones) {

                        escribirTexto(
                                        contenido,
                                        normal,
                                        7.5f,
                                        MARGEN + 12,
                                        textoY,
                                        linea,
                                        TEXT);

                        textoY -= 10;
                }

                return y - alto;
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
                                        y - 28,
                                        28,
                                        28);
                }

                escribirTexto(
                                contenido,
                                negrita,
                                11,
                                logo == null
                                                ? MARGEN
                                                : MARGEN + 36,
                                y - 12,
                                "Rescate Vial CR",
                                TITULO);

                escribirDerecha(
                                contenido,
                                negrita,
                                10,
                                DERECHA,
                                y - 12,
                                "FACTURA N.º " + consecutivo,
                                TITULO);

                escribirDerecha(
                                contenido,
                                normal,
                                7.5f,
                                DERECHA,
                                y - 24,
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

                return y - 46;
        }

        /*
         * ENCABEZADO DE LA TABLA
         */

        private float dibujarEncabezadoTabla(

                        PDPageContentStream contenido,

                        PDType1Font negrita,

                        float y

        ) throws IOException {

                float alto = 18;

                rectangulo(
                                contenido,
                                MARGEN,
                                y - alto,
                                ANCHO_UTIL,
                                alto,
                                CABECERA);

                float textoY = y - 12;

                escribirTexto(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_CODIGO,
                                textoY,
                                "Código",
                                TEXT);

                escribirTexto(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_DESCRIPCION,
                                textoY,
                                "Descripción",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_CANTIDAD,
                                textoY,
                                "Cant",
                                TEXT);

                escribirTexto(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_UNIDAD,
                                textoY,
                                "UM",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_PRECIO,
                                textoY,
                                "Precio",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_DESCUENTO,
                                textoY,
                                "Desc",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_IVA_PORCENTAJE,
                                textoY,
                                "IVA %",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_IVA,
                                textoY,
                                "IVA",
                                TEXT);

                escribirDerecha(
                                contenido,
                                negrita,
                                7.5f,
                                COLUMNA_TOTAL,
                                textoY,
                                "Total",
                                TEXT);

                return y - alto;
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

                        boolean mostrarImportes,

                        BigDecimal tasaIva

        ) throws IOException {

                float altura = descripcion.size()
                                * INTERLINEADO + 8;

                float textoY = y - 12;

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
                                                        COLUMNA_DESCRIPCION - COLUMNA_CODIGO - 6),
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_CANTIDAD,
                                        textoY,
                                        formatoCantidad(detalle.cantidad()),
                                        TEXT);

                        escribirTexto(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_UNIDAD,
                                        textoY,
                                        unidadMedida(detalle),
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_PRECIO,
                                        textoY,
                                        formatoNumero(
                                                        detalle.precioUnitario()),
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_DESCUENTO,
                                        textoY,
                                        formatoNumero(BigDecimal.ZERO),
                                        TEXT);

                        /*
                         * IVA DE LA LINEA: SUBTOTAL POR LA TASA
                         * DE LA FACTURA (IMPUESTOS / SUBTOTAL).
                         */

                        BigDecimal ivaLinea = detalle.subtotal()
                                        .multiply(tasaIva)
                                        .setScale(2, java.math.RoundingMode.HALF_UP);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_IVA_PORCENTAJE,
                                        textoY,
                                        formatoCantidad(
                                                        tasaIva.movePointRight(2)
                                                                        .setScale(2, java.math.RoundingMode.HALF_UP))
                                                        + "%",
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_IVA,
                                        textoY,
                                        formatoNumero(ivaLinea),
                                        TEXT);

                        escribirDerecha(
                                        contenido,
                                        normal,
                                        TAMANO_TEXTO,
                                        COLUMNA_TOTAL,
                                        textoY,
                                        formatoNumero(
                                                        detalle.subtotal().add(ivaLinea)),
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
                                0.5f);

                return y - altura;
        }

        /*
         * TASA DE IVA DE LA FACTURA
         *
         * ORACLE GUARDA EL IVA TOTAL (TOTAL_IMPUESTOS),
         * NO POR LINEA. LA TASA SE OBTIENE COMO
         * IMPUESTOS / SUBTOTAL (EJ. 13% = 0.13).
         */

        private BigDecimal tasaIva(Factura factura) {

                return tasaIva(factura.getSubtotal(), factura.getTotalImpuestos());
        }

        private static BigDecimal tasaIva(BigDecimal subtotal, BigDecimal impuestos) {

                if (subtotal == null
                                || subtotal.signum() == 0
                                || impuestos == null) {

                        return BigDecimal.ZERO;
                }

                return impuestos.divide(subtotal, 4, java.math.RoundingMode.HALF_UP);
        }

        private String unidadMedida(LineaFacturaPdf detalle) {

                return esRepuesto(detalle)
                                ? "Unid"
                                : "Sp";
        }

        /*
         * IDENTIFICAR SI LA LINEA ES UN REPUESTO (MERCANCIA)
         */

        private static boolean esRepuesto(LineaFacturaPdf detalle) {

                return detalle.codigo() != null
                                && detalle.codigo().trim().toUpperCase(Locale.ROOT).startsWith("REP");
        }

        /*
         * FILAS DEL CUADRO DE TOTALES
         *
         * TIPO 0 = NORMAL, 1 = TOTAL DEL COMPROBANTE,
         * 2 = TOTAL PAGADO, 3 = SALDO PENDIENTE.
         */

        private record FilaTotal(String etiqueta, BigDecimal monto, int tipo) {
        }

        private List<FilaTotal> filasTotales(

                        Factura factura,

                        DatosFacturaPdf datos,

                        List<LineaFacturaPdf> detalles

        ) {

                List<FilaTotal> filas = new ArrayList<>();

                if (!detalles.isEmpty()) {

                        BigDecimal servicios = BigDecimal.ZERO;

                        BigDecimal mercancias = BigDecimal.ZERO;

                        for (LineaFacturaPdf detalle : detalles) {

                                if (esRepuesto(detalle)) {

                                        mercancias = mercancias.add(detalle.subtotal());

                                } else {

                                        servicios = servicios.add(detalle.subtotal());
                                }
                        }

                        filas.add(new FilaTotal("Servicios", servicios, 0));

                        filas.add(new FilaTotal("Mercancías (repuestos)", mercancias, 0));
                }

                filas.add(new FilaTotal("Subtotal", factura.getSubtotal(), 0));

                filas.add(new FilaTotal("Descuentos", factura.getTotalDeducciones(), 0));

                filas.add(new FilaTotal("Impuestos (IVA)", factura.getTotalImpuestos(), 0));

                filas.add(new FilaTotal("TOTAL COMPROBANTE", factura.getTotalFactura(), 1));

                if (datos != null
                                && datos.totalPagado() != null) {

                        filas.add(new FilaTotal("Total pagado", datos.totalPagado(), 2));

                        if (!FACTURA_ANULADA.equals(
                                        factura.getIdEstado())) {

                                filas.add(new FilaTotal(
                                                "Saldo pendiente",
                                                factura.getTotalFactura()
                                                                .subtract(datos.totalPagado()),
                                                3));
                        }
                }

                return filas;
        }

        /*
         * RENGLONES DEL PANEL DE PAGOS
         * (PAGOS, MONTO EN LETRAS Y OBSERVACIONES)
         */

        private record Renglon(String texto, boolean negrita, float espacio) {
        }

        private List<Renglon> renglonesPagos(

                        PDType1Font normal,

                        Factura factura,

                        DatosFacturaPdf datos

        ) throws IOException {

                float ancho = ANCHO_PAGOS - 24;

                List<Renglon> renglones = new ArrayList<>();

                String pagos;

                if (datos == null
                                || datos.totalPagado() == null) {

                        pagos = "Información de pagos no disponible.";

                } else if (datos.totalPagado().signum() == 0) {

                        pagos = "No se registran pagos para esta factura.";

                } else {

                        pagos = (tieneTexto(datos.medioPago())
                                        ? datos.medioPago().trim()
                                        : "Pagos registrados")
                                        + " — "
                                        + formatoNumero(datos.totalPagado());
                }

                renglones.add(new Renglon("Pagos", true, 0));

                for (String linea : dividirTexto(normal, 7.5f, pagos, ancho)) {

                        renglones.add(new Renglon(linea, false, 0));
                }

                renglones.add(new Renglon("Total en letras", true, 6));

                for (String linea : dividirTexto(
                                normal,
                                7.5f,
                                montoEnLetras(factura.getTotalFactura()),
                                ancho)) {

                        renglones.add(new Renglon(linea, false, 0));
                }

                if (datos != null
                                && tieneTexto(datos.observaciones())) {

                        renglones.add(new Renglon("Observaciones", true, 6));

                        for (String linea : dividirTexto(
                                        normal,
                                        7.5f,
                                        datos.observaciones(),
                                        ancho)) {

                                renglones.add(new Renglon(linea, false, 0));
                        }
                }

                return renglones;
        }

        /*
         * ALTURA DEL PANEL DE PAGOS
         */

        private float alturaPanelPagos(List<Renglon> renglones) {

                float alto = 16;

                for (Renglon renglon : renglones) {

                        alto += 11 + renglon.espacio();
                }

                return alto;
        }

        /*
         * CALCULAR ALTURA DEL RESUMEN
         */

        private float calcularAlturaResumen(

                        PDType1Font normal,

                        Factura factura,

                        DatosFacturaPdf datos,

                        List<LineaFacturaPdf> detalles

        ) throws IOException {

                float izquierda = alturaPanelPagos(
                                renglonesPagos(
                                                normal,
                                                factura,
                                                datos));

                float derecha = filasTotales(
                                factura,
                                datos,
                                detalles).size() * ALTO_FILA_TOTAL;

                float altura = Math.max(izquierda, derecha) + 12;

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
         *
         * IZQUIERDA: PAGOS, MONTO EN LETRAS Y OBSERVACIONES.
         * DERECHA: CUADRO DE TOTALES CON EL TOTAL RESALTADO.
         */

        private void dibujarResumen(

                        PDPageContentStream contenido,

                        Factura factura,

                        DatosFacturaPdf datos,

                        List<LineaFacturaPdf> detalles,

                        PDType1Font normal,

                        PDType1Font negrita,

                        float y

        ) throws IOException {

                /*
                 * PANEL DE PAGOS
                 */

                List<Renglon> renglones = renglonesPagos(
                                normal,
                                factura,
                                datos);

                float altoPagos = alturaPanelPagos(renglones);

                rectangulo(
                                contenido,
                                MARGEN,
                                y - altoPagos,
                                ANCHO_PAGOS,
                                altoPagos,
                                PANEL);

                float textoY = y - 17;

                for (Renglon renglon : renglones) {

                        textoY -= renglon.espacio();

                        escribirTexto(
                                        contenido,
                                        renglon.negrita()
                                                        ? negrita
                                                        : normal,
                                        renglon.negrita()
                                                        ? 8
                                                        : 7.5f,
                                        MARGEN + 12,
                                        textoY,
                                        renglon.texto(),
                                        renglon.negrita()
                                                        ? TITULO
                                                        : TEXT);

                        textoY -= 11;
                }

                /*
                 * CUADRO DE TOTALES
                 */

                float xTotales = DERECHA - ANCHO_PAGOS;

                List<FilaTotal> filas = filasTotales(
                                factura,
                                datos,
                                detalles);

                float yFila = y;

                for (int i = 0; i < filas.size(); i++) {

                        FilaTotal fila = filas.get(i);

                        boolean total = fila.tipo() == 1;

                        boolean resaltada = total || fila.tipo() == 3;

                        rectangulo(
                                        contenido,
                                        xTotales,
                                        yFila - ALTO_FILA_TOTAL,
                                        ANCHO_PAGOS,
                                        ALTO_FILA_TOTAL,
                                        total
                                                        ? TOTAL_FONDO
                                                        : PANEL);

                        PDType1Font fuente = resaltada
                                        ? negrita
                                        : normal;

                        float tamano = total
                                        ? 9
                                        : 8;

                        Color color = fila.tipo() == 2
                                        ? SUCCESS
                                        : TEXT;

                        float filaTextoY = yFila - ALTO_FILA_TOTAL / 2 - tamano / 3;

                        escribirTexto(
                                        contenido,
                                        fuente,
                                        tamano,
                                        xTotales + 10,
                                        filaTextoY,
                                        fila.etiqueta(),
                                        color);

                        escribirDerecha(
                                        contenido,
                                        fuente,
                                        tamano,
                                        DERECHA - 10,
                                        filaTextoY,
                                        formatoNumero(fila.monto()),
                                        color);

                        /*
                         * SEPARADOR ENTRE FILAS
                         */

                        if (i < filas.size() - 1
                                        && !total
                                        && filas.get(i + 1).tipo() != 1) {

                                linea(
                                                contenido,
                                                xTotales + 8,
                                                yFila - ALTO_FILA_TOTAL,
                                                DERECHA - 8,
                                                yFila - ALTO_FILA_TOTAL,
                                                BORDER,
                                                0.5f);
                        }

                        yFila -= ALTO_FILA_TOTAL;
                }
        }

        /*
         * MONTO EN LETRAS
         *
         * EJEMPLO: 142500.00 -> CIENTO CUARENTA Y DOS MIL
         * QUINIENTOS COLONES CON 00/100
         */

        private static final String[] UNIDADES_LETRAS = {
                        "", "UNO", "DOS", "TRES", "CUATRO", "CINCO", "SEIS", "SIETE", "OCHO", "NUEVE",
                        "DIEZ", "ONCE", "DOCE", "TRECE", "CATORCE", "QUINCE", "DIECISÉIS", "DIECISIETE",
                        "DIECIOCHO", "DIECINUEVE", "VEINTE", "VEINTIUNO", "VEINTIDÓS", "VEINTITRÉS",
                        "VEINTICUATRO", "VEINTICINCO", "VEINTISÉIS", "VEINTISIETE", "VEINTIOCHO",
                        "VEINTINUEVE" };

        private static final String[] DECENAS_LETRAS = {
                        "", "DIEZ", "VEINTE", "TREINTA", "CUARENTA", "CINCUENTA", "SESENTA",
                        "SETENTA", "OCHENTA", "NOVENTA" };

        private static final String[] CENTENAS_LETRAS = {
                        "", "CIENTO", "DOSCIENTOS", "TRESCIENTOS", "CUATROCIENTOS", "QUINIENTOS",
                        "SEISCIENTOS", "SETECIENTOS", "OCHOCIENTOS", "NOVECIENTOS" };

        private String montoEnLetras(BigDecimal monto) {

                if (monto == null) {

                        return "No disponible";
                }

                BigDecimal redondeado = monto.setScale(
                                2,
                                java.math.RoundingMode.HALF_UP);

                long entero = redondeado.longValue();

                int centimos = redondeado
                                .subtract(BigDecimal.valueOf(entero))
                                .movePointRight(2)
                                .intValue();

                String moneda = entero == 1
                                ? " COLÓN"
                                : " COLONES";

                String letras = entero == 1
                                ? "UN"
                                : enteroEnLetras(entero);

                return letras
                                + moneda
                                + " CON "
                                + String.format("%02d", centimos)
                                + "/100";
        }

        private String enteroEnLetras(long numero) {

                if (numero == 0) {

                        return "CERO";
                }

                long millones = numero / 1_000_000;

                int miles = (int) ((numero / 1000) % 1000);

                int resto = (int) (numero % 1000);

                List<String> partes = new ArrayList<>();

                if (millones > 0) {

                        partes.add(millones == 1
                                        ? "UN MILLÓN"
                                        : apocope(enteroEnLetras(millones)) + " MILLONES");
                }

                if (miles > 0) {

                        partes.add(miles == 1
                                        ? "MIL"
                                        : apocope(menorDeMil(miles)) + " MIL");
                }

                if (resto > 0) {

                        partes.add(menorDeMil(resto));
                }

                return String.join(" ", partes);
        }

        private String menorDeMil(int numero) {

                if (numero == 100) {

                        return "CIEN";
                }

                StringBuilder texto = new StringBuilder(
                                CENTENAS_LETRAS[numero / 100]);

                int resto = numero % 100;

                if (resto > 0) {

                        if (texto.length() > 0) {

                                texto.append(' ');
                        }

                        if (resto < 30) {

                                texto.append(UNIDADES_LETRAS[resto]);

                        } else {

                                texto.append(DECENAS_LETRAS[resto / 10]);

                                if (resto % 10 > 0) {

                                        texto.append(" Y ")
                                                        .append(UNIDADES_LETRAS[resto % 10]);
                                }
                        }
                }

                return texto.toString();
        }

        /*
         * "UNO" SE CONVIERTE EN "UN" ANTES DE MIL O MILLONES
         * (VEINTIUNO MIL -> VEINTIÚN MIL)
         */

        private String apocope(String texto) {

                if (texto.endsWith("VEINTIUNO")) {

                        return texto.substring(0, texto.length() - 3) + "ÚN";
                }

                if (texto.endsWith("UNO")) {

                        return texto.substring(0, texto.length() - 1);
                }

                return texto;
        }

        /*
         * UNIR DATOS CON SEPARADOR, OMITIENDO LOS VACIOS
         */

        private String unirConSeparador(String... valores) {

                List<String> resultado = new ArrayList<>();

                for (String valor : valores) {

                        if (tieneTexto(valor)) {

                                resultado.add(valor.trim());
                        }
                }

                return String.join("  |  ", resultado);
        }

        /*
         * AGREGAR PIE DE PAGINA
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

                                linea(
                                                contenido,
                                                MARGEN,
                                                46,
                                                DERECHA,
                                                46,
                                                BORDER,
                                                0.6f);

                                escribirTexto(
                                                contenido,
                                                normal,
                                                7,
                                                MARGEN,
                                                34,
                                                "Rescate Vial CR  ·  Documento interno de facturación. Gracias por su confianza.",
                                                MUTED);

                                escribirDerecha(
                                                contenido,
                                                normal,
                                                7,
                                                DERECHA,
                                                34,
                                                "Factura N.º "
                                                                + consecutivo
                                                                + "  ·  Página "
                                                                + (i + 1)
                                                                + " de "
                                                                + totalPaginas,
                                                MUTED);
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
                                        .map(linea -> linea.subtotal())
                                        .reduce(
                                                        BigDecimal.ZERO,
                                                        (acumulado, valor) -> acumulado.add(valor));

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
