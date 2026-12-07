package com.rescatevial.controller;

import java.io.IOException;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.WebDataBinder;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.InitBinder;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rescatevial.domain.DatoContacto;
import com.rescatevial.domain.DetalleProforma;
import com.rescatevial.domain.DetalleVenta;
import com.rescatevial.domain.FacturacionIncidente;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.MetodoPago;
import com.rescatevial.domain.Proforma;
import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.domain.VehiculoIncidenteForm;

import com.rescatevial.repository.IncidenteRepository;
import com.rescatevial.service.DatoContactoService;
import com.rescatevial.service.EvidenciaService;
import com.rescatevial.service.FacturacionIncidenteService;
import com.rescatevial.service.FacturaPdfService;
import com.rescatevial.service.FacturaPdfService.DatosFacturaPdf;
import com.rescatevial.service.FacturaPdfService.DatosProformaPdf;
import com.rescatevial.service.FacturaPdfService.LineaFacturaPdf;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.PagoService;
import com.rescatevial.service.TransaccionPagoService;
import com.rescatevial.service.EnvioFacturaService;
import com.rescatevial.service.PortalClienteService;
import com.rescatevial.service.ProformaService;
import com.rescatevial.service.UsuarioService;
import com.rescatevial.service.VehiculoService;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;

/*
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * CONTROLADOR DEL PORTAL DEL CLIENTE.
 *
 * PERMITE GESTIONAR VEHICULOS,
 * INCIDENTES, PROFORMAS, FACTURAS,
 * INFORMACION FINANCIERA Y DATOS
 * PERSONALES DEL CLIENTE AUTENTICADO.
 *
 * INTEGRACION:
 * VISUALIZACION DE FACTURAS EN PDF.
 * CONSULTA DE DETALLES REALES DE VENTA.
 * VALIDACION DE PROPIEDAD DE DOCUMENTOS.
 *
 * OPTIMIZACION:
 * REUTILIZACION DE CONSULTAS,
 * CONTROL DE REGISTROS DUPLICADOS
 * Y MEDICION DE TIEMPOS DE CARGA.
 */

@Controller
@RequestMapping("/cliente")
public class ClienteInicioController {

        private static final Logger LOGGER = LoggerFactory.getLogger(
                        ClienteInicioController.class);

        private IncidenteRepository repositorioConformidad;

        @Autowired(required = false)
        void setRepositorioConformidad(IncidenteRepository repositorio) {
                this.repositorioConformidad = repositorio;
        }

        private final PortalClienteService portal;
        private final UsuarioService usuarios;
        private final DatoContactoService datos;
        private final VehiculoService vehiculos;
        private final IncidenteService incidentes;
        private final EvidenciaService evidencias;
        /* TASA DE IVA DE COSTA RICA (IGUAL QUE EN ORACLE) */
        private static final BigDecimal TASA_IVA = new BigDecimal("0.13");

        private final ProformaService proformas;
        private final FacturacionIncidenteService facturacion;
        private final FacturaPdfService facturaPdfService;

        /* SERVICIO DE PAGOS: OPCIONAL PARA NO ROMPER LOS CONSTRUCTORES DE PRUEBA */
        private PagoService pagos;

        @Autowired(required = false)
        void setPagos(PagoService pagos) {

                this.pagos = pagos;
        }
        /*
         * SERVICIOS DE TRANSACCIONES DE PAGO
         * Y ENVIO DE FACTURAS ELECTRONICAS
         * EN FORMATO PDF.
         */

        private TransaccionPagoService transaccionesPago;

        private EnvioFacturaService enviosFactura;

        @Autowired(required = false)
        void setTransaccionesPago(
                        TransaccionPagoService transaccionesPago) {

                this.transaccionesPago = transaccionesPago;
        }

        @Autowired(required = false)
        void setEnviosFactura(
                        EnvioFacturaService enviosFactura) {

                this.enviosFactura = enviosFactura;
        }

        // ==================================================
        // CONSTRUCTOR PRINCIPAL
        // ==================================================

        /*
         * INYECCION DE LOS SERVICIOS
         * DEL PORTAL DEL CLIENTE.
         */

        @Autowired
        public ClienteInicioController(
                        PortalClienteService portal,
                        UsuarioService usuarios,
                        DatoContactoService datos,
                        VehiculoService vehiculos,
                        IncidenteService incidentes,
                        EvidenciaService evidencias,
                        ProformaService proformas,
                        FacturacionIncidenteService facturacion,
                        FacturaPdfService facturaPdfService) {

                this.portal = portal;
                this.usuarios = usuarios;
                this.datos = datos;
                this.vehiculos = vehiculos;
                this.incidentes = incidentes;
                this.evidencias = evidencias;
                this.proformas = proformas;
                this.facturacion = facturacion;
                this.facturaPdfService = facturaPdfService;
        }

        // ==================================================
        // CONSTRUCTOR DE COMPATIBILIDAD
        // ==================================================

        /*
         * CONSERVA LAS PRUEBAS EXISTENTES
         * QUE UTILIZAN OCHO SERVICIOS.
         */

        public ClienteInicioController(
                        PortalClienteService portal,
                        UsuarioService usuarios,
                        DatoContactoService datos,
                        VehiculoService vehiculos,
                        IncidenteService incidentes,
                        EvidenciaService evidencias,
                        ProformaService proformas,
                        FacturacionIncidenteService facturacion) {

                this(
                                portal,
                                usuarios,
                                datos,
                                vehiculos,
                                incidentes,
                                evidencias,
                                proformas,
                                facturacion,
                                null);
        }

        /*
         * CONSERVA LAS PRUEBAS EXISTENTES
         * QUE UTILIZAN SEIS SERVICIOS.
         */

        public ClienteInicioController(
                        PortalClienteService portal,
                        UsuarioService usuarios,
                        DatoContactoService datos,
                        VehiculoService vehiculos,
                        IncidenteService incidentes,
                        EvidenciaService evidencias) {

                this(
                                portal,
                                usuarios,
                                datos,
                                vehiculos,
                                incidentes,
                                evidencias,
                                null,
                                null,
                                null);
        }

        // ==================================================
        // PAGINA PRINCIPAL DEL CLIENTE
        // ==================================================

        @GetMapping({ "", "/inicio" })
        public String inicio(
                        Authentication auth,
                        Model model) {

                long inicioTotal = System.nanoTime();
                long inicioConsulta = System.nanoTime();

                /*
                 * OBTENER CLIENTE AUTENTICADO
                 */

                Usuario cliente = portal.actual(auth);

                Long idUsuario = cliente.getId();

                registrarTiempo(
                                "CLIENTE AUTENTICADO",
                                inicioConsulta);

                model.addAttribute("cliente", cliente);

                model.addAttribute(
                                "nombreVisible",
                                nombreVisible(auth, cliente));

                model.addAttribute(
                                "seccionActiva",
                                "inicio");

                /*
                 * CONSULTAR VEHICULOS PROPIOS
                 */

                inicioConsulta = System.nanoTime();

                var listaVehiculos = vehiculos.listarPorCliente(idUsuario);

                model.addAttribute(
                                "vehiculos",
                                listaVehiculos);

                /*
                 * VEHICULOS PROPIOS CON INCIDENTE EN PROCESO
                 */

                Set<String> placasOcupadas = incidentes.placasConIncidenteEnProceso();

                model.addAttribute(
                                "vehiculosEnAtencion",
                                listaVehiculos.stream()
                                                .filter(v -> v.getPlaca() != null
                                                                && placasOcupadas.contains(
                                                                                IncidenteRepository.normalizePlate(v.getPlaca())))
                                                .map(Vehiculo::getId)
                                                .collect(java.util.stream.Collectors.toSet()));

                registrarTiempo(
                                "VEHICULOS DEL CLIENTE",
                                inicioConsulta);

                /*
                 * CONSULTAR INCIDENTES PROPIOS
                 */

                inicioConsulta = System.nanoTime();

                List<Incidente> listaIncidentes = incidentes.listarPorCliente(idUsuario);

                model.addAttribute(
                                "incidentes",
                                listaIncidentes);

                registrarTiempo(
                                "INCIDENTES DEL CLIENTE",
                                inicioConsulta);

                /*
                 * CARGAR INFORMACION FINANCIERA
                 */

                inicioConsulta = System.nanoTime();

                cargarInformacionFinanciera(
                                idUsuario,
                                model);

                Map<Long, Integer> conformidades = Map.of();
                if (repositorioConformidad != null) {
                        try {
                                conformidades = repositorioConformidad.consultarConformidades(idUsuario);
                        } catch (DataAccessException ex) {
                                LOGGER.error("ERROR AL CONSULTAR CONFORMIDAD DEL CLIENTE", ex);
                                model.addAttribute("mensajeErrorConformidad",
                                                "No fue posible consultar la revisión de tus reparaciones.");
                        }
                }
                model.addAttribute("conformidades", conformidades);

                registrarTiempo(
                                "INFORMACION FINANCIERA",
                                inicioConsulta);

                /*
                 * CATALOGOS DE UBICACION
                 */

                inicioConsulta = System.nanoTime();

                model.addAttribute(
                                "provincias",
                                datos.provincias());

                model.addAttribute(
                                "cantones",
                                datos.cantones());

                model.addAttribute(
                                "distritos",
                                datos.distritos());

                registrarTiempo(
                                "CATALOGOS DE UBICACION",
                                inicioConsulta);

                /*
                 * TIPOS DE INCIDENTES
                 */

                inicioConsulta = System.nanoTime();

                model.addAttribute(
                                "tipos",
                                incidentes.tipos());

                registrarTiempo(
                                "TIPOS DE INCIDENTES",
                                inicioConsulta);

                /*
                 * FORMULARIO DEL VEHICULO
                 */

                model.addAttribute(
                                "vehiculoForm",
                                new Vehiculo());

                inicioConsulta = System.nanoTime();

                model.addAttribute(
                                "estadoActivo",
                                vehiculos.estadoActivo());

                registrarTiempo(
                                "ESTADO ACTIVO",
                                inicioConsulta);

                LOGGER.info(
                                "PORTAL CLIENTE PREPARADO | "
                                                + "CLIENTE: {} | TIEMPO TOTAL: {} MS",
                                idUsuario,
                                tiempoTranscurrido(inicioTotal));

                return "cliente/inicio";
        }

        // ==================================================
        // INFORMACION FINANCIERA DEL CLIENTE
        // ==================================================

        /*
         * EL IDENTIFICADOR DEL CLIENTE
         * PROVIENE DE LA SESION AUTENTICADA.
         *
         * NO SE RECIBE DESDE EL NAVEGADOR.
         */

        private void cargarInformacionFinanciera(
                        Long idUsuario,
                        Model model) {

                List<Proforma> listaProformas = new ArrayList<>();

                List<FacturacionIncidente> listaFacturas = new ArrayList<>();

                List<Proforma> proformasPendientes = new ArrayList<>();

                List<Proforma> proformasFacturadas = new ArrayList<>();

                List<FacturacionIncidente> facturasPendientes = new ArrayList<>();

                List<FacturacionIncidente> facturasPagadas = new ArrayList<>();

                BigDecimal totalFacturado = BigDecimal.ZERO;
                BigDecimal totalPagado = BigDecimal.ZERO;
                BigDecimal saldoPendiente = BigDecimal.ZERO;

                boolean informacionFinancieraDisponible = false;

                /*
                 * VALIDAR DISPONIBILIDAD
                 * DE LOS SERVICIOS FINANCIEROS.
                 */

                if (proformas != null && facturacion != null) {

                        try {

                                validarIdentificador(
                                                idUsuario,
                                                "usuario");

                                /*
                                 * CONSULTAR PROFORMAS
                                 * DEL CLIENTE AUTENTICADO.
                                 */

                                long inicioProformas = System.nanoTime();

                                listaProformas.addAll(
                                                proformas.listarPorUsuario(idUsuario));

                                registrarTiempo(
                                                "PROFORMAS DEL CLIENTE",
                                                inicioProformas);

                                /*
                                 * CLASIFICAR PROFORMAS
                                 */

                                for (Proforma proforma : listaProformas) {

                                        if (proforma.isPendiente()) {

                                                proformasPendientes.add(proforma);
                                        }

                                        if (proforma.isFacturada()) {

                                                proformasFacturadas.add(proforma);
                                        }
                                }

                                /*
                                 * CONSULTAR FACTURAS AGRUPADAS
                                 * DEL CLIENTE.
                                 */

                                long inicioFacturas = System.nanoTime();

                                Set<Long> idsFacturasRegistradas = new HashSet<>();

                                List<FacturacionIncidente> facturasCliente = facturacion.listarFacturasPorCliente(
                                                idUsuario);

                                for (FacturacionIncidente factura : facturasCliente) {

                                        if (factura != null
                                                        && factura.getIdFactura() != null
                                                        && idsFacturasRegistradas.add(
                                                                        factura.getIdFactura())) {

                                                listaFacturas.add(factura);
                                        }
                                }

                                registrarTiempo(
                                                "FACTURAS DEL CLIENTE",
                                                inicioFacturas);

                                /*
                                 * CALCULAR RESUMEN FINANCIERO
                                 */

                                for (FacturacionIncidente factura : listaFacturas) {

                                        /*
                                         * NO INCLUIR FACTURAS ANULADAS
                                         * EN LOS TOTALES FINANCIEROS.
                                         */

                                        if (factura.isAnulada()) {

                                                continue;
                                        }

                                        if (factura.isPendiente()) {

                                                facturasPendientes.add(factura);
                                        }

                                        if (factura.isPagada()) {

                                                facturasPagadas.add(factura);
                                        }

                                        totalFacturado = totalFacturado.add(
                                                        importeSeguro(
                                                                        factura.getTotalFactura()));

                                        totalPagado = totalPagado.add(
                                                        importeSeguro(
                                                                        factura.getTotalPagado()));

                                        saldoPendiente = saldoPendiente.add(
                                                        importeSeguro(
                                                                        factura.getSaldoPendiente()));
                                }

                                informacionFinancieraDisponible = true;

                                LOGGER.info(
                                                "RESUMEN FINANCIERO | "
                                                                + "CLIENTE: {} | "
                                                                + "PROFORMAS: {} | FACTURAS: {}",
                                                idUsuario,
                                                listaProformas.size(),
                                                listaFacturas.size());

                        } catch (RuntimeException ex) {

                                LOGGER.error(
                                                "ERROR AL CONSULTAR INFORMACION "
                                                                + "FINANCIERA DEL CLIENTE: {}",
                                                idUsuario,
                                                ex);

                                /*
                                 * EVITAR MOSTRAR INFORMACION
                                 * FINANCIERA INCOMPLETA.
                                 */

                                listaProformas.clear();
                                listaFacturas.clear();
                                proformasPendientes.clear();
                                proformasFacturadas.clear();
                                facturasPendientes.clear();
                                facturasPagadas.clear();

                                totalFacturado = BigDecimal.ZERO;
                                totalPagado = BigDecimal.ZERO;
                                saldoPendiente = BigDecimal.ZERO;

                                model.addAttribute(
                                                "mensajeErrorFinanciero",
                                                "No fue posible consultar tu información "
                                                                + "financiera en este momento.");
                        }
                }

                /*
                 * ENVIAR PROFORMAS A THYMELEAF
                 */

                model.addAttribute(
                                "proformas",
                                listaProformas);

                // IMPORTES CON IVA PARA LA CONFIRMACION DE COTIZACIONES.
                Map<Long, BigDecimal> totalesProformas = new java.util.HashMap<>();
                for (Proforma p : listaProformas) {
                        if (p.getTotalEstimado() != null && p.getTotalEstimado().signum() > 0) {
                                totalesProformas.put(p.getIdProforma(),
                                                p.getTotalEstimado().add(p.getTotalEstimado().multiply(TASA_IVA)
                                                                .setScale(4, RoundingMode.HALF_UP))
                                                                .setScale(2, RoundingMode.HALF_UP));
                        }
                }
                model.addAttribute("totalesProformas", totalesProformas);

                model.addAttribute(
                                "proformasPendientes",
                                proformasPendientes);

                model.addAttribute(
                                "proformasFacturadas",
                                proformasFacturadas);

                model.addAttribute(
                                "cantidadProformas",
                                listaProformas.size());

                model.addAttribute(
                                "cantidadProformasPendientes",
                                proformasPendientes.size());

                model.addAttribute(
                                "cantidadProformasFacturadas",
                                proformasFacturadas.size());

                /*
                 * ENVIAR FACTURAS A THYMELEAF
                 */

                model.addAttribute(
                                "facturas",
                                listaFacturas);

                model.addAttribute(
                                "facturasPendientes",
                                facturasPendientes);

                model.addAttribute(
                                "facturasPagadas",
                                facturasPagadas);

                model.addAttribute(
                                "cantidadFacturas",
                                listaFacturas.size());

                model.addAttribute(
                                "cantidadFacturasPendientes",
                                facturasPendientes.size());

                model.addAttribute(
                                "cantidadFacturasPagadas",
                                facturasPagadas.size());

                /*
                 * ENVIAR RESUMEN FINANCIERO
                 */

                model.addAttribute(
                                "totalFacturado",
                                totalFacturado);

                model.addAttribute(
                                "totalPagado",
                                totalPagado);

                model.addAttribute(
                                "saldoPendiente",
                                saldoPendiente);

                /*
                 * EL HISTORIAL INDIVIDUAL DE PAGOS
                 * SE INTEGRARA CON PAGO SERVICE.
                 */

                model.addAttribute(
                                "pagos",
                                List.of());

                model.addAttribute(
                                "historialPagosDisponible",
                                false);

                /*
                 * NOTIFICACIONES DEL CLIENTE
                 */

                model.addAttribute(
                                "tieneProformasPendientes",
                                !proformasPendientes.isEmpty());

                model.addAttribute(
                                "tieneFacturasPendientes",
                                !facturasPendientes.isEmpty());

                model.addAttribute(
                                "cantidadNotificaciones",
                                proformasPendientes.size()
                                                + facturasPendientes.size());

                model.addAttribute(
                                "informacionFinancieraDisponible",
                                informacionFinancieraDisponible);
        }

        // ==================================================
        // MEDICION DE TIEMPOS DE CARGA
        // ==================================================

        private long tiempoTranscurrido(long inicio) {

                return (System.nanoTime() - inicio)
                                / 1_000_000L;
        }

        private void registrarTiempo(
                        String operacion,
                        long inicio) {

                LOGGER.info(
                                "RENDIMIENTO PORTAL CLIENTE | "
                                                + "{} | {} MS",
                                operacion,
                                tiempoTranscurrido(inicio));
        }

        // ==================================================
        // VALIDAR IMPORTES MONETARIOS
        // ==================================================

        private BigDecimal importeSeguro(
                        BigDecimal importe) {

                return importe == null
                                ? BigDecimal.ZERO
                                : importe;
        }

        // ==================================================
        // VALIDAR SERVICIOS FINANCIEROS
        // ==================================================

        private void validarServiciosFinancieros() {

                if (proformas == null || facturacion == null) {

                        throw new IllegalStateException(
                                        "Los servicios financieros "
                                                        + "no se encuentran disponibles.");
                }
        }

        // ==================================================
        // VALIDAR SERVICIO PDF
        // ==================================================

        private void validarServicioPdf() {

                if (facturaPdfService == null) {

                        throw new IllegalStateException(
                                        "El servicio PDF no se encuentra disponible.");
                }
        }

        // ==================================================
        // NAVEGACION FINANCIERA
        // ==================================================

        @GetMapping("/proformas")
        public String misProformas(Authentication auth) {

                portal.actual(auth);

                return "redirect:/cliente/inicio#mis-proformas";
        }

        // ==================================================
        // MIS FACTURAS: TODAS, PENDIENTES, PAGADAS Y ANULADAS
        // ==================================================

        @GetMapping("/facturas")
        public String misFacturas(Authentication auth, Model model) {

                return mostrarFacturas(auth, model, "todas");
        }

        @GetMapping("/facturas/pendientes")
        public String misFacturasPendientes(Authentication auth, Model model) {

                return mostrarFacturas(auth, model, "pendientes");
        }

        @GetMapping("/facturas/pagadas")
        public String misFacturasPagadas(Authentication auth, Model model) {

                return mostrarFacturas(auth, model, "pagadas");
        }

        @GetMapping("/facturas/anuladas")
        public String misFacturasAnuladas(Authentication auth, Model model) {

                return mostrarFacturas(auth, model, "anuladas");
        }

        /*
         * MUESTRA LAS FACTURAS PROPIAS DEL CLIENTE,
         * FILTRADAS SEGUN EL ESTADO ELEGIDO EN EL SUBMENU.
         */
        private String mostrarFacturas(
                        Authentication auth,
                        Model model,
                        String filtro) {

                Usuario cliente = portal.actual(auth);

                List<FacturacionIncidente> facturas = new ArrayList<>();

                try {

                        validarServiciosFinancieros();

                        Set<Long> ids = new HashSet<>();

                        for (FacturacionIncidente factura : facturacion.listarFacturasPorCliente(
                                        cliente.getId())) {

                                if (factura != null
                                                && factura.getIdFactura() != null
                                                && ids.add(factura.getIdFactura())
                                                && coincideFiltro(factura, filtro)) {

                                        facturas.add(factura);
                                }
                        }

                } catch (RuntimeException ex) {

                        LOGGER.error(
                                        "ERROR AL CONSULTAR FACTURAS DEL CLIENTE: {}",
                                        cliente.getId(),
                                        ex);

                        facturas.clear();

                        model.addAttribute(
                                        "mensajeError",
                                        "No fue posible consultar tus facturas en este momento.");
                }

                model.addAttribute("cliente", cliente);
                model.addAttribute("nombreVisible", nombreVisible(auth, cliente));
                model.addAttribute("seccionActiva", "facturas");
                model.addAttribute("filtroFacturas", filtro);
                model.addAttribute("facturas", facturas);

                return "cliente/facturas";
        }

        private static boolean coincideFiltro(
                        FacturacionIncidente factura,
                        String filtro) {

                return switch (filtro) {
                        case "pendientes" -> factura.isPendiente();
                        case "pagadas" -> factura.isPagada();
                        case "anuladas" -> factura.isAnulada();
                        default -> true;
                };
        }

        @GetMapping("/pagos")
        public String misPagos(Authentication auth) {

                portal.actual(auth);

                return "redirect:/cliente/inicio#mis-pagos";
        }

        // ==================================================
        // CONSULTAR DETALLE DE PROFORMA
        // ==================================================

        /*
         * EL CLIENTE SOLAMENTE PUEDE
         * CONSULTAR SUS PROPIAS PROFORMAS.
         */

        @GetMapping("/proformas/{id}")
        public String detalleProforma(@PathVariable Long id, Authentication auth, Model model) {
                Usuario cliente = portal.actual(auth);
                validarServiciosFinancieros();
                validarIdentificador(id, "proforma");
                proformas.buscarProformaCliente(id, cliente.getId());
                return "redirect:/cliente/inicio#mis-proformas";
        }

        // ==================================================
        // AUTORIZAR O RECHAZAR PROFORMA
        // ==================================================

        /*
         * REGISTRA LA DECISION DEL CLIENTE.
         *
         * LA APROBACION AUTORIZA LA REPARACION
         * SIN GENERAR FACTURA NI COBRAR.
         */

        @PostMapping("/incidentes/{id}/conformidad")
        public String registrarConformidad(
                        @PathVariable Long id,
                        Authentication auth,
                        @RequestParam int conforme,
                        @RequestParam(defaultValue = "") String observaciones,
                        RedirectAttributes redirect) {

                Usuario cliente = portal.actual(auth);
                validarIdentificador(id, "incidente");
                portal.incidentePropio(auth, id);
                String texto = observaciones.trim();
                if ((conforme != 0 && conforme != 1) || texto.length() > 350
                                || (conforme == 0 && texto.isBlank())) {
                        redirect.addFlashAttribute("mensajeError",
                                        "Indica una decisión válida y un motivo si no estás conforme (máximo 350 caracteres).");
                        return "redirect:/cliente/inicio#revision-reparaciones";
                }
                if (repositorioConformidad == null) {
                        throw new IllegalStateException("El servicio de conformidad no está disponible.");
                }
                try {
                        repositorioConformidad.registrarConformidad(id, cliente.getId(), conforme, texto);
                        redirect.addFlashAttribute("mensajeExito", conforme == 1
                                        ? "Conformidad registrada. Ya puedes solicitar la factura."
                                        : "Inconformidad registrada. La facturación permanece bloqueada. Contacta al taller mediante soporte.");
                } catch (DataAccessException ex) {
                        LOGGER.error("ERROR AL REGISTRAR CONFORMIDAD | INCIDENTE: {}", id, ex);
                        redirect.addFlashAttribute("mensajeError",
                                        "No fue posible registrar la respuesta. Revisa el estado actual de la reparación.");
                }
                return "redirect:/cliente/inicio#revision-reparaciones";
        }

        @PostMapping("/proformas/{id}/facturar-reparacion")
        public String facturarReparacion(@PathVariable Long id, Authentication auth,
                        RedirectAttributes redirect) {
                Usuario cliente = portal.actual(auth);
                validarServiciosFinancieros();
                validarIdentificador(id, "proforma");
                Proforma proforma = proformas.buscarProformaCliente(id, cliente.getId());
                portal.incidentePropio(auth, proforma.getIdIncidente());
                if (repositorioConformidad == null || !proforma.isAprobada()
                                || !Integer.valueOf(22).equals(repositorioConformidad
                                                .consultarConformidades(cliente.getId())
                                                .get(proforma.getIdIncidente()))) {
                        redirect.addFlashAttribute("mensajeError", "La reparación debe estar finalizada y aceptada.");
                        return "redirect:/cliente/inicio#revision-reparaciones";
                }
                try {
                        proformas.generarFactura(id);
                        redirect.addFlashAttribute("mensajeExito",
                                        "Factura generada. Puedes consultar el PDF y realizar el pago.");
                        return "redirect:/cliente/inicio#mis-facturas";
                } catch (DataAccessException | IllegalStateException | IllegalArgumentException ex) {
                        LOGGER.error("ERROR AL FACTURAR REPARACION | PROFORMA: {}", id, ex);
                        redirect.addFlashAttribute("mensajeError",
                                        "No fue posible generar la factura. Revisa el estado de la cotización.");
                        return "redirect:/cliente/inicio#revision-reparaciones";
                }
        }

        @PostMapping("/proformas/{id}/autorizar")
        public String autorizarProforma(
                        @PathVariable Long id,
                        Authentication auth,
                        @RequestParam String decision,
                        @RequestParam(defaultValue = "") String observaciones,
                        RedirectAttributes redirect) {

                Usuario cliente = portal.actual(auth);

                validarServiciosFinancieros();

                validarIdentificador(id, "proforma");

                /*
                 * NORMALIZAR DECISION
                 */

                String decisionNormalizada = decision == null
                                ? ""
                                : decision.trim()
                                                .toUpperCase(Locale.ROOT);

                if (!"APROBADA".equals(decisionNormalizada)
                                && !"RECHAZADA".equals(decisionNormalizada)) {

                        throw new IllegalArgumentException(
                                        "Seleccione una decisión válida.");
                }

                /*
                 * VALIDAR PROPIETARIO DE PROFORMA
                 */

                Proforma actual = proformas.buscarProformaCliente(
                                id,
                                cliente.getId());

                /*
                 * VALIDAR INCIDENTE PROPIO
                 */

                portal.incidentePropio(
                                auth,
                                actual.getIdIncidente());

                /*
                 * VALIDAR ESTADO PENDIENTE
                 */

                if (!actual.isPendiente()) {

                        throw new IllegalStateException(
                                        "La proforma ya fue procesada.");
                }

                /*
                 * REGISTRAR AUTORIZACION
                 * DENTRO DE UNA TRANSACCION.
                 */

                Proforma resultado = proformas.autorizarProforma(
                                id,
                                cliente.getId(),
                                decisionNormalizada,
                                limpiarTexto(observaciones));

                // CONFIRMAR APROBACION SIN FACTURACION ANTICIPADA
                if ("APROBADA".equals(decisionNormalizada)) {

                        if (!resultado.isAprobada()) {
                                throw new IllegalStateException(
                                                "No fue posible confirmar la aprobación de la cotización.");
                        }

                        LOGGER.info("PROFORMA APROBADA | PROFORMA: {} | CLIENTE: {}",
                                        id, cliente.getId());

                        redirect.addFlashAttribute("mensajeExito",
                                        "Su cotización ha sido aprobada correctamente. "
                                                        + "El taller podrá comenzar la reparación. "
                                                        + "No debe realizar ningún pago en este momento.");

                        return "redirect:/cliente/inicio";
                }

                /*
                 * PROFORMA RECHAZADA
                 */

                LOGGER.info(
                                "PROFORMA RECHAZADA | "
                                                + "PROFORMA: {} | CLIENTE: {}",
                                id,
                                cliente.getId());

                redirect.addFlashAttribute(
                                "mensajeExito",
                                "La proforma fue rechazada correctamente.");

                return "redirect:/cliente/inicio";
        }

        // ==================================================
        // FACTURA (PDF) Y PAGINA DE PAGO
        // ==================================================

        /*
         * LA FACTURA ES SOLO INFORMATIVA: SE CONSULTA EN PDF.
         * LA RUTA ANTERIOR DEL DETALLE LLEVA AL DOCUMENTO.
         */

        @GetMapping("/facturas/{id}")
        public String verFactura(
                        @PathVariable Long id,
                        Authentication auth) {

                Usuario cliente = portal.actual(auth);

                validarServiciosFinancieros();

                FacturacionIncidente factura = buscarFacturaCliente(
                                id,
                                cliente.getId());

                return "redirect:/cliente/facturas/" + factura.getIdFactura() + "/pdf";
        }

        /*
         * PAGINA DE PAGO DE UNA FACTURA PROPIA.
         * MUESTRA LO QUE SE PAGA, EL MONTO Y LOS METODOS DE PAGO ACTIVOS.
         */

        // ==================================================
        // VISUALIZAR FACTURA DEL CLIENTE EN PDF
        // ==================================================

        /*
         * PERMITE VISUALIZAR LA FACTURA ORIGINAL
         * DIRECTAMENTE EN EL NAVEGADOR.
         *
         * NO UTILIZA UNA PAGINA THYMELEAF.
         * NO MUESTRA MENU LATERAL.
         * NO MUESTRA BOTONES DE PAGO.
         * NO GENERA UNA NUEVA FACTURA.
         * NO MODIFICA EL CONSECUTIVO.
         *
         * UTILIZA LOS DETALLES REALES
         * DE LA VENTA REGISTRADA EN ORACLE.
         */

        @GetMapping(value = "/facturas/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
        @ResponseBody
        public ResponseEntity<byte[]> visualizarFacturaPdf(
                        @PathVariable Long id,
                        Authentication auth) {

                try {

                        /*
                         * OBTENER CLIENTE AUTENTICADO
                         */

                        Usuario cliente = portal.actual(auth);

                        validarServiciosFinancieros();

                        validarServicioPdf();

                        validarIdentificador(
                                        id,
                                        "factura");

                        /*
                         * VALIDAR PROPIEDAD DE FACTURA
                         */

                        buscarFacturaCliente(
                                        id,
                                        cliente.getId());

                        /*
                         * CONSULTAR DOCUMENTO ORIGINAL
                         */

                        IncidenteService.DocumentoFactura documento = facturacion.obtenerDocumentoFacturaCliente(
                                        id,
                                        cliente.getId());

                        FacturacionIncidente factura = documento.factura();

                        /*
                         * CONSULTAR INCIDENTE ASOCIADO
                         */

                        Incidente incidente = obtenerIncidenteConEtiquetas(
                                        auth,
                                        cliente.getId(),
                                        factura.getIdIncidente());

                        /*
                         * CONSTRUIR NOMBRE DEL CLIENTE
                         */

                        String nombreCompleto = nombreCompletoFactura(
                                        auth,
                                        cliente);

                        /*
                         * CONSTRUIR DETALLES DE FACTURA
                         */

                        List<LineaFacturaPdf> lineas = construirLineasFacturaPdf(
                                        documento.detalles());

                        /*
                         * CONSTRUIR INFORMACION COMPLEMENTARIA
                         *
                         * LOS DATOS NO VERIFICADOS
                         * SE ENVIAN COMO NULL.
                         *
                         * NO SE UTILIZAN DATOS FISCALES
                         * O DE CONTACTO INVENTADOS.
                         */

                        DatosFacturaPdf datosPdf = new DatosFacturaPdf(
                                        nombreCompleto,
                                        null,
                                        null,
                                        null,
                                        null,
                                        incidente.getPlacaVehiculo(),
                                        incidente.getVehiculoEtiqueta(),
                                        factura.getIdIncidente(),
                                        factura.getIdProforma(),
                                        null,
                                        null,
                                        null,
                                        factura.getTotalPagado());

                        /*
                         * GENERAR DOCUMENTO PDF
                         */

                        byte[] pdf = facturaPdfService.generarPdf(
                                        factura.getIdFactura(),
                                        datosPdf,
                                        lineas);

                        /*
                         * VALIDAR DOCUMENTO GENERADO
                         */

                        if (pdf == null || pdf.length == 0) {

                                throw new IllegalStateException(
                                                "No fue posible generar el documento PDF.");
                        }

                        /*
                         * CONSTRUIR RESPUESTA HTTP
                         *
                         * INLINE PERMITE VISUALIZAR
                         * EL DOCUMENTO EN EL NAVEGADOR
                         * SIN FORZAR SU DESCARGA.
                         */

                        HttpHeaders headers = new HttpHeaders();

                        headers.setContentType(
                                        MediaType.APPLICATION_PDF);

                        headers.setContentDisposition(
                                        ContentDisposition.inline()
                                                        .filename(
                                                                        "Factura-"
                                                                                        + factura.getIdFactura()
                                                                                        + ".pdf")
                                                        .build());

                        /*
                         * EVITAR ALMACENAMIENTO EN CACHE
                         * DE DOCUMENTOS PRIVADOS.
                         */

                        headers.setCacheControl(
                                        CacheControl.noStore());

                        headers.setContentLength(
                                        pdf.length);

                        headers.set(
                                        "X-Content-Type-Options",
                                        "nosniff");

                        LOGGER.info(
                                        "FACTURA PDF VISUALIZADA | "
                                                        + "FACTURA: {} | CLIENTE: {}",
                                        factura.getIdFactura(),
                                        cliente.getId());

                        return ResponseEntity.ok()
                                        .headers(headers)
                                        .body(pdf);

                } catch (AccessDeniedException ex) {

                        LOGGER.warn(
                                        "ACCESO DENEGADO A FACTURA PDF | "
                                                        + "FACTURA: {}",
                                        id);

                        return ResponseEntity
                                        .status(HttpStatus.FORBIDDEN)
                                        .cacheControl(CacheControl.noStore())
                                        .build();

                } catch (IllegalArgumentException ex) {

                        LOGGER.warn(
                                        "SOLICITUD PDF INVALIDA | FACTURA: {}",
                                        id);

                        return ResponseEntity
                                        .badRequest()
                                        .cacheControl(CacheControl.noStore())
                                        .build();

                } catch (SQLException
                                | IOException
                                | IllegalStateException
                                | DataAccessException ex) {

                        LOGGER.error(
                                        "ERROR AL GENERAR FACTURA PDF | "
                                                        + "FACTURA: {}",
                                        id,
                                        ex);

                        return ResponseEntity
                                        .status(HttpStatus.INTERNAL_SERVER_ERROR)
                                        .cacheControl(CacheControl.noStore())
                                        .build();
                }
        }

        // ==================================================
        // CONSTRUIR LINEAS DEL DOCUMENTO PDF
        // ==================================================

        /*
         * UTILIZA LOS SERVICIOS Y REPUESTOS
         * REGISTRADOS EN EL DETALLE DE VENTA.
         *
         * NO UTILIZA PRECIOS ACTUALES
         * DEL CATALOGO DE PRODUCTOS.
         */

        private List<LineaFacturaPdf> construirLineasFacturaPdf(
                        List<DetalleVenta> detalles) {

                return FacturaPdfService.lineasDesdeDetallesVenta(
                                detalles);
        }

        // ==================================================
        // BUSCAR FACTURA DEL CLIENTE
        // ==================================================

        /*
         * VERIFICA QUE LA FACTURA
         * PERTENEZCA A UNO DE LOS
         * INCIDENTES DEL USUARIO.
         */

        private FacturacionIncidente buscarFacturaCliente(
                        Long idFactura,
                        Long idUsuario) {

                validarIdentificador(
                                idFactura,
                                "factura");

                validarIdentificador(
                                idUsuario,
                                "usuario");

                return facturacion.buscarFacturaCliente(
                                idFactura,
                                idUsuario)
                                .orElseThrow(
                                                () -> new AccessDeniedException(
                                                                "No tiene permiso para "
                                                                                + "consultar esta factura."));
        }

        // ==================================================
        // CONSULTAR INCIDENTE PROPIO CON ETIQUETAS
        // ==================================================

        /*
         * COMPLETA LAS ETIQUETAS DEL INCIDENTE
         * Y LA INFORMACION DEL VEHICULO.
         *
         * CONSERVA LA VALIDACION
         * DE PROPIEDAD DEL INCIDENTE.
         */

        private Incidente obtenerIncidenteConEtiquetas(
                        Authentication auth,
                        Long idUsuario,
                        Long idIncidente) {

                validarIdentificador(
                                idUsuario,
                                "usuario");

                validarIdentificador(
                                idIncidente,
                                "incidente");

                Incidente incidente = portal.incidentePropio(
                                auth,
                                idIncidente);

                boolean faltaTipo = incidente.getTipoEtiqueta() == null
                                || incidente.getTipoEtiqueta().isBlank();

                boolean faltaEstado = incidente.getEstadoEtiqueta() == null
                                || incidente.getEstadoEtiqueta().isBlank();

                boolean faltaPlaca = incidente.getPlacaVehiculo() == null
                                || incidente.getPlacaVehiculo().isBlank();

                boolean faltaVehiculo = incidente.getVehiculoEtiqueta() == null
                                || incidente.getVehiculoEtiqueta().isBlank();

                /*
                 * EVITAR CONSULTAS INNECESARIAS
                 */

                if (!faltaTipo
                                && !faltaEstado
                                && !faltaPlaca
                                && !faltaVehiculo) {

                        return incidente;
                }

                /*
                 * CONSULTAR INCIDENTES DEL CLIENTE
                 */

                List<Incidente> listaIncidentes = incidentes.listarPorCliente(
                                idUsuario);

                if (listaIncidentes != null) {

                        for (Incidente registro : listaIncidentes) {

                                if (registro == null
                                                || !idIncidente.equals(registro.getId())
                                                || !idUsuario.equals(registro.getIdUsuario())) {

                                        continue;
                                }

                                /*
                                 * COMPLETAR TIPO DE INCIDENTE
                                 */

                                if (faltaTipo
                                                && registro.getTipoEtiqueta() != null
                                                && !registro.getTipoEtiqueta().isBlank()) {

                                        incidente.setTipoEtiqueta(
                                                        registro.getTipoEtiqueta());
                                }

                                /*
                                 * COMPLETAR ESTADO DEL INCIDENTE
                                 */

                                if (faltaEstado
                                                && registro.getEstadoEtiqueta() != null
                                                && !registro.getEstadoEtiqueta().isBlank()) {

                                        incidente.setEstadoEtiqueta(
                                                        registro.getEstadoEtiqueta());
                                }

                                /*
                                 * COMPLETAR PLACA DEL VEHICULO
                                 */

                                if (faltaPlaca
                                                && registro.getPlacaVehiculo() != null
                                                && !registro.getPlacaVehiculo().isBlank()) {

                                        incidente.setPlacaVehiculo(
                                                        registro.getPlacaVehiculo());
                                }

                                /*
                                 * COMPLETAR DESCRIPCION DEL VEHICULO
                                 */

                                if (faltaVehiculo
                                                && registro.getVehiculoEtiqueta() != null
                                                && !registro.getVehiculoEtiqueta().isBlank()) {

                                        incidente.setVehiculoEtiqueta(
                                                        registro.getVehiculoEtiqueta());
                                }

                                break;
                        }
                }

                LOGGER.info(
                                "DETALLE INCIDENTE | ID: {} | "
                                                + "TIPO: {} | ESTADO: {}",
                                idIncidente,
                                incidente.getTipoEtiqueta(),
                                incidente.getEstadoEtiqueta());

                return incidente;
        }

        // ==================================================
        // OBTENER NOMBRE COMPLETO PARA FACTURA
        // ==================================================

        private String nombreCompletoFactura(
                        Authentication auth,
                        Usuario cliente) {

                List<String> nombres = new ArrayList<>();

                if (cliente.getNombre() != null
                                && !cliente.getNombre().isBlank()) {

                        nombres.add(
                                        cliente.getNombre().trim());
                }

                if (cliente.getPrimerApellido() != null
                                && !cliente.getPrimerApellido().isBlank()) {

                        nombres.add(
                                        cliente.getPrimerApellido().trim());
                }

                if (cliente.getSegundoApellido() != null
                                && !cliente.getSegundoApellido().isBlank()) {

                        nombres.add(
                                        cliente.getSegundoApellido().trim());
                }

                return nombres.isEmpty()
                                ? nombreVisible(auth, cliente)
                                : String.join(" ", nombres);
        }

        // ==================================================
        // OBTENER NOMBRE VISIBLE DEL CLIENTE
        // ==================================================

        static String nombreVisible(
                        Authentication auth,
                        Usuario cliente) {

                if (cliente.getNombre() != null
                                && !cliente.getNombre().isBlank()) {

                        return cliente.getNombre().trim();
                }

                if (auth instanceof OAuth2AuthenticationToken oauth) {

                        Object login = oauth.getPrincipal()
                                        .getAttribute("login");

                        if (login != null
                                        && !login.toString().isBlank()) {

                                return login.toString();
                        }
                }

                return cliente.getUsername();
        }

        // ==================================================
        // CONSULTAR CUENTA DEL CLIENTE
        // ==================================================

        @GetMapping("/cuenta")
        public String cuenta(
                        Authentication auth,
                        Model model) {

                Usuario cliente = portal.actual(auth);

                model.addAttribute(
                                "cliente",
                                cliente);

                model.addAttribute(
                                "nombreVisible",
                                nombreVisible(auth, cliente));

                model.addAttribute(
                                "seccionActiva",
                                "cuenta");

                /*
                 * VALIDAR CONTRASEÑA LOCAL
                 */

                model.addAttribute(
                                "tienePassword",
                                cliente.getPassword() != null
                                                && !cliente.getPassword().isBlank());

                model.addAttribute(
                                "correos",
                                datos.correos(cliente.getId()));

                model.addAttribute(
                                "telefonos",
                                datos.telefonos(cliente.getId()));

                model.addAttribute(
                                "direcciones",
                                datos.direcciones(cliente.getId()));

                model.addAttribute(
                                "provincias",
                                datos.provincias());

                model.addAttribute(
                                "cantones",
                                datos.cantones());

                model.addAttribute(
                                "distritos",
                                datos.distritos());

                return "cliente/cuenta";
        }

        // ==================================================
        // CAMPOS PERMITIDOS DEL VEHICULO
        // ==================================================

        @InitBinder("vehiculoForm")
        public void camposVehiculo(
                        WebDataBinder binder) {

                binder.setAllowedFields(
                                "placa",
                                "codigoChasis",
                                "idMarca",
                                "idModelo",
                                "idAnio");
        }

        // ==================================================
        // FORMULARIO DE VEHICULO PROPIO
        // ==================================================

        @GetMapping("/vehiculos/nuevo")
        public String nuevoVehiculo(
                        Authentication auth,
                        Model model) {

                portal.actual(auth);

                model.addAttribute(
                                "vehiculoForm",
                                new Vehiculo());

                return formularioVehiculo(model);
        }

        // ==================================================
        // VALIDAR PLACA DEL VEHICULO
        // ==================================================

        @GetMapping("/vehiculos/validar-placa")
        @ResponseBody
        public Map<String, Boolean> validarPlacaVehiculo(
                        Authentication auth,
                        @RequestParam String placa) {

                portal.actual(auth);

                boolean duplicada = vehiculos.placaRegistrada(
                                placa,
                                null);

                boolean enProceso = duplicada
                                && incidentes.placasConIncidenteEnProceso()
                                                .contains(IncidenteRepository.normalizePlate(placa));

                return Map.of(
                                "duplicada",
                                duplicada,
                                "enProceso",
                                enProceso);
        }

        // ==================================================
        // CATALOGO DE MARCAS
        // ==================================================

        @GetMapping("/vehiculos/catalogos/marcas")
        @ResponseBody
        public Object catalogoMarcas(
                        Authentication auth) {

                portal.actual(auth);

                Long activo = vehiculos.estadoActivo();

                return vehiculos.marcas()
                                .stream()
                                .filter(marca -> activo.equals(marca.getEstadoId()))
                                .toList();
        }

        // ==================================================
        // CATALOGO DE MODELOS
        // ==================================================

        @GetMapping("/vehiculos/catalogos/modelos")
        @ResponseBody
        public Object catalogoModelos(
                        Authentication auth,
                        @RequestParam Long idMarca) {

                portal.actual(auth);

                validarIdentificador(
                                idMarca,
                                "marca");

                Long activo = vehiculos.estadoActivo();

                return vehiculos.modelos()
                                .stream()
                                .filter(modelo -> idMarca.equals(modelo.getPadreId())
                                                && activo.equals(
                                                                modelo.getEstadoId()))
                                .toList();
        }

        // ==================================================
        // CATALOGO DE ANIOS
        // ==================================================

        @GetMapping("/vehiculos/catalogos/anios")
        @ResponseBody
        public Object catalogoAnios(
                        Authentication auth,
                        @RequestParam Long idModelo) {

                portal.actual(auth);

                validarIdentificador(
                                idModelo,
                                "modelo");

                Long activo = vehiculos.estadoActivo();

                /*
                 * EL ANIO ES UN CATALOGO INDEPENDIENTE.
                 * SE DEVUELVEN TODOS LOS ANIOS ACTIVOS.
                 */

                return vehiculos.anios()
                                .stream()
                                .filter(anio -> activo.equals(
                                                anio.getEstadoId()))
                                .toList();
        }

        // ==================================================
        // GUARDAR VEHICULO PROPIO
        // ==================================================

        @PostMapping("/vehiculos/guardar")
        public String guardarVehiculo(
                        Authentication auth,
                        @Valid @ModelAttribute("vehiculoForm") Vehiculo formulario,
                        BindingResult errores,
                        Model model,
                        RedirectAttributes redirect) {

                portal.actual(auth);

                if (errores.hasErrors()) {

                        return formularioVehiculo(model);
                }

                try {

                        portal.agregarVehiculo(
                                        auth,
                                        formulario);

                        redirect.addFlashAttribute(
                                        "mensajeExito",
                                        "Vehículo agregado a tu cuenta "
                                                        + "correctamente.");

                        return "redirect:/cliente/inicio#mis-vehiculos";

                } catch (IllegalArgumentException ex) {

                        LOGGER.warn(
                                        "VALIDACION AL GUARDAR VEHICULO: {}",
                                        ex.getMessage());

                        model.addAttribute(
                                        "mensajeError",
                                        ex.getMessage());

                } catch (IllegalStateException
                                | DataAccessException ex) {

                        LOGGER.error(
                                        "ERROR AL GUARDAR VEHICULO DEL CLIENTE",
                                        ex);

                        model.addAttribute(
                                        "mensajeError",
                                        "No fue posible guardar el vehículo. "
                                                        + "Inténtalo nuevamente.");
                }

                return formularioVehiculo(model);
        }

        // ==================================================
        // PREPARAR FORMULARIO DEL VEHICULO
        // ==================================================

        private String formularioVehiculo(Model model) {

                model.addAttribute(
                                "portalCliente",
                                true);

                model.addAttribute(
                                "esNuevo",
                                true);

                model.addAttribute(
                                "marcas",
                                vehiculos.marcas());

                model.addAttribute(
                                "modelos",
                                vehiculos.modelos());

                model.addAttribute(
                                "anios",
                                vehiculos.anios());

                model.addAttribute(
                                "estadoActivo",
                                vehiculos.estadoActivo());

                return "vehiculos/formulario";
        }

        // ==================================================
        // CONSULTAR INCIDENTE PROPIO
        // ==================================================

        @GetMapping("/incidentes/{id}")
        public String incidente(
                        @PathVariable Long id,
                        Authentication auth,
                        Model model) {

                var incidente = portal.incidentePropio(
                                auth,
                                id);

                model.addAttribute(
                                "incidente",
                                incidente);

                model.addAttribute(
                                "seccionActiva",
                                "incidentes");

                model.addAttribute(
                                "evidencias",
                                evidencias.listar(id));

                String estado = incidentes.listarPorCliente(
                                portal.actual(auth).getId())
                                .stream()
                                .filter(item -> id.equals(item.getId()))
                                .map(item -> item.getEstadoEtiqueta())
                                .filter(etiqueta -> etiqueta != null)
                                .findFirst()
                                .orElse("Sin estado");

                model.addAttribute(
                                "estado",
                                estado);

                return "cliente/incidente";
        }

        // ==================================================
        // ACTUALIZAR PERFIL DEL CLIENTE
        // ==================================================

        @PostMapping("/perfil")
        public String perfil(
                        Authentication auth,
                        @RequestParam String nombre,
                        @RequestParam String primerApellido,
                        @RequestParam(defaultValue = "") String segundoApellido,
                        HttpServletRequest request,
                        RedirectAttributes redirect) {

                portal.actualizarPerfil(
                                auth,
                                nombre,
                                primerApellido,
                                segundoApellido);

                request.getSession().setAttribute(
                                "nombreUsuario",
                                (nombre
                                                + " "
                                                + primerApellido
                                                + " "
                                                + segundoApellido).trim());

                return exito(
                                redirect,
                                "Datos personales actualizados.");
        }

        // ==================================================
        // CAMBIAR CONTRASEÑA
        // ==================================================

        @PostMapping("/password")
        public String password(
                        Authentication auth,
                        @RequestParam String actual,
                        @RequestParam String nueva,
                        @RequestParam String confirmacion,
                        HttpServletRequest request) {

                portal.actual(auth);

                usuarios.cambiarPasswordPropia(
                                auth.getName(),
                                actual,
                                nueva,
                                confirmacion);

                request.getSession().invalidate();

                SecurityContextHolder.clearContext();

                return "redirect:/login?passwordChanged=true";
        }

        // ==================================================
        // CREAR CONTRASEÑA PARA CUENTAS GITHUB
        // ==================================================

        @PostMapping("/password/crear")
        public String crearPassword(
                        Authentication auth,
                        @RequestParam String nueva,
                        @RequestParam String confirmacion,
                        RedirectAttributes redirect) {

                if (!(auth instanceof OAuth2AuthenticationToken)) {

                        throw new AccessDeniedException(
                                        "Acceso restringido.");
                }

                portal.actual(auth);

                usuarios.crearPasswordGithub(
                                auth.getName(),
                                nueva,
                                confirmacion);

                redirect.addFlashAttribute(
                                "mensajeExito",
                                "Contraseña creada. También puedes iniciar "
                                                + "sesión con el usuario "
                                                + auth.getName()
                                                + " y tu contraseña.");

                return "redirect:/cliente/cuenta";
        }

        // ==================================================
        // GUARDAR DATOS DE CONTACTO
        // ==================================================

        @PostMapping("/datos/{tipo}")
        public String dato(
                        @PathVariable String tipo,
                        Authentication auth,
                        @RequestParam(defaultValue = "") String valor,
                        @RequestParam(defaultValue = "") String valorAnterior,
                        @RequestParam(required = false) Long idProvincia,
                        @RequestParam(required = false) Long idCanton,
                        @RequestParam(required = false) Long idDistrito,
                        @RequestParam(defaultValue = "") String otrasSenas,
                        @RequestParam(defaultValue = "false") boolean editar,
                        RedirectAttributes redirect) {

                DatoContacto dato = dato(
                                valor,
                                idProvincia,
                                idCanton,
                                idDistrito);

                dato.setValorAnterior(
                                valorAnterior);

                dato.setOtrasSenas(
                                otrasSenas);

                portal.guardarDato(
                                auth,
                                tipo,
                                dato,
                                editar);

                return exito(
                                redirect,
                                "Dato de contacto guardado.");
        }

        // ==================================================
        // ACTIVAR O DESACTIVAR DATOS DE CONTACTO
        // ==================================================

        @PostMapping("/datos/{tipo}/estado")
        public String estado(
                        @PathVariable String tipo,
                        Authentication auth,
                        @RequestParam(defaultValue = "") String valor,
                        @RequestParam(required = false) Long idProvincia,
                        @RequestParam(required = false) Long idCanton,
                        @RequestParam(required = false) Long idDistrito,
                        @RequestParam(defaultValue = "false") boolean reactivar,
                        RedirectAttributes redirect) {

                portal.estadoDato(
                                auth,
                                tipo,
                                dato(
                                                valor,
                                                idProvincia,
                                                idCanton,
                                                idDistrito),
                                reactivar);

                return exito(
                                redirect,
                                reactivar
                                                ? "Dato reactivado."
                                                : "Dato desactivado.");
        }

        // ==================================================
        // CONSTRUIR DATO DE CONTACTO
        // ==================================================

        private DatoContacto dato(
                        String valor,
                        Long provincia,
                        Long canton,
                        Long distrito) {

                DatoContacto dato = new DatoContacto();

                dato.setValor(valor);

                dato.setIdProvincia(provincia);

                dato.setIdCanton(canton);

                dato.setIdDistrito(distrito);

                return dato;
        }

        // ==================================================
        // REPORTAR INCIDENTE DESDE EL CLIENTE
        // ==================================================

        /*
         * PERMITE REPORTAR INCIDENTES PARA:
         *
         * 1. VEHICULO PROPIO.
         * 2. VEHICULO DE OTRO PROPIETARIO.
         * 3. VEHICULO NUEVO.
         *
         * NO MODIFICA AUTOMATICAMENTE
         * EL PROPIETARIO DEL VEHICULO.
         */

        @PostMapping("/incidentes")
        public String reportar(
                        Authentication auth,
                        @RequestParam(defaultValue = "PROPIO") String modoVehiculo,
                        @RequestParam(required = false) Long idVehiculo,
                        @RequestParam(defaultValue = "") String placa,
                        @RequestParam(defaultValue = "") String codigoChasis,
                        @RequestParam(required = false) Long idMarca,
                        @RequestParam(required = false) Long idModelo,
                        @RequestParam(required = false) Long idAnio,
                        @RequestParam Long idTipoIncidente,
                        @RequestParam Long idProvincia,
                        @RequestParam Long idCanton,
                        @RequestParam Long idDistrito,
                        @RequestParam String detalles,
                        @RequestParam(defaultValue = "") String otrasSenas,
                        @RequestParam(defaultValue = "") String nombreContacto,
                        @RequestParam(defaultValue = "") String primerApellidoContacto,
                        @RequestParam(defaultValue = "") String segundoApellidoContacto,
                        @RequestParam String telefono,
                        @RequestParam(defaultValue = "") String correo,
                        RedirectAttributes redirect) {

                /*
                 * OBTENER CLIENTE AUTENTICADO
                 */

                Usuario cliente = portal.actual(auth);

                /*
                 * VALIDAR DATOS GENERALES
                 */

                validarIdentificador(
                                idTipoIncidente,
                                "tipo de incidente");

                validarIdentificador(
                                idProvincia,
                                "provincia");

                validarIdentificador(
                                idCanton,
                                "cantón");

                validarIdentificador(
                                idDistrito,
                                "distrito");

                /*
                 * VALIDAR DESCRIPCION LIBRE
                 */

                if (detalles == null || detalles.isBlank()) {

                        throw new IllegalArgumentException(
                                        "Describa lo sucedido.");
                }

                if (detalles.trim().length() > 500) {

                        throw new IllegalArgumentException(
                                        "La descripción admite un máximo "
                                                        + "de 500 caracteres.");
                }

                /*
                 * NORMALIZAR MODO DEL VEHICULO
                 */

                String modo = modoVehiculo == null
                                ? "PROPIO"
                                : modoVehiculo.trim()
                                                .toUpperCase(Locale.ROOT);

                LOGGER.info(
                                "SOLICITUD DE ASISTENCIA | "
                                                + "CLIENTE: {} | MODO VEHICULO: {}",
                                cliente.getId(),
                                modo);

                /*
                 * CASO 1:
                 * VEHICULO PROPIO
                 */

                if ("PROPIO".equals(modo)) {

                        validarIdentificador(
                                        idVehiculo,
                                        "vehículo");

                        portal.reportar(
                                        auth,
                                        idVehiculo,
                                        idTipoIncidente,
                                        idProvincia,
                                        idCanton,
                                        idDistrito,
                                        otrasSenas,
                                        detalles,
                                        nombreContacto,
                                        primerApellidoContacto,
                                        segundoApellidoContacto,
                                        telefono,
                                        correo);

                        /*
                         * CASO 2:
                         * VEHICULO INGRESADO POR PLACA
                         */

                } else if ("OTRO".equals(modo)
                                || "NUEVO".equals(modo)) {

                        String placaNormalizada = normalizarPlaca(placa);

                        /*
                         * BUSCAR VEHICULO EXISTENTE
                         */

                        Optional<Vehiculo> existente = vehiculos.buscarPorPlaca(
                                        placaNormalizada);

                        /*
                         * CASO 2.1:
                         * VEHICULO EXISTENTE
                         */

                        if (existente.isPresent()) {

                                Vehiculo vehiculo = existente.get();

                                if (!vehiculos.estadoActivo()
                                                .equals(vehiculo.getIdEstado())) {

                                        throw new IllegalArgumentException(
                                                        "No fue posible utilizar este vehículo. "
                                                                        + "Comuníquese con administración.");
                                }

                                /*
                                 * REPORTAR INCIDENTE SIN
                                 * MODIFICAR PROPIETARIO.
                                 */

                                portal.reportarOtroVehiculo(
                                                auth,
                                                vehiculo.getId(),
                                                idTipoIncidente,
                                                idProvincia,
                                                idCanton,
                                                idDistrito,
                                                otrasSenas,
                                                detalles,
                                                nombreContacto,
                                                primerApellidoContacto,
                                                segundoApellidoContacto,
                                                telefono,
                                                correo);

                                /*
                                 * CASO 2.2:
                                 * VEHICULO NUEVO
                                 */

                        } else {

                                validarIdentificador(
                                                idMarca,
                                                "marca");

                                validarIdentificador(
                                                idModelo,
                                                "modelo");

                                validarIdentificador(
                                                idAnio,
                                                "año");

                                /*
                                 * CONSTRUIR VEHICULO
                                 */

                                Vehiculo nuevo = new Vehiculo();

                                nuevo.setPlaca(
                                                placaNormalizada);

                                nuevo.setCodigoChasis(
                                                limpiarTexto(codigoChasis));

                                nuevo.setIdMarca(
                                                idMarca);

                                nuevo.setIdModelo(
                                                idModelo);

                                nuevo.setIdAnio(
                                                idAnio);

                                /*
                                 * NO ASIGNAR PROPIETARIO
                                 * AUTOMATICAMENTE.
                                 */

                                nuevo.setIdUsuario(null);

                                /*
                                 * REGISTRAR VEHICULO E INCIDENTE
                                 */

                                portal.reportarVehiculoNuevo(
                                                auth,
                                                nuevo,
                                                idTipoIncidente,
                                                idProvincia,
                                                idCanton,
                                                idDistrito,
                                                otrasSenas,
                                                detalles,
                                                nombreContacto,
                                                primerApellidoContacto,
                                                segundoApellidoContacto,
                                                telefono,
                                                correo);
                        }

                } else {

                        throw new IllegalArgumentException(
                                        "Seleccione una opción válida "
                                                        + "de vehículo.");
                }

                /*
                 * CONFIRMAR REGISTRO
                 */

                LOGGER.info(
                                "INCIDENTE REPORTADO CORRECTAMENTE | "
                                                + "CLIENTE: {}",
                                cliente.getId());

                redirect.addFlashAttribute(
                                "mensajeExito",
                                "Incidente reportado correctamente. "
                                                + "Tu solicitud de asistencia fue registrada.");

                return "redirect:/cliente/inicio";
        }

        // ==================================================
        // VALIDAR IDENTIFICADORES
        // ==================================================

        private void validarIdentificador(
                        Long id,
                        String campo) {

                if (id == null || id <= 0) {

                        throw new IllegalArgumentException(
                                        "Debe seleccionar un valor válido para "
                                                        + campo
                                                        + ".");
                }
        }

        // ==================================================
        // NORMALIZAR PLACA
        // ==================================================

        private String normalizarPlaca(
                        String placa) {

                if (placa == null || placa.isBlank()) {

                        throw new IllegalArgumentException(
                                        "Debe ingresar la placa del vehículo.");
                }

                String normalizada = VehiculoIncidenteForm.normalizarPlaca(
                                placa);

                if (normalizada == null
                                || normalizada.isBlank()) {

                        throw new IllegalArgumentException(
                                        "Debe ingresar una placa válida.");
                }

                if (normalizada.length() > 10) {

                        throw new IllegalArgumentException(
                                        "La placa admite un máximo "
                                                        + "de 10 caracteres.");
                }

                if (!normalizada.matches(
                                "[A-Z0-9][A-Z0-9 -]*")) {

                        throw new IllegalArgumentException(
                                        "La placa contiene caracteres no válidos.");
                }

                return normalizada;
        }

        // ==================================================
        // LIMPIAR TEXTO
        // ==================================================

        private String limpiarTexto(
                        String texto) {

                if (texto == null || texto.isBlank()) {

                        return null;
                }

                return texto.trim();
        }

        // ==================================================
        // MENSAJE DE OPERACION CORRECTA
        // ==================================================

        private String exito(
                        RedirectAttributes redirect,
                        String mensaje) {

                redirect.addFlashAttribute(
                                "mensajeExito",
                                mensaje);

                return "redirect:/cliente/inicio";
        }

        // ==================================================
        // MANEJO DE ERRORES DE VALIDACION
        // ==================================================

        @ExceptionHandler(IllegalArgumentException.class)
        public String validacion(
                        IllegalArgumentException ex,
                        RedirectAttributes redirect) {

                LOGGER.warn(
                                "ERROR DE VALIDACION EN PORTAL CLIENTE: {}",
                                ex.getMessage());

                redirect.addFlashAttribute(
                                "mensajeError",
                                ex.getMessage());

                return "redirect:/cliente/inicio";
        }

        // ==================================================
        // MANEJO DE ERRORES INTERNOS
        // ==================================================

        @ExceptionHandler({
                        IllegalStateException.class,
                        DataAccessException.class
        })
        public String fallo(
                        Exception ex,
                        RedirectAttributes redirect) {

                LOGGER.error(
                                "ERROR INTERNO EN EL PORTAL DEL CLIENTE",
                                ex);

                redirect.addFlashAttribute(
                                "mensajeError",
                                "No fue posible completar la operación. "
                                                + "Verifica los datos e inténtalo nuevamente.");

                return "redirect:/cliente/inicio";
        }

        // ==================================================
        // MANEJO DE ACCESO DENEGADO
        // ==================================================

        @ExceptionHandler(AccessDeniedException.class)
        @ResponseStatus(HttpStatus.FORBIDDEN)
        public String denegado(
                        Authentication auth,
                        Model model) {

                MenuAdvice menu = new MenuAdvice();

                model.addAttribute(
                                "esCliente",
                                menu.esCliente(auth));

                model.addAttribute(
                                "esAdministrador",
                                menu.esAdministrador(auth));

                model.addAttribute(
                                "sesionAutenticada",
                                menu.sesionAutenticada(auth));

                return "error/403";
        }

        // ==================================================
        // VISUALIZAR PROFORMA DEL CLIENTE EN PDF
        // ==================================================

        /*
         * PERMITE VISUALIZAR LA PROFORMA ORIGINAL
         * DIRECTAMENTE EN EL NAVEGADOR.
         *
         * VALIDA LA PROPIEDAD DEL DOCUMENTO.
         * UTILIZA LOS DETALLES REALES DE ORACLE.
         *
         * NO AUTORIZA LA PROFORMA.
         * NO GENERA UNA FACTURA.
         * NO MODIFICA REGISTROS.
         */

        @GetMapping(value = "/proformas/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
        @ResponseBody
        public ResponseEntity<byte[]> visualizarProformaPdf(
                        @PathVariable Long id,
                        Authentication auth) {

                try {

                        /*
                         * OBTENER CLIENTE AUTENTICADO
                         */

                        Usuario cliente = portal.actual(auth);

                        validarServiciosFinancieros();

                        validarServicioPdf();

                        validarIdentificador(
                                        id,
                                        "proforma");

                        validarIdentificador(
                                        cliente.getId(),
                                        "usuario");

                        /*
                         * VALIDAR PROPIEDAD DE PROFORMA
                         */

                        proformas.buscarProformaCliente(
                                        id,
                                        cliente.getId());

                        /*
                         * CONSULTAR DOCUMENTO ORIGINAL
                         */

                        var documento = facturacion
                                        .obtenerDocumentoProformaCliente(
                                                        id,
                                                        cliente.getId());

                        Proforma proforma = documento.proforma();

                        /*
                         * CONSULTAR INCIDENTE ASOCIADO
                         */

                        Incidente incidente = obtenerIncidenteConEtiquetas(
                                        auth,
                                        cliente.getId(),
                                        proforma.getIdIncidente());

                        /*
                         * OBTENER NOMBRE COMPLETO
                         */

                        String nombreCompleto = nombreCompletoFactura(
                                        auth,
                                        cliente);

                        /*
                         * CONSTRUIR DETALLES REALES
                         */

                        if (documento.detalles() == null || documento.detalles().stream()
                                        .noneMatch(d -> d != null && d.isActivo())) {
                                return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                                                .contentType(MediaType.TEXT_PLAIN)
                                                .cacheControl(CacheControl.noStore())
                                                .body("La proforma no contiene conceptos activos. Solicite una cotizacion corregida."
                                                                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
                        }

                        List<LineaFacturaPdf> lineas = construirLineasProformaPdf(
                                        documento.detalles());

                        /*
                         * CONSTRUIR DATOS COMPLEMENTARIOS
                         *
                         * NO SE INVENTAN DATOS FISCALES
                         * NI DATOS DE CONTACTO.
                         */

                        DatosProformaPdf datosPdf = new DatosProformaPdf(
                                        nombreCompleto,
                                        null,
                                        null,
                                        null,
                                        null,
                                        incidente.getPlacaVehiculo(),
                                        incidente.getVehiculoEtiqueta(),
                                        proforma.getIdIncidente(),
                                        null);

                        /*
                         * GENERAR DOCUMENTO PDF
                         */

                        byte[] pdf = facturaPdfService.generarProformaPdf(
                                        proforma,
                                        datosPdf,
                                        lineas);

                        /*
                         * VALIDAR DOCUMENTO GENERADO
                         */

                        if (pdf == null || pdf.length == 0) {

                                throw new IllegalStateException(
                                                "No fue posible generar "
                                                                + "la proforma PDF.");
                        }

                        /*
                         * CONSTRUIR RESPUESTA HTTP
                         */

                        HttpHeaders headers = new HttpHeaders();

                        headers.setContentType(
                                        MediaType.APPLICATION_PDF);

                        headers.setContentDisposition(
                                        ContentDisposition.inline()
                                                        .filename(
                                                                        "Proforma-"
                                                                                        + proforma.getIdProforma()
                                                                                        + ".pdf")
                                                        .build());

                        /*
                         * PROTEGER DOCUMENTOS PRIVADOS
                         */

                        headers.setCacheControl(
                                        CacheControl.noStore());

                        headers.setContentLength(
                                        pdf.length);

                        headers.set(
                                        "X-Content-Type-Options",
                                        "nosniff");

                        LOGGER.info(
                                        "PROFORMA PDF VISUALIZADA | "
                                                        + "PROFORMA: {} | CLIENTE: {}",
                                        proforma.getIdProforma(),
                                        cliente.getId());

                        return ResponseEntity.ok()
                                        .headers(headers)
                                        .body(pdf);

                } catch (AccessDeniedException ex) {

                        LOGGER.warn(
                                        "ACCESO DENEGADO A PROFORMA PDF | "
                                                        + "PROFORMA: {}",
                                        id);

                        return ResponseEntity
                                        .status(HttpStatus.FORBIDDEN)
                                        .cacheControl(CacheControl.noStore())
                                        .build();

                } catch (IllegalArgumentException ex) {

                        LOGGER.warn(
                                        "SOLICITUD PDF INVALIDA | PROFORMA: {}",
                                        id);

                        return ResponseEntity
                                        .badRequest()
                                        .cacheControl(CacheControl.noStore())
                                        .build();

                } catch (IOException
                                | IllegalStateException
                                | DataAccessException ex) {

                        LOGGER.error(
                                        "ERROR AL GENERAR PROFORMA PDF | "
                                                        + "PROFORMA: {}",
                                        id,
                                        ex);

                        return ResponseEntity
                                        .status(HttpStatus.INTERNAL_SERVER_ERROR)
                                        .cacheControl(CacheControl.noStore())
                                        .build();
                }
        }

        // ==================================================
        // CONSTRUIR LINEAS DE PROFORMA PDF
        // ==================================================

        /*
         * UTILIZA LOS SERVICIOS Y REPUESTOS
         * REGISTRADOS EN LA PROFORMA.
         *
         * NO UTILIZA PRECIOS ACTUALES
         * DEL CATALOGO DE PRODUCTOS.
         */

        private List<LineaFacturaPdf> construirLineasProformaPdf(
                        List<DetalleProforma> detalles) {

                if (detalles == null || detalles.isEmpty()) {

                        throw new IllegalStateException(
                                        "La proforma no contiene "
                                                        + "detalles registrados.");
                }

                List<LineaFacturaPdf> lineas = new ArrayList<>();

                for (DetalleProforma detalle : detalles) {

                        if (detalle == null) {

                                throw new IllegalStateException(
                                                "Existe un detalle "
                                                                + "de proforma invalido.");
                        }

                        /*
                         * MOSTRAR UNICAMENTE DETALLES ACTIVOS
                         */

                        if (!detalle.isActivo()) {

                                continue;
                        }

                        /*
                         * VALIDAR TIPO E IMPORTES
                         */

                        if (!detalle.isTipoValido()
                                        || !detalle.isImporteValido()) {

                                throw new IllegalStateException(
                                                "Existe un concepto "
                                                                + "de proforma invalido.");
                        }

                        /*
                         * VALIDAR DESCRIPCION
                         */

                        if (detalle.getDescripcion() == null
                                        || detalle.getDescripcion().isBlank()) {

                                throw new IllegalStateException(
                                                "Existe un concepto "
                                                                + "sin descripcion.");
                        }

                        String codigo;

                        /*
                         * IDENTIFICAR SERVICIO O REPUESTO
                         */

                        if (detalle.isServicio()) {

                                codigo = "SER-"
                                                + detalle.getIdConcepto();

                        } else if (detalle.isRepuesto()) {

                                codigo = String.format(
                                                "REP-%06d",
                                                detalle.getIdRepuesto());

                        } else {

                                throw new IllegalStateException(
                                                "No fue posible "
                                                                + "identificar el concepto.");
                        }

                        /*
                         * AGREGAR LINEA AL DOCUMENTO
                         */

                        lineas.add(
                                        new LineaFacturaPdf(
                                                        codigo,
                                                        detalle.getDescripcion(),
                                                        detalle.getCantidad(),
                                                        detalle.getPrecioUnitario()));
                }

                /*
                 * VALIDAR EXISTENCIA DE DETALLES ACTIVOS
                 */

                if (lineas.isEmpty()) {

                        throw new IllegalStateException(
                                        "La proforma no contiene "
                                                        + "detalles activos.");
                }

                return List.copyOf(lineas);
        }

        // ==================================================
        // PANTALLA EXCLUSIVA DE PAGO DEL CLIENTE
        // ==================================================

        /*
         * PROYECTO: RESCATE VIAL CR
         *
         * DESCRIPCION:
         * PERMITE AL CLIENTE SELECCIONAR
         * EL METODO DE PAGO DE SU FACTURA.
         *
         * EL MONTO SE CONSULTA DIRECTAMENTE
         * DESDE LA BASE DE DATOS ORACLE.
         *
         * NO SE RECIBE EL MONTO DESDE
         * EL NAVEGADOR.
         *
         * NO SE GENERA UNA NUEVA FACTURA.
         * NO SE REGISTRA UN PAGO EN ESTA CONSULTA.
         */
        /*
         * CONSULTAR CORREOS ACTIVOS DEL CLIENTE
         *
         * LOS CORREOS REGISTRADOS SE PRESENTAN
         * COMO SUGERENCIAS OPCIONALES.
         */

        private List<String> obtenerCorreosActivos(
                        Long idUsuario) {

                validarIdentificador(idUsuario, "usuario");

                return datos.correos(idUsuario)
                                .stream()
                                .filter(correo -> correo != null)
                                .filter(correo -> Long.valueOf(1L)
                                                .equals(correo.getIdEstado()))
                                .map(item -> item.getValor())
                                .filter(correo -> correo != null
                                                && !correo.isBlank())
                                .map(item -> item.trim())
                                .distinct()
                                .sorted()
                                .toList();
        }

        /*
         * PROCESAR PAGO COMPLETO SIMULADO.
         * EL CLIENTE Y EL MONTO SE VALIDAN EN EL SERVIDOR.
         * EL ENVIO SE REALIZA DESPUES DE CONFIRMAR EL PAGO.
         */
        @PostMapping("/facturas/{id}/pagar")
        public Object procesarPagoFactura(
                        @PathVariable Long id,
                        @RequestParam Long idMetodoPago,
                        @RequestParam(defaultValue = "") String correoFactura,
                        @RequestHeader(value = "X-Requested-With", required = false) String tipoSolicitud,
                        Authentication auth,
                        RedirectAttributes redirect) {

                boolean ajax = "XMLHttpRequest".equals(tipoSolicitud);
                Usuario cliente = portal.actual(auth);
                validarServiciosFinancieros();
                FacturacionIncidente factura = buscarFacturaCliente(id, cliente.getId());

                if (factura.isPagada()) {
                        if (ajax)
                                return ResponseEntity.ok(Map.of("pagoConfirmado", true, "yaPagada", true, "mensaje",
                                                "La factura ya está pagada.", "estadoCorreo", "NO_SOLICITADO",
                                                "destino", "/cliente/facturas/pagadas"));
                        redirect.addFlashAttribute("mensajeExito", "La factura ya está pagada.");
                        return "redirect:/cliente/facturas/pagadas";
                }

                if (!factura.isPendiente() || !factura.isPuedePagar()) {
                        throw new IllegalStateException("La factura no está disponible para pagar.");
                }

                if (transaccionesPago == null || !transaccionesPago.simulacionDisponible()) {
                        throw new IllegalStateException("La simulación no está disponible.");
                }

                // VALIDAR DESTINATARIO ANTES DE REGISTRAR EL PAGO.
                String correoDestino = correoFactura.trim();
                if (!correoDestino.isEmpty()) {
                        if (enviosFactura == null
                                        || !correoValidoParaFactura(correoDestino)) {
                                if (ajax)
                                        return ResponseEntity.badRequest().body(Map.of("pagoConfirmado", false,
                                                        "mensaje", "Ingresa un correo válido o continúa sin envío.",
                                                        "destino", "/cliente/facturas/" + id + "/pagar"));
                                redirect.addFlashAttribute("mensajeError",
                                                "Ingresa un correo válido o continúa sin envío.");
                                return "redirect:/cliente/facturas/" + id + "/pagar";
                        }
                }

                // ORACLE CALCULA EL SALDO Y REGISTRA EL PAGO EN UNA SOLA TRANSACCION.
                Long idTransaccion;
                try {
                        idTransaccion = transaccionesPago.procesarPagoSimuladoCompleto(
                                        id, idMetodoPago, cliente.getId());
                } catch (DataAccessException | IllegalStateException | IllegalArgumentException ex) {
                        LOGGER.error("NO SE CONFIRMO EL PAGO | FACTURA: {}", id, ex);
                        if (ajax)
                                return ResponseEntity.status(409).body(Map.of("pagoConfirmado", false, "mensaje",
                                                "No se pudo confirmar el pago. Revisa el estado de la factura.",
                                                "destino", "/cliente/facturas/pagadas"));
                        redirect.addFlashAttribute("mensajeError",
                                        "No se pudo confirmar el pago. Revisa el estado de la factura.");
                        return "redirect:/cliente/facturas/" + id + "/pagar";
                }

                String mensaje = "Pago simulado completo confirmado. Puedes consultar tu factura PDF.";

                String estadoCorreo = "NO_SOLICITADO";

                // EL PAGO YA FUE CONFIRMADO. NO REVERTIRLO SI FALLA EL CORREO.
                if (!correoDestino.isEmpty()) {
                        estadoCorreo = "NO_CONFIRMADO";
                        try {
                                IncidenteService.DocumentoFactura documento = facturacion
                                                .obtenerDocumentoFacturaCliente(id, cliente.getId());
                                FacturacionIncidente pagada = documento.factura();
                                if (!id.equals(pagada.getIdFactura()) || !pagada.isPagada()) {
                                        throw new IllegalStateException("Documento de factura no confirmado.");
                                }
                                Incidente incidente = obtenerIncidenteConEtiquetas(
                                                auth, cliente.getId(), pagada.getIdIncidente());
                                DatosFacturaPdf datosPdf = new DatosFacturaPdf(
                                                nombreCompletoFactura(auth, cliente),
                                                null, null, null, null,
                                                incidente.getPlacaVehiculo(),
                                                incidente.getVehiculoEtiqueta(),
                                                pagada.getIdIncidente(), pagada.getIdProforma(),
                                                null, null,
                                                "PAGO SIMULADO ACADEMICO - SIN COBRO BANCARIO REAL",
                                                pagada.getTotalPagado());

                                EnvioFacturaService.ResultadoEnvio resultado = enviosFactura.enviarFactura(
                                                idTransaccion, id, correoDestino, datosPdf,
                                                construirLineasFacturaPdf(documento.detalles()));
                                if (resultado.exitoso()) {
                                        estadoCorreo = "ENVIADO";
                                        mensaje += " La factura fue enviada al correo seleccionado.";
                                } else {
                                        mensaje += " No se pudo confirmar el envío del correo.";
                                }
                        } catch (Exception ex) {

                                LOGGER.error(
                                                "ERROR AL ENVIAR FACTURA PDF | FACTURA: {}",
                                                id,
                                                ex);

                                mensaje += " No se pudo confirmar el envío del correo.";
                        }
                }

                if (ajax)
                        return ResponseEntity.ok(Map.of("pagoConfirmado", true, "yaPagada", false, "mensaje",
                                        "Tu pago simulado se realizó correctamente. Puedes consultar tu factura PDF.",
                                        "estadoCorreo", estadoCorreo, "correoDestino", correoDestino, "destino",
                                        "/cliente/facturas/pagadas"));
                redirect.addFlashAttribute("mensajeExito", mensaje);
                return "redirect:/cliente/facturas/pagadas";
        }

        // VALIDAR UNA SOLA DIRECCION DE CORREO, SIN EXIGIR REGISTRO PREVIO.
        private boolean correoValidoParaFactura(String correo) {
                if (correo.length() > 254 || correo.chars().anyMatch(ch -> Character.isWhitespace(ch)
                                || Character.isISOControl(ch)) || correo.contains(",") || correo.contains(";")) {
                        return false;
                }
                try {
                        jakarta.mail.internet.InternetAddress direccion = new jakarta.mail.internet.InternetAddress(
                                        correo, true);
                        direccion.validate();
                        return direccion.getPersonal() == null && correo.equals(direccion.getAddress())
                                        && correo.matches("[^@]+@[^@]+[.][^@.]+");
                } catch (jakarta.mail.internet.AddressException ex) {
                        return false;
                }
        }

        @GetMapping("/facturas/{id}/pagar")
        public String pagarFactura(
                        @PathVariable Long id,
                        Authentication auth,
                        Model model,
                        RedirectAttributes redirect) {

                /*
                 * OBTENER CLIENTE AUTENTICADO
                 */

                Usuario cliente = portal.actual(auth);

                /*
                 * VALIDAR SERVICIOS FINANCIEROS
                 */

                validarServiciosFinancieros();

                /*
                 * VALIDAR IDENTIFICADORES
                 */

                validarIdentificador(
                                id,
                                "factura");

                validarIdentificador(
                                cliente.getId(),
                                "usuario");

                /*
                 * CONSULTAR FACTURA PROPIA
                 *
                 * NO PERMITE CONSULTAR FACTURAS
                 * DE OTROS CLIENTES.
                 */

                FacturacionIncidente factura = buscarFacturaCliente(
                                id,
                                cliente.getId());

                /*
                 * VALIDAR FACTURA ANULADA
                 */

                if (factura.isAnulada()) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "No es posible pagar una factura anulada.");

                        return "redirect:/cliente/inicio#mis-facturas";
                }

                /*
                 * VALIDAR FACTURA PAGADA
                 */

                if (factura.isPagada()) {

                        redirect.addFlashAttribute(
                                        "mensajeExito",
                                        "Esta factura ya se encuentra pagada.");

                        return "redirect:/cliente/inicio#mis-facturas";
                }

                /*
                 * OBTENER IMPORTES REALES
                 * REGISTRADOS EN ORACLE
                 */

                BigDecimal totalFactura = importeSeguro(
                                factura.getTotalFactura());

                BigDecimal totalPagado = importeSeguro(
                                factura.getTotalPagado());

                BigDecimal montoPagar = importeSeguro(
                                factura.getSaldoPendiente());

                /*
                 * VALIDAR ESTADO Y SALDO
                 */

                if (!factura.isPuedePagar()
                                || !factura.isPendiente()
                                || montoPagar.signum() <= 0) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "La factura no se encuentra disponible para pagar.");

                        return "redirect:/cliente/inicio#mis-facturas";
                }

                /*
                 * VALIDAR CONSISTENCIA DE IMPORTES
                 */

                if (totalFactura.signum() <= 0
                                || totalPagado.signum() < 0
                                || montoPagar.compareTo(totalFactura) > 0
                                || totalFactura.subtract(totalPagado)
                                                .compareTo(montoPagar) != 0) {

                        throw new IllegalStateException(
                                        "Los importes de la factura no son consistentes.");
                }

                /*
                 * DATOS DEL CLIENTE
                 */

                model.addAttribute(
                                "cliente",
                                cliente);

                model.addAttribute(
                                "nombreVisible",
                                nombreVisible(auth, cliente));

                model.addAttribute(
                                "nombreCompleto",
                                nombreCompletoFactura(auth, cliente));

                model.addAttribute(
                                "seccionActiva",
                                "facturas");

                /*
                 * DATOS DE LA FACTURA
                 */
                model.addAttribute(
                                "factura",
                                factura);

                model.addAttribute(
                                "idFactura",
                                factura.getIdFactura());

                model.addAttribute(
                                "totalFactura",
                                totalFactura);

                model.addAttribute(
                                "totalPagado",
                                totalPagado);

                model.addAttribute(
                                "saldoPendiente",
                                montoPagar);

                model.addAttribute(
                                "montoPagar",
                                montoPagar);

                model.addAttribute(
                                "moneda",
                                "CRC");

                model.addAttribute(
                                "puedePagar",
                                true);

                /*
                 * METODOS PRESENTADOS EN LA INTERFAZ.
                 *
                 * LOS IDENTIFICADORES REALES DE ORACLE
                 * SE INTEGRARAN MEDIANTE PAGO SERVICE.
                 */

                List<MetodoPago> metodosPago = List.of();
                if (pagos != null) {
                        try {
                                metodosPago = pagos.listarMetodosActivos();
                        } catch (RuntimeException ex) {
                                LOGGER.warn("NO SE PUDIERON CONSULTAR LOS METODOS DE PAGO", ex);
                        }
                }
                model.addAttribute("metodosPago", metodosPago);
                model.addAttribute("filtroFacturas", "pendientes");
                model.addAttribute("incidente", obtenerIncidenteConEtiquetas(
                                auth, cliente.getId(), factura.getIdIncidente()));

                /* CONSULTAR CORREOS ACTIVOS DEL CLIENTE */
                List<String> correosActivos = List.of();

                try {
                        correosActivos = obtenerCorreosActivos(cliente.getId());
                } catch (RuntimeException ex) {
                        LOGGER.warn(
                                        "NO SE PUDIERON CONSULTAR LOS CORREOS DEL CLIENTE: {}",
                                        cliente.getId(), ex);
                }

                String correoFactura = "";

                model.addAttribute("correosActivos", correosActivos);
                model.addAttribute("correoFactura", correoFactura);
                model.addAttribute("envioFacturaDisponible",
                                enviosFactura != null);
                model.addAttribute("modoSimulacion", true);
                model.addAttribute("procesamientoDisponible",
                                transaccionesPago != null
                                                && transaccionesPago.simulacionDisponible()
                                                && !metodosPago.isEmpty());

                /*
                 * RUTAS DE NAVEGACION
                 */

                model.addAttribute(
                                "urlFacturaPdf",
                                "/cliente/facturas/"
                                                + factura.getIdFactura()
                                                + "/pdf");

                model.addAttribute(
                                "urlVolver",
                                "/cliente/inicio#mis-facturas");

                /*
                 * REGISTRAR CONSULTA
                 */

                LOGGER.info(
                                "PANTALLA DE PAGO | "
                                                + "FACTURA: {} | "
                                                + "CLIENTE: {} | "
                                                + "MONTO: {}",
                                factura.getIdFactura(),
                                cliente.getId(),
                                montoPagar);

                /*
                 * MOSTRAR UNICAMENTE
                 * LA PANTALLA DE PAGO.
                 */

                return "cliente/pago";
        }

}
