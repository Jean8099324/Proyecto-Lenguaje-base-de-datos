
package com.rescatevial.controller;

import java.io.IOException;
import java.sql.SQLException;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rescatevial.domain.DetalleVenta;
import com.rescatevial.domain.Factura;
import com.rescatevial.service.FacturaPdfService;
import com.rescatevial.service.FacturaPdfService.LineaFacturaPdf;
import com.rescatevial.service.FacturaService;
import com.rescatevial.service.FacturacionIncidenteService;

/*
 * PANTALLA 24: FACTURACION
 *
 * DESCRIPCION:
 * CONTROLADOR ENCARGADO DE GESTIONAR
 * EL LISTADO, REGISTRO, MODIFICACION,
 * ELIMINACION Y DESCARGA DE FACTURAS PDF.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Controller
@RequestMapping("/facturas")
public class FacturaController {

    private static final Logger LOGGER = LoggerFactory.getLogger(FacturaController.class);

    private final FacturaService facturaService;
    private final FacturaPdfService facturaPdfService;
    private final FacturacionIncidenteService facturacionService;

    public FacturaController(
            FacturaService facturaService,
            FacturaPdfService facturaPdfService,
            FacturacionIncidenteService facturacionService) {

        this.facturaService = facturaService;
        this.facturaPdfService = facturaPdfService;
        this.facturacionService = facturacionService;
    }

    // MOSTRAR LISTADO DE FACTURAS
    @GetMapping("/listado")
    public String listado(@RequestParam(required = false) Long estado, Model model) throws SQLException {

        List<Factura> facturas = facturaService.listar();
        if (estado != null) {
            facturas = facturas.stream()
                    .filter(factura -> estado.equals(factura.getIdEstado()))
                    .toList();
        }
        String titulo = estado == null ? "Todas las facturas"
                : estado == 82 ? "Facturas pendientes"
                : estado == 83 ? "Facturas pagadas"
                : estado == 84 ? "Facturas anuladas" : "Facturas por estado";
        model.addAttribute("tituloListado", titulo);
        model.addAttribute("facturas", facturas);

        return "facturas/listado";
    }

    // MOSTRAR FORMULARIO DE REGISTRO
    @GetMapping("/nuevo")
    public String nuevo(Model model) {

        model.addAttribute("factura", new Factura());
        model.addAttribute("modoEdicion", false);

        return "facturas/modifica";
    }

    // MOSTRAR FORMULARIO DE MODIFICACION
    @GetMapping("/modificar")
    public String modificar(
            @RequestParam("idFactura") Long idFactura,
            Model model) throws SQLException {

        Factura factura = facturaService.buscarPorId(idFactura);

        if (factura == null) {
            return "redirect:/facturas/listado";
        }

        model.addAttribute("factura", factura);
        model.addAttribute("modoEdicion", true);

        return "facturas/modifica";
    }

    // REGISTRAR UNA NUEVA FACTURA
    @PostMapping("/guardar")
    public String guardar(
            @ModelAttribute Factura factura,
            RedirectAttributes redirectAttributes) {

        try {

            facturaService.insertar(factura);

            redirectAttributes.addFlashAttribute(
                    "mensaje",
                    "Factura registrada correctamente.");

        } catch (SQLException | IllegalArgumentException e) {

            redirectAttributes.addFlashAttribute(
                    "error",
                    "No se pudo registrar la factura: "
                            + e.getMessage());
        }

        return "redirect:/facturas/listado";
    }

    // ACTUALIZAR FACTURA
    @PostMapping("/actualizar")
    public String actualizar(
            @ModelAttribute Factura factura,
            RedirectAttributes redirectAttributes) {

        try {

            facturaService.modificar(factura);

            redirectAttributes.addFlashAttribute(
                    "mensaje",
                    "Factura actualizada correctamente.");

        } catch (SQLException | IllegalArgumentException e) {

            redirectAttributes.addFlashAttribute(
                    "error",
                    "No se pudo actualizar la factura: "
                            + e.getMessage());
        }

        return "redirect:/facturas/listado";
    }

    // ANULAR FACTURA (ESTADO 84). ORACLE VALIDA QUE ESTE PENDIENTE Y SIN PAGOS
    @PostMapping("/anular")
    public String anular(
            @RequestParam("idFactura") Long idFactura,
            RedirectAttributes redirectAttributes) {

        try {

            facturaService.anular(idFactura);

            redirectAttributes.addFlashAttribute(
                    "mensaje",
                    "Factura anulada correctamente.");

        } catch (SQLException e) {

            redirectAttributes.addFlashAttribute(
                    "error",
                    mensajeOracle(e));

        } catch (IllegalArgumentException e) {

            redirectAttributes.addFlashAttribute(
                    "error",
                    e.getMessage());
        }

        return "redirect:/facturas/listado";
    }

    /*
     * DESCARGAR FACTURA EN FORMATO PDF
     *
     * DESCRIPCION:
     * CONSULTAR UNA FACTURA REGISTRADA
     * EN ORACLE Y GENERAR SU DOCUMENTO PDF
     * UTILIZANDO APACHE PDFBOX.
     */

    @GetMapping("/pdf")
    public ResponseEntity<byte[]> descargarPdf(
            @RequestParam("idFactura") Long idFactura) {

        try {

            Factura factura = facturaService.buscarPorId(idFactura);

            if (factura == null) {
                throw new IllegalArgumentException(
                        "No se encontró la factura solicitada.");
            }

            // LINEAS REALES DE LA VENTA (LAS MISMAS QUE VE EL CLIENTE)
            List<LineaFacturaPdf> lineas = lineasDeLaVenta(factura);

            byte[] pdf = facturaPdfService.generarPdf(
                    idFactura,
                    null,
                    lineas);

            /*
             * INLINE: EL NAVEGADOR LO MUESTRA EN SU VISOR
             * (VENTANA APARTE) EN LUGAR DE DESCARGARLO.
             * EL VISOR PERMITE DESCARGAR O IMPRIMIR.
             */
            HttpHeaders headers = new HttpHeaders();

            headers.setContentType(
                    MediaType.APPLICATION_PDF);

            headers.setContentDisposition(
                    ContentDisposition.inline()
                            .filename("Factura-" + idFactura + ".pdf")
                            .build());

            headers.setCacheControl(CacheControl.noStore());

            headers.set("X-Content-Type-Options", "nosniff");

            headers.setContentLength(pdf.length);

            LOGGER.info("FACTURA PDF VISUALIZADA (ADMIN) | FACTURA: {}", idFactura);

            return new ResponseEntity<>(
                    pdf,
                    headers,
                    HttpStatus.OK);

        } catch (IllegalArgumentException e) {

            // FACTURA INEXISTENTE O IDENTIFICADOR INVALIDO
            LOGGER.warn("FACTURA PDF NO ENCONTRADA | FACTURA: {} | {}", idFactura, e.getMessage());

            return ResponseEntity
                    .status(HttpStatus.NOT_FOUND)
                    .cacheControl(CacheControl.noStore())
                    .build();

        } catch (SQLException | IOException | IllegalStateException | DataAccessException e) {

            // ERROR DE ORACLE, DE DATOS INCONSISTENTES O DE PDFBOX
            LOGGER.error("ERROR AL GENERAR FACTURA PDF (ADMIN) | FACTURA: {}", idFactura, e);

            return ResponseEntity
                    .status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .cacheControl(CacheControl.noStore())
                    .build();
        }
    }

    /*
     * LINEAS DEL DETALLE DE VENTA DE LA FACTURA.
     * UNA FACTURA SIN DETALLE REGISTRADO (P. EJ. CREADA A MANO)
     * SE MUESTRA SIN LINEAS, COMO ANTES.
     */
    private List<LineaFacturaPdf> lineasDeLaVenta(Factura factura) {

        if (factura.getIdVenta() == null || factura.getIdVenta() <= 0) {
            return List.of();
        }

        List<DetalleVenta> detalles = facturacionService.listarDetallesVenta(
                factura.getIdVenta());

        boolean tieneActivos = detalles != null
                && detalles.stream().anyMatch(d -> d != null && d.isActivo());

        return tieneActivos
                ? FacturaPdfService.lineasDesdeDetallesVenta(detalles)
                : List.of();
    }

    /*
     * MENSAJE DE ORACLE PARA EL USUARIO
     *
     * DESCRIPCION:
     * TOMA LA PRIMERA LINEA DEL ERROR, QUITA EL CODIGO "ORA-200XX: "
     * Y LO DEJA EN FORMATO ORACION.
     * EJEMPLO: "ORA-20041: LA FACTURA NO SE PUEDE ANULAR..." ->
     * "La factura no se puede anular..."
     */
    private static String mensajeOracle(SQLException e) {

        String texto = e.getMessage() == null ? "" : e.getMessage().trim();

        int salto = texto.indexOf('\n');
        if (salto >= 0) {
            texto = texto.substring(0, salto).trim();
        }

        texto = texto.replaceFirst("^ORA-\\d+:\\s*", "");

        if (texto.isEmpty()) {
            return "No se pudo anular la factura.";
        }

        return texto.substring(0, 1).toUpperCase()
                + texto.substring(1).toLowerCase();
    }
}
