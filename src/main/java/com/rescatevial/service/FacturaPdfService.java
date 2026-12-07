package com.rescatevial.service;

import com.rescatevial.domain.DetalleVenta;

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
import com.rescatevial.domain.Proforma;

/*
 * PANTALLA 24: FACTURACION
 *
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * SERVICIO ENCARGADO DE GENERAR FACTURAS
 * Y PROFORMAS EN FORMATO PDF UTILIZANDO
 * APACHE PDFBOX Y LOS DATOS DE ORACLE.
 *
 * CARACTERISTICAS:
 *
 * - DOCUMENTOS TAMAÑO A4.
 * - LOGO CORPORATIVO ORIGINAL.
 * - CONSECUTIVO ORIGINAL DE FACTURACION.
 * - IDENTIFICADOR Y VERSION DE PROFORMA.
 * - ENCABEZADO COMPACTO.
 * - DATOS DEL EMISOR Y RECEPTOR.
 * - INFORMACION COMPLETA DEL VEHICULO.
 * - INFORMACION DEL INCIDENTE Y TALLER.
 * - DETALLE DE SERVICIOS Y REPUESTOS.
 * - VALIDACION DE IMPORTES FINANCIEROS.
 * - INFORMACION DE PAGOS REGISTRADOS.
 * - PAGINACION AUTOMATICA.
 * - GENERACION DE DOCUMENTOS EN MEMORIA.
 * - SIN SALDO PENDIENTE EN EL PDF.
 * - SIN ENLACES NI BOTONES EN EL PDF.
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
         *
         * SE AMPLIA EL ESPACIO DE LA DESCRIPCION
         * PARA MOSTRAR SERVICIOS Y REPUESTOS.
         */

        private static final float COLUMNA_CODIGO = MARGEN + 4;

        private static final float COLUMNA_CANTIDAD = MARGEN + 105;

        private static final float COLUMNA_DESCRIPCION = MARGEN + 115;

        private static final float COLUMNA_PRECIO = DERECHA - 95;

        private static final float COLUMNA_SUBTOTAL = DERECHA - 4;

        private static final float ANCHO_PRECIO = 82;

        private static final float ANCHO_SUBTOTAL = 82;

        private static final float ANCHO_DESCRIPCION = COLUMNA_PRECIO
                        - ANCHO_PRECIO
                        - COLUMNA_DESCRIPCION
                        - 8;

        /*
         * ESTADOS DE FACTURACION
         */

        private static final Long FACTURA_PENDIENTE = 82L;

        private static final Long FACTURA_PAGADA = 83L;

        private static final Long FACTURA_ANULADA = 84L;

        /*
         * ESTADOS DE PROFORMAS
         */

        private static final Long PROFORMA_PENDIENTE = 27L;

        private static final Long PROFORMA_APROBADA = 24L;

        private static final Long PROFORMA_FACTURADA = 81L;

        /*
         * CONFIGURACION DEL LOGO CORPORATIVO
         */

        @Value("${rescatevial.factura.logo:classpath:/static/img/logo-factura.png}")
        private Resource logoEmpresa;

        /*
         * INFORMACION DEL EMISOR
         *
         * LOS DATOS SE OBTIENEN DESDE LA
         * CONFIGURACION DE LA APLICACION.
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

        // RECUPERAR DATOS REALES DE LA FACTURA DESDE ORACLE.
        private org.springframework.jdbc.core.JdbcTemplate jdbc;

        @org.springframework.beans.factory.annotation.Autowired
        void setJdbc(org.springframework.jdbc.core.JdbcTemplate jdbc) {
                this.jdbc = jdbc;
        }

        private DatosFacturaPdf completarDatosFactura(Long idFactura, DatosFacturaPdf anteriores) {
                if (jdbc == null)
                        return anteriores;
                return jdbc.queryForObject(
                                """
                                                SELECT TRIM(U.NOMBRE || ' ' || U.PRIMER_APELLIDO || ' ' || U.SEGUNDO_APELLIDO) NOMBRE,
                                                       (SELECT MIN(C.CORREO) FROM FIDE_CORREOS_TB C WHERE C.ID_USUARIO=U.ID_USUARIO AND C.ID_ESTADO=1) CORREO,
                                                       (SELECT MIN(T.NUMERO_TELEFONO) FROM FIDE_TELEFONOS_TB T WHERE T.ID_USUARIO=U.ID_USUARIO AND T.ID_ESTADO=1) TELEFONO,
                                                       (SELECT MIN(P.NOMBRE_PROVINCIA || ', ' || C.NOMBRE_CANTON || ', ' || D.NOMBRE_DISTRITO ||
                                                           CASE WHEN A.OTRAS_SENAS IS NOT NULL THEN ', ' || A.OTRAS_SENAS END)
                                                        FROM FIDE_DIRECCIONES_TB A
                                                        JOIN FIDE_PROVINCIAS_TB P ON P.ID_PROVINCIA=A.ID_PROVINCIA
                                                        JOIN FIDE_CANTONES_TB C ON C.ID_CANTON=A.ID_CANTON
                                                        JOIN FIDE_DISTRITOS_TB D ON D.ID_DISTRITO=A.ID_DISTRITO
                                                        WHERE A.ID_USUARIO=U.ID_USUARIO AND A.ID_ESTADO=1) DIRECCION,
                                                       V.PLACA, TRIM(M.NOMBRE_MARCA || ' ' || O.NOMBRE_MODELO || ' ' || TO_CHAR(A.ANIO)) VEHICULO,
                                                       V.CODIGO_CHASIS, T.NOMBRE_TALLER, TI.NOMBRE_TIPO_INCIDENTE,
                                                       I.ID_INCIDENTE, VE.ID_PROFORMA,
                                                       (SELECT NVL(SUM(P.MONTO_APORTADO),0) FROM FIDE_PAGOS_TB P WHERE P.ID_FACTURA=F.ID_FACTURA AND P.ID_ESTADO=1) PAGADO,
                                                       (SELECT LISTAGG(NOMBRE_METODO_PAGO, ', ') WITHIN GROUP (ORDER BY NOMBRE_METODO_PAGO)
                                                        FROM (SELECT DISTINCT M.NOMBRE_METODO_PAGO FROM FIDE_PAGOS_TB P
                                                              JOIN FIDE_METODOS_PAGO_TB M ON M.ID_METODO_PAGO=P.ID_METODO_PAGO
                                                              WHERE P.ID_FACTURA=? AND P.ID_ESTADO=1)) MEDIOS
                                                FROM FIDE_FACTURAS_TB F
                                                JOIN FIDE_VENTAS_TB VE ON VE.ID_VENTA=F.ID_VENTA
                                                JOIN FIDE_INCIDENTES_TB I ON I.ID_INCIDENTE=VE.ID_INCIDENTE
                                                LEFT JOIN FIDE_USUARIOS_TB U ON U.ID_USUARIO=I.ID_USUARIO
                                                JOIN FIDE_VEHICULOS_TB V ON V.ID_VEHICULO=I.ID_VEHICULO
                                                JOIN FIDE_MARCAS_TB M ON M.ID_MARCA=V.ID_MARCA
                                                JOIN FIDE_MODELOS_TB O ON O.ID_MODELO=V.ID_MODELO
                                                JOIN FIDE_ANIOS_TB A ON A.ID_ANIO=V.ID_ANIO
                                                LEFT JOIN FIDE_TALLERES_TB T ON T.ID_TALLER=I.ID_TALLER
                                                JOIN FIDE_TIPOS_INCIDENTES_TB TI ON TI.ID_TIPO_INCIDENTE=I.ID_TIPO_INCIDENTE
                                                WHERE F.ID_FACTURA=?
                                                """,
                                (rs, fila) -> new DatosFacturaPdf(
                                                rs.getString("NOMBRE"),
                                                anteriores == null ? null : anteriores.identificacionCliente(),
                                                rs.getString("CORREO"), rs.getString("TELEFONO"),
                                                rs.getString("DIRECCION"),
                                                rs.getString("PLACA"), rs.getString("VEHICULO"),
                                                rs.getLong("ID_INCIDENTE"),
                                                rs.getObject("ID_PROFORMA", Long.class),
                                                anteriores == null ? null : anteriores.condicionVenta(),
                                                rs.getString("MEDIOS"),
                                                anteriores == null ? null : anteriores.observaciones(),
                                                rs.getBigDecimal("PAGADO"), rs.getString("CODIGO_CHASIS"),
                                                rs.getString("NOMBRE_TALLER"),
                                                rs.getString("NOMBRE_TIPO_INCIDENTE")),
                                idFactura, idFactura);
        }

        /*
         * INFORMACION COMPLEMENTARIA DE LA FACTURA
         *
         * SE AGREGAN LOS DATOS DEL VEHICULO,
         * TALLER Y TIPO DE ATENCION.
         *
         * SE CONSERVA EL CONSTRUCTOR ORIGINAL
         * PARA MANTENER COMPATIBILIDAD CON LOS
         * CONTROLADORES EXISTENTES.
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

                        BigDecimal totalPagado,

                        String codigoChasis,

                        String nombreTaller,

                        String tipoAtencion

        ) {

                public DatosFacturaPdf(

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

                        this(

                                        nombreCliente,

                                        identificacionCliente,

                                        correoCliente,

                                        telefonoCliente,

                                        direccionCliente,

                                        placa,

                                        vehiculo,

                                        idIncidente,

                                        idProforma,

                                        condicionVenta,

                                        medioPago,

                                        observaciones,

                                        totalPagado,

                                        null,

                                        null,

                                        null);
                }
        }

        /*
         * INFORMACION COMPLEMENTARIA DE LA PROFORMA
         */

        public record DatosProformaPdf(

                        String nombreCliente,

                        String identificacionCliente,

                        String correoCliente,

                        String telefonoCliente,

                        String direccionCliente,

                        String placa,

                        String vehiculo,

                        Long idIncidente,

                        String observaciones,

                        String codigoChasis,

                        String nombreTaller,

                        String tipoAtencion

        ) {

                public DatosProformaPdf(

                                String nombreCliente,

                                String identificacionCliente,

                                String correoCliente,

                                String telefonoCliente,

                                String direccionCliente,

                                String placa,

                                String vehiculo,

                                Long idIncidente,

                                String observaciones

                ) {

                        this(

                                        nombreCliente,

                                        identificacionCliente,

                                        correoCliente,

                                        telefonoCliente,

                                        direccionCliente,

                                        placa,

                                        vehiculo,

                                        idIncidente,

                                        observaciones,

                                        null,

                                        null,

                                        null);
                }
        }

        /*
         * DETALLE DE SERVICIOS Y REPUESTOS
         *
         * UTILIZADO PARA FACTURAS Y PROFORMAS.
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
                                                "El detalle del documento no es válido.");
                        }

                        return cantidad.multiply(precioUnitario);
                }
        }

        /*
         * ESTRUCTURA INTERNA DEL DOCUMENTO PDF
         *
         * PERMITE UTILIZAR EL MISMO DISEÑO
         * PARA FACTURAS Y PROFORMAS.
         */

        private record DocumentoPdf(

                        boolean proforma,

                        String titulo,

                        String numero,

                        String fecha,

                        String estado,

                        Color colorEstado,

                        String version,

                        String venta,

                        String condicionVenta,

                        String nombreCliente,

                        String identificacionCliente,

                        String correoCliente,

                        String telefonoCliente,

                        String direccionCliente,

                        String placa,

                        String vehiculo,

                        Long idIncidente,

                        Long idProforma,

                        BigDecimal subtotal,

                        BigDecimal deducciones,

                        BigDecimal impuestos,

                        BigDecimal total,

                        BigDecimal totalPagado,

                        String medioPago,

                        String observaciones,

                        boolean anulado,

                        String codigoChasis,

                        String nombreTaller,

                        String tipoAtencion

        ) {
        }

        /*
         * GENERAR FACTURA POR IDENTIFICADOR
         *
         * CONSERVA COMPATIBILIDAD CON LOS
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

                if (!idFactura.equals(factura.getIdFactura())) {

                        throw new IllegalStateException(
                                        "La factura consultada no coincide con la solicitada.");
                }

                datos = completarDatosFactura(idFactura, datos);

                List<LineaFacturaPdf> lineas = prepararDetalles(detalles).stream()
                                .map(l -> l.codigo() != null && l.codigo().startsWith("SER-")
                                                && "MANO DE OBRA ESTIMADA EN TALLER"
                                                                .equalsIgnoreCase(l.descripcion().trim())
                                                                                ? new LineaFacturaPdf(l.codigo(),
                                                                                                "MANO DE OBRA REALIZADA EN TALLER",
                                                                                                l.cantidad(),
                                                                                                l.precioUnitario())
                                                                                : l)
                                .toList();

                validarImportes(

                                factura,

                                datos,

                                lineas);

                /*
                 * CONSERVAR EL CONSECUTIVO ORIGINAL
                 * ASIGNADO POR ORACLE.
                 */

                String consecutivo = obtenerConsecutivo(factura);

                String fecha = factura.getFechaFactura() == null

                                ? "No registrada"

                                : factura.getFechaFactura().format(
                                                DateTimeFormatter.ofPattern(
                                                                "dd/MM/yyyy"));

                fecha = unirDatos(

                                fecha,

                                factura.getHoraFactura());

                /*
                 * PREPARAR INFORMACION DE LA FACTURA
                 */

                DocumentoPdf documento = new DocumentoPdf(

                                false,

                                "Factura",

                                consecutivo,

                                fecha,

                                nombreEstado(factura.getIdEstado()),

                                colorEstado(factura.getIdEstado()),

                                null,

                                valorIdentificador(factura.getIdVenta()),

                                datos == null
                                                ? null
                                                : datos.condicionVenta(),

                                datos == null
                                                ? null
                                                : datos.nombreCliente(),

                                datos == null
                                                ? null
                                                : datos.identificacionCliente(),

                                datos == null
                                                ? null
                                                : datos.correoCliente(),

                                datos == null
                                                ? null
                                                : datos.telefonoCliente(),

                                datos == null
                                                ? null
                                                : datos.direccionCliente(),

                                datos == null
                                                ? null
                                                : datos.placa(),

                                datos == null
                                                ? null
                                                : datos.vehiculo(),

                                datos == null
                                                ? null
                                                : datos.idIncidente(),

                                datos == null
                                                ? null
                                                : datos.idProforma(),

                                factura.getSubtotal(),

                                factura.getTotalDeducciones(),

                                factura.getTotalImpuestos(),

                                factura.getTotalFactura(),

                                datos == null
                                                ? null
                                                : datos.totalPagado(),

                                datos == null
                                                ? null
                                                : datos.medioPago(),

                                datos == null
                                                ? null
                                                : datos.observaciones(),

                                FACTURA_ANULADA.equals(
                                                factura.getIdEstado()),

                                datos == null
                                                ? null
                                                : datos.codigoChasis(),

                                datos == null
                                                ? null
                                                : datos.nombreTaller(),

                                datos == null
                                                ? null
                                                : datos.tipoAtencion());

                return generarDocumento(

                                documento,

                                lineas);
        }

        /*
         * GENERAR PROFORMA EN FORMATO PDF
         *
         * LA PROFORMA DEBE SER CONSULTADA Y
         * VALIDADA PREVIAMENTE POR EL SERVICIO
         * ENCARGADO DE LAS COTIZACIONES.
         *
         * ESTE METODO NO APRUEBA LA PROFORMA,
         * NO GENERA FACTURAS Y NO REGISTRA PAGOS.
         */

        public byte[] generarProformaPdf(

                        Proforma proforma,

                        DatosProformaPdf datos,

                        List<LineaFacturaPdf> detalles

        ) throws IOException {

                validarProforma(proforma);

                List<LineaFacturaPdf> lineas = prepararDetalles(detalles);

                if (lineas.isEmpty()) {

                        throw new IllegalArgumentException(
                                        "La proforma no contiene servicios ni repuestos.");
                }

                /*
                 * VALIDAR TOTAL ESTIMADO DE LA PROFORMA
                 */

                BigDecimal totalDetalles = calcularTotalDetalles(lineas);

                if (totalDetalles.compareTo(
                                proforma.getTotalEstimado()) != 0) {

                        throw new IllegalStateException(
                                        "El detalle de la proforma no coincide con su total estimado.");
                }

                /*
                 * VALIDAR INCIDENTE ASOCIADO
                 */

                if (datos != null
                                && datos.idIncidente() != null
                                && !datos.idIncidente().equals(
                                                proforma.getIdIncidente())) {

                        throw new IllegalArgumentException(
                                        "La información no corresponde al incidente de la proforma.");
                }

                /*
                 * OBTENER FECHA ORIGINAL DE CREACION
                 */

                String fecha = proforma.getFechaCreacion() == null

                                ? "No registrada"

                                : proforma.getFechaCreacion().format(
                                                DateTimeFormatter.ofPattern(
                                                                "dd/MM/yyyy HH:mm:ss"));

                /*
                 * PREPARAR INFORMACION DE LA PROFORMA
                 */

                // CALCULAR IVA CON LA MISMA FORMULA DE FACTURACION EN ORACLE
                BigDecimal impuestos = totalDetalles.multiply(new BigDecimal("0.13"))
                                .setScale(4, java.math.RoundingMode.HALF_UP);
                BigDecimal totalConIva = totalDetalles.add(impuestos)
                                .setScale(2, java.math.RoundingMode.HALF_UP);
                impuestos = totalConIva.subtract(totalDetalles);

                DocumentoPdf documento = new DocumentoPdf(

                                true,

                                "Proforma",

                                proforma.getIdProforma().toString(),

                                fecha,

                                nombreEstadoProforma(proforma),

                                colorEstadoProforma(
                                                proforma.getIdEstado()),

                                proforma.getNumeroVersion() == null
                                                ? "No registrada"
                                                : proforma.getNumeroVersion().toString(),

                                null,

                                null,

                                datos == null
                                                ? null
                                                : datos.nombreCliente(),

                                datos == null
                                                ? null
                                                : datos.identificacionCliente(),

                                datos == null
                                                ? null
                                                : datos.correoCliente(),

                                datos == null
                                                ? null
                                                : datos.telefonoCliente(),

                                datos == null
                                                ? null
                                                : datos.direccionCliente(),

                                datos == null
                                                ? null
                                                : datos.placa(),

                                datos == null
                                                ? null
                                                : datos.vehiculo(),

                                proforma.getIdIncidente(),

                                proforma.getIdProforma(),

                                totalDetalles,

                                null,

                                impuestos,

                                totalConIva,

                                null,

                                null,

                                datos == null
                                                ? null
                                                : datos.observaciones(),

                                false,

                                datos == null
                                                ? null
                                                : datos.codigoChasis(),

                                datos == null
                                                ? null
                                                : datos.nombreTaller(),

                                datos == null
                                                ? null
                                                : datos.tipoAtencion());

                return generarDocumento(

                                documento,

                                lineas);
        }

        /*
         * GENERAR DOCUMENTO PDF EN MEMORIA
         */

        private byte[] generarDocumento(

                        DocumentoPdf datos,

                        List<LineaFacturaPdf> detalles

        ) throws IOException {

                log.info(

                                "PDF SERVICE - GENERANDO {}: {}",

                                datos.titulo(),

                                datos.numero());

                try (

                                PDDocument documento = new PDDocument();

                                ByteArrayOutputStream salida = new ByteArrayOutputStream()

                ) {

                        /*
                         * INFORMACION DEL ARCHIVO PDF
                         */

                        documento.getDocumentInformation()
                                        .setTitle(
                                                        datos.titulo()
                                                                        + " "
                                                                        + datos.numero());

                        documento.getDocumentInformation()
                                        .setAuthor(nombreEmpresa);

                        documento.getDocumentInformation()
                                        .setSubject(

                                                        datos.proforma()

                                                                        ? "Cotización de servicios y repuestos"

                                                                        : "Documento de facturación");

                        documento.getDocumentInformation()
                                        .setCreator(
                                                        "Sistema Rescate Vial CR");

                        /*
                         * FUENTES DEL DOCUMENTO
                         */

                        PDType1Font normal = new PDType1Font(
                                        Standard14Fonts.FontName.HELVETICA);

                        PDType1Font negrita = new PDType1Font(
                                        Standard14Fonts.FontName.HELVETICA_BOLD);

                        /*
                         * CARGAR LOGO CORPORATIVO
                         */

                        PDImageXObject logo = cargarLogo(documento);

                        /*
                         * GENERAR PAGINAS
                         */

                        generarPaginas(

                                        documento,

                                        datos,

                                        detalles,

                                        logo,

                                        normal,

                                        negrita);

                        /*
                         * AGREGAR NUMERACION DE PAGINAS
                         */

                        agregarPiesDePagina(

                                        documento,

                                        datos,

                                        normal);

                        /*
                         * GUARDAR DOCUMENTO EN MEMORIA
                         */

                        documento.save(salida);

                        log.info(

                                        "PDF SERVICE - {} GENERADA: {} | PAGINAS: {}",

                                        datos.titulo().toUpperCase(Locale.ROOT),

                                        datos.numero(),

                                        documento.getNumberOfPages());

                        return salida.toByteArray();

                } catch (IOException e) {

                        log.error(

                                        "PDF SERVICE - ERROR AL GENERAR {}: {}",

                                        datos.titulo(),

                                        datos.numero(),

                                        e);

                        throw e;
                }
        }

        /*
         * OBTENER CONSECUTIVO ORIGINAL
         */

        private String obtenerConsecutivo(
                        Factura factura) {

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

                        DocumentoPdf datos,

                        List<LineaFacturaPdf> detalles,

                        PDImageXObject logo,

                        PDType1Font normal,

                        PDType1Font negrita

        ) throws IOException {

                int indice = 0;

                int posicionDescripcion = 0;

                boolean primeraPagina = true;

                boolean resumenGenerado = false;

                /*
                 * CALCULAR ESPACIO DEL RESUMEN
                 */

                float alturaResumen = calcularAlturaResumen(normal, datos);

                while (!resumenGenerado) {

                        PDPage pagina = new PDPage(PDRectangle.A4);

                        documento.addPage(pagina);

                        int indiceInicial = indice;

                        int posicionInicial = posicionDescripcion;

                        try (

                                        PDPageContentStream contenido = new PDPageContentStream(
                                                        documento,
                                                        pagina)

                        ) {

                                float y;

                                /*
                                 * ENCABEZADO PRINCIPAL
                                 * O ENCABEZADO DE CONTINUACION
                                 */

                                if (primeraPagina) {

                                        y = dibujarEncabezado(

                                                        contenido,

                                                        datos,

                                                        logo,

                                                        normal,

                                                        negrita);

                                } else {

                                        y = dibujarEncabezadoContinuacion(

                                                        contenido,

                                                        datos,

                                                        logo,

                                                        normal,

                                                        negrita);
                                }

                                /*
                                 * ENCABEZADO DE LA TABLA
                                 */

                                if (indice < detalles.size()
                                                || primeraPagina) {

                                        y = dibujarEncabezadoTabla(

                                                        contenido,

                                                        negrita,

                                                        y);
                                }

                                /*
                                 * COMPATIBILIDAD CON FACTURAS
                                 * ANTIGUAS SIN DESGLOSE.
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
                                 * RECORRER SERVICIOS Y REPUESTOS
                                 */

                                while (indice < detalles.size()) {

                                        LineaFacturaPdf detalle = detalles.get(indice);

                                        List<String> descripcion = dividirTexto(

                                                        normal,

                                                        TAMANO_TEXTO,

                                                        detalle.descripcion(),

                                                        ANCHO_DESCRIPCION);

                                        int disponibles = (int) (

                                        (y - LIMITE_INFERIOR - 6)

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
                                         * CONTINUAR DESCRIPCIONES LARGAS
                                         * SIN REPETIR LOS IMPORTES.
                                         */

                                        if (posicionDescripcion < descripcion.size()) {

                                                break;
                                        }

                                        indice++;

                                        posicionDescripcion = 0;
                                }

                                /*
                                 * MOSTRAR RESUMEN AL FINAL
                                 * DEL DETALLE DEL DOCUMENTO.
                                 */

                                if (indice >= detalles.size()) {

                                        if (y - 12 - alturaResumen >= LIMITE_INFERIOR) {

                                                dibujarResumen(

                                                                contenido,

                                                                datos,

                                                                normal,

                                                                negrita,

                                                                y - 12);

                                                resumenGenerado = true;
                                        }
                                }

                                /*
                                 * EVITAR PAGINAS INFINITAS
                                 */

                                if (!primeraPagina
                                                && !resumenGenerado
                                                && indice == indiceInicial
                                                && posicionDescripcion == posicionInicial) {

                                        throw new IllegalStateException(
                                                        "No existe espacio suficiente para generar el documento.");
                                }

                                primeraPagina = false;
                        }
                }
        }

        /*
         * DIBUJAR ENCABEZADO PRINCIPAL
         *
         * INFORMACION COMPACTA Y ORDENADA.
         * SIN CUADROS INDIVIDUALES.
         */

        private float dibujarEncabezado(

                        PDPageContentStream contenido,

                        DocumentoPdf datos,

                        PDImageXObject logo,

                        PDType1Font normal,

                        PDType1Font negrita

        ) throws IOException {

                float superior = ALTO - MARGEN;

                /*
                 * LOGO CORPORATIVO
                 */

                if (logo != null) {

                        dibujarLogo(

                                        contenido,

                                        logo,

                                        MARGEN,

                                        superior - 44,

                                        44);
                }

                float posicionMarca = logo == null

                                ? MARGEN

                                : MARGEN + 52;

                /*
                 * NOMBRE CORPORATIVO
                 */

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

                                245);

                yEmpresa = escribirBloqueDerecha(

                                contenido,

                                normal,

                                7.5f,

                                yEmpresa,

                                actividadEmpresa,

                                245);

                if (tieneTexto(identificacionEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(

                                        contenido,

                                        normal,

                                        7.5f,

                                        yEmpresa,

                                        "Identificación: "
                                                        + identificacionEmpresa,

                                        245);
                }

                if (tieneTexto(direccionEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(

                                        contenido,

                                        normal,

                                        7.5f,

                                        yEmpresa,

                                        direccionEmpresa,

                                        245);
                }

                if (tieneTexto(correoEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(

                                        contenido,

                                        normal,

                                        7.5f,

                                        yEmpresa,

                                        correoEmpresa,

                                        245);
                }

                if (tieneTexto(telefonoEmpresa)) {

                        yEmpresa = escribirBloqueDerecha(

                                        contenido,

                                        normal,

                                        7.5f,

                                        yEmpresa,

                                        "Tel.: " + telefonoEmpresa,

                                        245);
                }

                float y = Math.min(

                                superior - 55,

                                yEmpresa - 4);

                /*
                 * TITULO Y NUMERO DEL DOCUMENTO
                 */

                y = dibujarBarra(

                                contenido,

                                negrita,

                                y,

                                datos.titulo().toUpperCase(Locale.ROOT)
                                                + " N.º "
                                                + datos.numero(),

                                PRIMARY,

                                20,

                                11);

                y -= 5;

                /*
                 * FECHA Y ESTADO DEL DOCUMENTO
                 */

                y = escribirLineaCompacta(contenido, normal, y,
                                (datos.proforma() ? "Fecha de creación: " : "Fecha de emisión: ") + datos.fecha());

                /*
                 * VERSION O CONDICION DE VENTA
                 */

                if (datos.proforma()) {

                        y = dibujarDosDatos(

                                        contenido,

                                        normal,

                                        negrita,

                                        y,

                                        "Versión:",

                                        valorTexto(datos.version()),

                                        "Moneda:",

                                        "CRC - Colones");

                } else {

                        y = dibujarDosDatos(

                                        contenido,

                                        normal,

                                        negrita,

                                        y,

                                        "Condición de venta:",

                                        valorTexto(datos.condicionVenta()),

                                        "Moneda:",

                                        "CRC - Colones");
                }

                /*
                 * INFORMACION DEL CLIENTE
                 */

                y = dibujarDosDatos(

                                contenido,

                                normal,

                                negrita,

                                y,

                                "Cliente:",

                                valorTexto(datos.nombreCliente()),

                                "Identificación:",

                                valorTexto(datos.identificacionCliente()));

                y = dibujarDosDatos(

                                contenido,

                                normal,

                                negrita,

                                y,

                                "Correo:",

                                valorTexto(datos.correoCliente()),

                                "Teléfono:",

                                valorTexto(datos.telefonoCliente()));

                /*
                 * DIRECCION DEL CLIENTE
                 */

                if (tieneTexto(datos.direccionCliente())) {

                        y = escribirLineaCompacta(

                                        contenido,

                                        normal,

                                        y,

                                        "Dirección: "
                                                        + datos.direccionCliente());
                }

                /*
                 * INFORMACION DEL VEHICULO
                 *
                 * EL CAMPO VEHICULO DEBE CONTENER
                 * MARCA, MODELO Y AÑO.
                 */

                y = dibujarDosDatos(

                                contenido,

                                normal,

                                negrita,

                                y,

                                "Vehículo:",

                                nombreVehiculo(datos),

                                "Placa:",

                                valorTexto(datos.placa()));

                /*
                 * CHASIS Y TIPO DE ATENCION
                 */

                if (tieneTexto(datos.codigoChasis())
                                || tieneTexto(datos.tipoAtencion())) {

                        y = dibujarDosDatos(

                                        contenido,

                                        normal,

                                        negrita,

                                        y,

                                        "Chasis:",

                                        valorTexto(datos.codigoChasis()),

                                        "Tipo de atención:",

                                        valorTexto(datos.tipoAtencion()));
                }

                /*
                 * REFERENCIAS DEL DOCUMENTO
                 */

                y = dibujarDosDatos(

                                contenido,

                                normal,

                                negrita,

                                y,

                                "Incidente:",

                                valorIdentificador(datos.idIncidente()),

                                datos.proforma()

                                                ? "Proforma:"

                                                : "Venta:",

                                datos.proforma()

                                                ? valorIdentificador(datos.idProforma())

                                                : valorTexto(datos.venta()));

                /*
                 * PROFORMA DE ORIGEN Y TALLER
                 */

                if (!datos.proforma()
                                && datos.idProforma() != null) {

                        if (tieneTexto(datos.nombreTaller())) {

                                y = dibujarDosDatos(

                                                contenido,

                                                normal,

                                                negrita,

                                                y,

                                                "Proforma origen:",

                                                valorIdentificador(datos.idProforma()),

                                                "Taller:",

                                                datos.nombreTaller());

                        } else {

                                y = escribirLineaCompacta(

                                                contenido,

                                                normal,

                                                y,

                                                "Proforma de origen: "
                                                                + datos.idProforma());
                        }

                } else if (tieneTexto(datos.nombreTaller())) {

                        y = escribirLineaCompacta(

                                        contenido,

                                        normal,

                                        y,

                                        "Taller: "
                                                        + datos.nombreTaller());
                }

                /*
                 * LINEA DE SEPARACION
                 */

                linea(

                                contenido,

                                MARGEN,

                                y - 2,

                                DERECHA,

                                y - 2,

                                BORDER,

                                0.6f);

                /*
                 * VALIDAR ESPACIO DEL ENCABEZADO
                 */

                if (y < LIMITE_INFERIOR + 70) {

                        throw new IllegalStateException(
                                        "Los datos del encabezado exceden el espacio disponible.");
                }

                return y - 8;
        }

        /*
         * OBTENER NOMBRE DEL VEHICULO
         *
         * EVITAR MOSTRAR LA PLACA DUPLICADA
         * COMO NOMBRE DEL VEHICULO.
         */

        private String nombreVehiculo(
                        DocumentoPdf datos) {

                if (!tieneTexto(datos.vehiculo())) {

                        return "";
                }

                if (tieneTexto(datos.placa())
                                && datos.vehiculo().trim().equalsIgnoreCase(
                                                datos.placa().trim())) {

                        return "";
                }

                return datos.vehiculo().trim();
        }

        /*
         * ENCABEZADO DE PAGINAS ADICIONALES
         */

        private float dibujarEncabezadoContinuacion(

                        PDPageContentStream contenido,

                        DocumentoPdf datos,

                        PDImageXObject logo,

                        PDType1Font normal,

                        PDType1Font negrita

        ) throws IOException {

                float y = ALTO - MARGEN;

                if (logo != null) {

                        dibujarLogo(

                                        contenido,

                                        logo,

                                        MARGEN,

                                        y - 30,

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

                                ajustarTexto(
                                                negrita,
                                                12,
                                                nombreEmpresa,
                                                235),

                                PRIMARY);

                escribirDerecha(

                                contenido,

                                normal,

                                9,

                                DERECHA,

                                y - 12,

                                datos.titulo()
                                                + " N.º "
                                                + datos.numero(),

                                TEXT);

                escribirDerecha(

                                contenido,

                                normal,

                                8,

                                DERECHA,

                                y - 25,

                                "Continuación del documento",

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
         * ENCABEZADO DE LA TABLA DE DETALLES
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

                                "Detalle de servicios y repuestos",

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
         * DIBUJAR DETALLE DE SERVICIOS Y REPUESTOS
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

                        escribirDerechaAjustada(

                                        contenido,

                                        normal,

                                        8,

                                        COLUMNA_CANTIDAD,

                                        textoY,

                                        formatoCantidad(detalle.cantidad()),

                                        45,

                                        TEXT);

                        escribirDerechaAjustada(

                                        contenido,

                                        normal,

                                        8,

                                        COLUMNA_PRECIO,

                                        textoY,

                                        formatoNumero(detalle.precioUnitario()),

                                        ANCHO_PRECIO,

                                        TEXT);

                        escribirDerechaAjustada(

                                        contenido,

                                        normal,

                                        8,

                                        COLUMNA_SUBTOTAL,

                                        textoY,

                                        formatoNumero(detalle.subtotal()),

                                        ANCHO_SUBTOTAL,

                                        TEXT);
                }

                /*
                 * DESCRIPCION COMPLETA DEL CONCEPTO
                 */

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
         *
         * SE ELIMINA EL ESPACIO DESTINADO
         * AL SALDO PENDIENTE.
         */

        private float calcularAlturaResumen(

                        PDType1Font normal,

                        DocumentoPdf datos

        ) throws IOException {

                float altura = datos.proforma()

                                ? 168

                                : 175;

                if (tieneTexto(datos.observaciones())) {

                        altura += 22;

                        altura += dividirTexto(

                                        normal,

                                        8,

                                        datos.observaciones(),

                                        ANCHO_UTIL - 8

                        ).size() * 11;
                }

                if (!datos.proforma()
                                && tieneTexto(datos.medioPago())) {

                        altura += dividirTexto(

                                        normal,

                                        8,

                                        datos.medioPago(),

                                        ANCHO_UTIL - 8

                        ).size() * 11;
                }

                /*
                 * VALIDAR ESPACIO MAXIMO DISPONIBLE
                 */

                float espacioMaximo = ALTO

                                - MARGEN

                                - 44

                                - 12

                                - LIMITE_INFERIOR;

                if (altura > espacioMaximo) {

                        throw new IllegalArgumentException(
                                        "Las observaciones exceden el espacio disponible.");
                }

                return altura;
        }

        /*
         * DIBUJAR RESUMEN DEL DOCUMENTO
         *
         * SE CONSERVAN LOS IMPORTES REALES
         * REGISTRADOS EN ORACLE.
         *
         * NO SE MUESTRA EL SALDO PENDIENTE.
         */

        private void dibujarResumen(

                        PDPageContentStream contenido,

                        DocumentoPdf datos,

                        PDType1Font normal,

                        PDType1Font negrita,

                        float y

        ) throws IOException {

                y = dibujarBarra(

                                contenido,

                                negrita,

                                y,

                                datos.proforma()

                                                ? "Resumen de la cotización"

                                                : "Resumen de la factura",

                                PRIMARY_LIGHT,

                                17,

                                9);

                float izquierdaTotales = MARGEN + ANCHO_UTIL * 0.48f;

                y -= 13;

                /*
                 * MONEDA DEL DOCUMENTO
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

                /*
                 * ESTADO DEL DOCUMENTO
                 */

                /*
                 * SUBTOTAL
                 */

                dibujarImporte(

                                contenido,

                                normal,

                                izquierdaTotales,

                                y,

                                "Subtotal:",

                                datos.subtotal(),

                                TEXT);

                y -= 13;

                /*
                 * DEDUCCIONES E IMPUESTOS
                 *
                 * DEDUCCIONES SOLO EN FACTURAS.
                 * IVA TAMBIEN EN PROFORMAS.
                 */

                if (!datos.proforma()) {

                        dibujarImporte(

                                        contenido,

                                        normal,

                                        izquierdaTotales,

                                        y,

                                        "Deducciones:",

                                        datos.deducciones(),

                                        TEXT);

                        y -= 13;

                        dibujarImporte(

                                        contenido,

                                        normal,

                                        izquierdaTotales,

                                        y,

                                        "IVA:",

                                        datos.impuestos(),

                                        TEXT);

                        y -= 7;

                } else {

                        dibujarImporte(contenido, normal, izquierdaTotales, y,
                                        "IVA (13 %):", datos.impuestos(), TEXT);
                        y -= 7;
                }

                /*
                 * LINEA DE SEPARACION DEL TOTAL
                 */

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
                 * TOTAL DEL DOCUMENTO
                 */

                dibujarImporte(

                                contenido,

                                negrita,

                                izquierdaTotales,

                                y,

                                datos.proforma()

                                                ? "TOTAL ESTIMADO CRC:"

                                                : "TOTAL EN CRC:",

                                datos.total(),

                                PRIMARY);

                y -= 15;

                /*
                 * INFORMACION DE PAGOS
                 *
                 * EL SALDO PENDIENTE SE ADMINISTRA
                 * DESDE EL SISTEMA DE COBROS.
                 *
                 * NO SE MUESTRA EN EL PDF.
                 */

                if (!datos.proforma()) {

                        if (datos.totalPagado() != null) {

                                dibujarImporte(

                                                contenido,

                                                normal,

                                                izquierdaTotales,

                                                y,

                                                "Total pagado:",

                                                datos.totalPagado(),

                                                datos.anulado()

                                                                ? MUTED

                                                                : SUCCESS);

                                y -= 15;
                                if (!datos.anulado()) {
                                        dibujarImporte(contenido, normal, izquierdaTotales, y,
                                                        "Saldo pendiente:", datos.total().subtract(datos.totalPagado()),
                                                        TEXT);
                                        y -= 15;
                                }

                        } else {

                                escribirTexto(

                                                contenido,

                                                normal,

                                                8,

                                                izquierdaTotales,

                                                y,

                                                "Consulte los pagos en el portal.",

                                                MUTED);

                                y -= 15;
                        }
                }

                /*
                 * INFORMACION ESPECIFICA DE PROFORMA
                 */

                if (datos.proforma()) {

                        y -= 5;

                        y = escribirLineaCompacta(

                                        contenido,

                                        normal,

                                        y,

                                        "Documento de cotización. No constituye una factura ni un comprobante de pago.");

                        y = dibujarSubtitulo(contenido, negrita, y - 3,
                                        "Vigencia y garantía");

                        y = escribirLineaCompacta(contenido, normal, y,
                                        "Esta cotización tiene una vigencia de 15 días.");

                        y = escribirLineaCompacta(contenido, normal, y,
                                        "El servicio técnico tiene una garantía de 30 días.");
                }

                /*
                 * INFORMACION DE FACTURA ANULADA
                 */

                if (!datos.proforma()
                                && datos.anulado()) {

                        y = escribirLineaCompacta(

                                        contenido,

                                        negrita,

                                        y,

                                        "FACTURA ANULADA. Documento sin vigencia para cobro.");
                }

                /*
                 * OBSERVACIONES DEL DOCUMENTO
                 */

                if (tieneTexto(datos.observaciones())) {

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
                 * MEDIOS DE PAGO REGISTRADOS
                 *
                 * SOLO SE MUESTRAN LOS MEDIOS DE PAGO
                 * RECIBIDOS DESDE EL SISTEMA.
                 */

                if (!datos.proforma()) {

                        y = dibujarSubtitulo(

                                        contenido,

                                        negrita,

                                        y - 5,

                                        "Medios de pago registrados");

                        if (tieneTexto(datos.medioPago())) {

                                escribirLineaCompacta(

                                                contenido,

                                                normal,

                                                y,

                                                datos.medioPago());

                        } else {

                                String mensaje;

                                if (datos.totalPagado() != null
                                                && datos.totalPagado().signum() == 0) {

                                        mensaje = "No se registran pagos para esta factura.";

                                } else {

                                        mensaje = "Consulte los movimientos de pago en el portal.";
                                }

                                escribirLineaCompacta(

                                                contenido,

                                                normal,

                                                y,

                                                mensaje);
                        }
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

                float anchoEtiqueta = medirTexto(

                                fuente,

                                9,

                                etiqueta);

                float anchoImporte = DERECHA

                                - 4

                                - x

                                - anchoEtiqueta

                                - 12;

                escribirDerechaAjustada(

                                contenido,

                                fuente,

                                9,

                                DERECHA - 4,

                                y,

                                formatoNumero(monto),

                                anchoImporte,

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

                String texto = ajustarTexto(

                                fuente,

                                tamano,

                                titulo,

                                ANCHO_UTIL - 12);

                float anchoTexto = medirTexto(

                                fuente,

                                tamano,

                                texto);

                escribirTexto(

                                contenido,

                                fuente,

                                tamano,

                                MARGEN
                                                + (ANCHO_UTIL - anchoTexto) / 2,

                                y - altura / 2 - tamano / 3,

                                texto,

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

                if (!tieneTexto(valorIzquierda))
                        etiquetaIzquierda = "";
                if (!tieneTexto(valorDerecha))
                        etiquetaDerecha = "";
                if (etiquetaIzquierda.isEmpty() && etiquetaDerecha.isEmpty())
                        return y;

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

                return y

                                - Math.max(

                                                izquierda.size(),

                                                derecha.size()

                                ) * 10 - 2;
        }

        /*
         * AGREGAR PIE DE PAGINA CORPORATIVO
         */

        private void agregarPiesDePagina(

                        PDDocument documento,

                        DocumentoPdf datos,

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

                                                datos.proforma()

                                                                ? "Documento de cotización"

                                                                : "Documento interno de facturación",

                                                WHITE);

                                escribirDerecha(

                                                contenido,

                                                normal,

                                                7,

                                                DERECHA - 8,

                                                40,

                                                datos.titulo()
                                                                + " N.º "
                                                                + datos.numero(),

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
         * DIBUJAR LOGO SIN DEFORMAR SU IMAGEN
         */

        private void dibujarLogo(

                        PDPageContentStream contenido,

                        PDImageXObject logo,

                        float x,

                        float y,

                        float espacio

        ) throws IOException {

                float proporcion = (float) logo.getWidth()
                                / logo.getHeight();

                float ancho;

                float alto;

                if (proporcion >= 1) {

                        ancho = espacio;

                        alto = espacio / proporcion;

                } else {

                        alto = espacio;

                        ancho = espacio * proporcion;
                }

                contenido.drawImage(

                                logo,

                                x + (espacio - ancho) / 2,

                                y + (espacio - alto) / 2,

                                ancho,

                                alto);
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

                contenido.setFont(

                                fuente,

                                tamano);

                contenido.newLineAtOffset(

                                x,

                                y);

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
         * AJUSTAR IMPORTES SIN RECORTAR NUMEROS
         */

        private void escribirDerechaAjustada(

                        PDPageContentStream contenido,

                        PDType1Font fuente,

                        float tamano,

                        float derecha,

                        float y,

                        String texto,

                        float anchoMaximo,

                        Color color

        ) throws IOException {

                if (anchoMaximo <= 0) {

                        throw new IllegalArgumentException(
                                        "El ancho disponible para el importe no es válido.");
                }

                float tamanoFinal = tamano;

                while (tamanoFinal > 5
                                && medirTexto(

                                                fuente,

                                                tamanoFinal,

                                                texto

                                ) > anchoMaximo) {

                        tamanoFinal -= 0.25f;
                }

                if (medirTexto(

                                fuente,

                                tamanoFinal,

                                texto

                ) > anchoMaximo) {

                        throw new IllegalStateException(
                                        "El importe excede el ancho disponible en el documento.");
                }

                escribirDerecha(

                                contenido,

                                fuente,

                                tamanoFinal,

                                derecha,

                                y,

                                texto,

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

                                limpiarTexto(

                                                fuente,

                                                texto)

                ) / 1000f * tamano;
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

                if (anchoMaximo <= 0) {

                        return "";
                }

                String valor = limpiarTexto(fuente, texto);

                if (medirTexto(

                                fuente,

                                tamano,

                                valor

                ) <= anchoMaximo) {

                        return valor;
                }

                if (medirTexto(
                                fuente,
                                tamano,
                                "...") > anchoMaximo) {

                        return "";
                }

                while (!valor.isEmpty()
                                && medirTexto(

                                                fuente,

                                                tamano,

                                                valor + "..."

                                ) > anchoMaximo) {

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

                if (anchoMaximo <= 0) {

                        throw new IllegalArgumentException(
                                        "El ancho del texto no es válido.");
                }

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

                                        candidato

                        ) <= anchoMaximo) {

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

                                                                        fragmento

                                                        ) > anchoMaximo) {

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

                String valor = texto

                                .replaceAll("[\\p{Cntrl}\\s]+", " ")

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

                contenido.moveTo(

                                x1,

                                y1);

                contenido.lineTo(

                                x2,

                                y2);

                contenido.stroke();
        }

        /*
         * DIBUJAR RECTANGULO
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
         * PREPARAR Y VALIDAR DETALLES
         */

        private List<LineaFacturaPdf> prepararDetalles(

                        List<LineaFacturaPdf> detalles

        ) {

                if (detalles == null) {

                        return List.of();
                }

                validarDetalles(detalles);

                return List.copyOf(detalles);
        }

        /*
         * VALIDAR INFORMACION DE LA FACTURA
         */

        private void validarFactura(
                        Factura factura) {

                if (factura == null) {

                        throw new IllegalArgumentException(
                                        "La factura no está disponible.");
                }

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
         * VALIDAR INFORMACION DE LA PROFORMA
         */

        private void validarProforma(
                        Proforma proforma) {

                if (proforma == null) {

                        throw new IllegalArgumentException(
                                        "La proforma no está disponible.");
                }

                if (proforma.getIdProforma() == null
                                || proforma.getIdProforma() <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador de la proforma no es válido.");
                }

                if (proforma.getIdIncidente() == null
                                || proforma.getIdIncidente() <= 0) {

                        throw new IllegalStateException(
                                        "La proforma no tiene un incidente válido.");
                }

                if (proforma.getTotalEstimado() == null
                                || proforma.getTotalEstimado().signum() <= 0) {

                        throw new IllegalStateException(
                                        "El total estimado de la proforma no es válido.");
                }

                if (proforma.getIdEstado() == null) {

                        throw new IllegalStateException(
                                        "La proforma no tiene un estado registrado.");
                }
        }

        /*
         * VALIDAR DETALLES DE FACTURACION
         * Y COTIZACIONES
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
                                                "Existe un detalle de servicios o repuestos inválido.");
                        }
                }
        }

        /*
         * CALCULAR TOTAL DE LOS DETALLES
         */

        private BigDecimal calcularTotalDetalles(

                        List<LineaFacturaPdf> detalles

        ) {

                return detalles.stream()

                                .map(item -> item.subtotal())

                                .reduce(

                                                BigDecimal.ZERO,

                                                (a, b) -> a.add(b));
        }

        /*
         * VALIDAR CONSISTENCIA FINANCIERA
         *
         * ESTAS VALIDACIONES SE CONSERVAN
         * AUNQUE EL SALDO PENDIENTE NO SE
         * MUESTRE EN EL DOCUMENTO PDF.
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

                /*
                 * VALIDAR SUBTOTAL DE SERVICIOS
                 * Y REPUESTOS FACTURADOS.
                 */

                if (!detalles.isEmpty()) {

                        BigDecimal subtotalDetalles = calcularTotalDetalles(detalles);

                        if (subtotalDetalles.compareTo(
                                        factura.getSubtotal()) != 0) {

                                throw new IllegalStateException(
                                                "El detalle de venta no coincide con el subtotal.");
                        }
                }

                /*
                 * VALIDAR INFORMACION DE PAGOS
                 */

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
         *
         * FORMATO UTILIZADO:
         *
         * 15.000,00
         * 150.000,00
         * 1.000.000,00
         */

        private String formatoNumero(
                        BigDecimal monto) {

                if (monto == null) {

                        return "";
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
                        BigDecimal cantidad) {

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

        private String nombreEstado(
                        Long idEstado) {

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
         * OBTENER COLOR DEL ESTADO DE FACTURACION
         */

        private Color colorEstado(
                        Long idEstado) {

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
         * OBTENER ESTADO DE LA PROFORMA
         *
         * UTILIZAR EL NOMBRE REGISTRADO
         * EN ORACLE CUANDO ESTE DISPONIBLE.
         */

        private String nombreEstadoProforma(
                        Proforma proforma) {

                if (tieneTexto(proforma.getEstado())) {

                        return proforma.getEstado()

                                        .trim()

                                        .toUpperCase(Locale.ROOT);
                }

                Long idEstado = proforma.getIdEstado();

                if (PROFORMA_PENDIENTE.equals(idEstado)) {

                        return "PENDIENTE DE AUTORIZACION";
                }

                if (PROFORMA_APROBADA.equals(idEstado)) {

                        return "COTIZACION APROBADA";
                }

                if (PROFORMA_FACTURADA.equals(idEstado)) {

                        return "COTIZACION FACTURADA";
                }

                return "ESTADO: "
                                + valorIdentificador(idEstado);
        }

        /*
         * OBTENER COLOR DEL ESTADO DE PROFORMA
         */

        private Color colorEstadoProforma(
                        Long idEstado) {

                if (PROFORMA_APROBADA.equals(idEstado)
                                || PROFORMA_FACTURADA.equals(idEstado)) {

                        return SUCCESS;
                }

                if (PROFORMA_PENDIENTE.equals(idEstado)) {

                        return WARNING;
                }

                return MUTED;
        }

        /*
         * VALIDAR TEXTO
         */

        private boolean tieneTexto(
                        String valor) {

                return valor != null
                                && !valor.isBlank();
        }

        /*
         * OBTENER TEXTO SEGURO
         */

        private String valorTexto(
                        String valor) {

                return tieneTexto(valor)

                                ? valor.trim()

                                : "";
        }

        /*
         * OBTENER IDENTIFICADOR SEGURO
         */

        private String valorIdentificador(
                        Long valor) {

                return valor == null

                                ? ""

                                : valor.toString();
        }

        /*
         * UNIR INFORMACION
         */

        private String unirDatos(
                        String... valores) {

                List<String> resultado = new ArrayList<>();

                for (String valor : valores) {

                        if (tieneTexto(valor)) {

                                resultado.add(valor.trim());
                        }
                }

                return String.join(

                                " ",

                                resultado);
        }

        /*
         * CONSTRUIR LINEAS DEL DOCUMENTO
         * DESDE EL DETALLE DE VENTA.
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

        /* COMPATIBILIDAD CON LA VISTA WEB DE FACTURACION */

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

                        return "";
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

}
