package com.rescatevial.controller;

import java.math.BigDecimal;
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
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rescatevial.domain.DatoContacto;
import com.rescatevial.domain.FacturacionIncidente;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Proforma;
import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.domain.VehiculoIncidenteForm;

import com.rescatevial.service.DatoContactoService;
import com.rescatevial.service.EvidenciaService;
import com.rescatevial.service.FacturacionIncidenteService;
import com.rescatevial.service.IncidenteService;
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

        private final PortalClienteService portal;

        private final UsuarioService usuarios;

        private final DatoContactoService datos;

        private final VehiculoService vehiculos;

        private final IncidenteService incidentes;

        private final EvidenciaService evidencias;

        private final ProformaService proformas;

        private final FacturacionIncidenteService facturacion;

        /*
         * CONSTRUCTOR PRINCIPAL
         *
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
                        FacturacionIncidenteService facturacion) {

                this.portal = portal;
                this.usuarios = usuarios;
                this.datos = datos;
                this.vehiculos = vehiculos;
                this.incidentes = incidentes;
                this.evidencias = evidencias;
                this.proformas = proformas;
                this.facturacion = facturacion;
        }

        /*
         * CONSTRUCTOR DE COMPATIBILIDAD
         *
         * CONSERVA LAS PRUEBAS EXISTENTES
         * QUE UTILIZAN SEIS SERVICIOS.
         *
         * SPRING BOOT UTILIZA EL
         * CONSTRUCTOR PRINCIPAL.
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

                model.addAttribute(
                                "cliente",
                                cliente);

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

                var listaVehiculos = vehiculos.listarPorCliente(
                                idUsuario);

                model.addAttribute(
                                "vehiculos",
                                listaVehiculos);

                registrarTiempo(
                                "VEHICULOS DEL CLIENTE",
                                inicioConsulta);

                /*
                 * CONSULTAR INCIDENTES PROPIOS
                 *
                 * EL SERVICIO FINANCIERO VERIFICA
                 * LA PERTENENCIA DE LOS INCIDENTES EN ORACLE.
                 */

                inicioConsulta = System.nanoTime();

                List<Incidente> listaIncidentes = incidentes.listarPorCliente(
                                idUsuario);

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

                /*
                 * REGISTRAR TIEMPO TOTAL
                 * DE PREPARACION DEL PORTAL.
                 */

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
         * CONSULTAR PROFORMAS Y FACTURAS
         *
         * EL IDENTIFICADOR DEL CLIENTE
         * PROVIENE DE LA SESION AUTENTICADA.
         *
         * NO SE RECIBE DESDE EL NAVEGADOR.
         *
         * SE UTILIZA LA CONSULTA AGRUPADA POR CLIENTE.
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

                if (proformas != null
                                && facturacion != null) {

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
                                                proformas.listarPorUsuario(
                                                                idUsuario));

                                registrarTiempo(
                                                "PROFORMAS DEL CLIENTE",
                                                inicioProformas);

                                /*
                                 * CLASIFICAR PROFORMAS
                                 */

                                for (Proforma proforma : listaProformas) {

                                        if (proforma.isPendiente()) {

                                                proformasPendientes.add(
                                                                proforma);
                                        }

                                        if (proforma.isFacturada()) {

                                                proformasFacturadas.add(
                                                                proforma);
                                        }
                                }

                                // CONSULTAR FACTURAS AGRUPADAS DEL CLIENTE
                                long inicioFacturas = System.nanoTime();

                                Set<Long> idsFacturasRegistradas = new HashSet<>();

                                List<FacturacionIncidente> facturasCliente = facturacion
                                                .listarFacturasPorCliente(idUsuario);

                                for (FacturacionIncidente factura : facturasCliente) {
                                        if (factura != null
                                                        && factura.getIdFactura() != null
                                                        && idsFacturasRegistradas.add(factura.getIdFactura())) {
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

                                                facturasPendientes.add(
                                                                factura);
                                        }

                                        if (factura.isPagada()) {

                                                facturasPagadas.add(
                                                                factura);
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

        /*
         * CONVERTIR EL TIEMPO TRANSCURRIDO
         * DE NANOSEGUNDOS A MILISEGUNDOS.
         */

        private long tiempoTranscurrido(
                        long inicio) {

                return (System.nanoTime() - inicio)
                                / 1_000_000L;
        }

        /*
         * REGISTRAR TIEMPO DE CONSULTA
         * EN LA CONSOLA DE SPRING BOOT.
         */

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

                if (proformas == null
                                || facturacion == null) {

                        throw new IllegalStateException(
                                        "Los servicios financieros "
                                                        + "no se encuentran disponibles.");
                }
        }

        // ==================================================
        // NAVEGACION FINANCIERA
        // ==================================================

        @GetMapping("/proformas")
        public String misProformas(
                        Authentication auth) {

                portal.actual(auth);

                return "redirect:/cliente/inicio#mis-proformas";
        }

        @GetMapping("/facturas")
        public String misFacturas(
                        Authentication auth) {

                portal.actual(auth);

                return "redirect:/cliente/inicio#mis-facturas";
        }

        @GetMapping("/pagos")
        public String misPagos(
                        Authentication auth) {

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
        public String detalleProforma(
                        @PathVariable Long id,
                        Authentication auth,
                        Model model) {

                Usuario cliente = portal.actual(auth);

                validarServiciosFinancieros();

                validarIdentificador(
                                id,
                                "proforma");

                /*
                 * CONSULTAR Y VALIDAR PROPIETARIO
                 */

                Proforma proforma = proformas.buscarProformaCliente(
                                id,
                                cliente.getId());

                /*
                 * CONSULTAR INCIDENTE ASOCIADO
                 */

                Incidente incidente = obtenerIncidenteConEtiquetas(
                                auth,
                                cliente.getId(),
                                proforma.getIdIncidente());

                model.addAttribute(
                                "cliente",
                                cliente);

                model.addAttribute(
                                "nombreVisible",
                                nombreVisible(auth, cliente));

                model.addAttribute(
                                "seccionActiva",
                                "proformas");

                model.addAttribute(
                                "proforma",
                                proforma);

                model.addAttribute(
                                "incidente",
                                incidente);

                /*
                 * MOSTRAR UNICAMENTE DETALLES ACTIVOS
                 */

                var detalles = proforma.getDetalles() == null
                                ? List.of()
                                : proforma.getDetalles()
                                                .stream()
                                                .filter(detalle -> detalle.isActivo())
                                                .toList();

                model.addAttribute(
                                "detalles",
                                detalles);

                model.addAttribute(
                                "puedeAutorizar",
                                proforma.isPendiente()
                                                && !detalles.isEmpty());

                model.addAttribute(
                                "totalProforma",
                                importeSeguro(
                                                proforma.getTotalEstimado()));

                return "cliente/proforma";
        }

        // ==================================================
        // AUTORIZAR O RECHAZAR PROFORMA
        // ==================================================

        /*
         * REGISTRA LA DECISION DEL CLIENTE.
         *
         * SI LA PROFORMA ES APROBADA,
         * PROFORMA SERVICE GENERA
         * AUTOMATICAMENTE LA FACTURA
         * MEDIANTE EL PAQUETE DE ORACLE.
         */

        @PostMapping("/proformas/{id}/autorizar")
        public String autorizarProforma(
                        @PathVariable Long id,
                        Authentication auth,
                        @RequestParam String decision,
                        @RequestParam(defaultValue = "") String observaciones,
                        RedirectAttributes redirect) {

                Usuario cliente = portal.actual(auth);

                validarServiciosFinancieros();

                validarIdentificador(
                                id,
                                "proforma");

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
                 *
                 * EL SERVICIO REALIZA LA OPERACION
                 * DENTRO DE UNA TRANSACCION.
                 */

                Proforma resultado = proformas.autorizarProforma(
                                id,
                                cliente.getId(),
                                decisionNormalizada,
                                limpiarTexto(observaciones));

                /*
                 * VERIFICAR FACTURACION
                 */

                if ("APROBADA".equals(decisionNormalizada)) {

                        if (!resultado.isFacturada()) {

                                throw new IllegalStateException(
                                                "No fue posible confirmar "
                                                                + "la generación de la factura.");
                        }

                        LOGGER.info(
                                        "PROFORMA FACTURADA | "
                                                        + "PROFORMA: {} | CLIENTE: {}",
                                        id,
                                        cliente.getId());

                        redirect.addFlashAttribute(
                                        "mensajeExito",
                                        "Proforma aprobada correctamente. "
                                                        + "Tu factura fue generada "
                                                        + "y está disponible para pagar.");

                        return "redirect:/cliente/inicio#mis-facturas";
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

                return "redirect:/cliente/inicio#mis-proformas";
        }

        // ==================================================
        // CONSULTAR DETALLE DE FACTURA
        // ==================================================

        @GetMapping("/facturas/{id}")
        public String detalleFactura(
                        @PathVariable Long id,
                        Authentication auth,
                        Model model) {

                Usuario cliente = portal.actual(auth);

                validarServiciosFinancieros();

                /*
                 * CONSULTAR FACTURA PROPIA
                 */

                FacturacionIncidente factura = buscarFacturaCliente(
                                id,
                                cliente.getId());

                Incidente incidente = obtenerIncidenteConEtiquetas(
                                auth,
                                cliente.getId(),
                                factura.getIdIncidente());

                model.addAttribute(
                                "cliente",
                                cliente);

                model.addAttribute(
                                "nombreVisible",
                                nombreVisible(auth, cliente));

                model.addAttribute(
                                "seccionActiva",
                                "facturas");

                model.addAttribute(
                                "factura",
                                factura);

                model.addAttribute(
                                "incidente",
                                incidente);

                model.addAttribute(
                                "totalFactura",
                                importeSeguro(
                                                factura.getTotalFactura()));

                model.addAttribute(
                                "totalPagado",
                                importeSeguro(
                                                factura.getTotalPagado()));

                model.addAttribute(
                                "saldoPendiente",
                                importeSeguro(
                                                factura.getSaldoPendiente()));

                model.addAttribute(
                                "puedePagar",
                                factura.isPuedePagar());

                /*
                 * CONSULTAR PROFORMA ASOCIADA
                 */

                if (factura.getIdProforma() != null
                                && factura.getIdProforma() > 0) {

                        Proforma proforma = proformas.buscarProformaCliente(
                                        factura.getIdProforma(),
                                        cliente.getId());

                        model.addAttribute(
                                        "proforma",
                                        proforma);

                        model.addAttribute(
                                        "detalles",
                                        proforma.getDetalles() == null
                                                        ? List.of()
                                                        : proforma.getDetalles()
                                                                        .stream()
                                                                        .filter(detalle -> detalle.isActivo())
                                                                        .toList());

                } else {

                        model.addAttribute(
                                        "detalles",
                                        List.of());
                }

                return "cliente/factura";
        }

        // ==================================================
        // BUSCAR FACTURA DEL CLIENTE
        // ==================================================

        /*
         * VERIFICA QUE LA FACTURA
         * PERTENEZCA A UNO DE LOS
         * INCIDENTES DEL USUARIO.
         *
         * UTILIZA LA CONSULTA AGRUPADA POR CLIENTE.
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

                for (FacturacionIncidente factura : facturacion.listarFacturasPorCliente(idUsuario)) {
                        if (factura != null && idFactura.equals(factura.getIdFactura())) {
                                return factura;
                        }
                }

                throw new AccessDeniedException(
                                "No tiene permiso para "
                                                + "consultar esta factura.");
        }

        // ==================================================
        // CONSULTAR INCIDENTE PROPIO CON ETIQUETAS
        // ==================================================

        /*
         * COMPLETAR LAS ETIQUETAS DEL TIPO Y ESTADO
         * PARA PROFORMAS Y FACTURAS, SIN OMITIR
         * LA VALIDACION DE PROPIEDAD DEL INCIDENTE.
         */
        private Incidente obtenerIncidenteConEtiquetas(
                        Authentication auth,
                        Long idUsuario,
                        Long idIncidente) {

                validarIdentificador(idUsuario, "usuario");
                validarIdentificador(idIncidente, "incidente");

                Incidente incidente = portal.incidentePropio(auth, idIncidente);

                boolean faltaTipo = incidente.getTipoEtiqueta() == null
                                || incidente.getTipoEtiqueta().isBlank();
                boolean faltaEstado = incidente.getEstadoEtiqueta() == null
                                || incidente.getEstadoEtiqueta().isBlank();

                if (!faltaTipo && !faltaEstado) {
                        return incidente;
                }

                List<Incidente> listaIncidentes = incidentes.listarPorCliente(idUsuario);

                if (listaIncidentes != null) {
                        for (Incidente registro : listaIncidentes) {
                                if (registro == null
                                                || !idIncidente.equals(registro.getId())
                                                || !idUsuario.equals(registro.getIdUsuario())) {
                                        continue;
                                }

                                if (faltaTipo && registro.getTipoEtiqueta() != null
                                                && !registro.getTipoEtiqueta().isBlank()) {
                                        incidente.setTipoEtiqueta(registro.getTipoEtiqueta());
                                }

                                if (faltaEstado && registro.getEstadoEtiqueta() != null
                                                && !registro.getEstadoEtiqueta().isBlank()) {
                                        incidente.setEstadoEtiqueta(registro.getEstadoEtiqueta());
                                }
                                break;
                        }
                }

                LOGGER.info(
                                "DETALLE INCIDENTE | ID: {} | TIPO: {} | ESTADO: {}",
                                idIncidente,
                                incidente.getTipoEtiqueta(),
                                incidente.getEstadoEtiqueta());

                return incidente;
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
                                datos.correos(
                                                cliente.getId()));

                model.addAttribute(
                                "telefonos",
                                datos.telefonos(
                                                cliente.getId()));

                model.addAttribute(
                                "direcciones",
                                datos.direcciones(
                                                cliente.getId()));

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

                return Map.of(
                                "duplicada",
                                vehiculos.placaRegistrada(
                                                placa,
                                                null));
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
                                .filter(marca -> activo.equals(
                                                marca.getEstadoId()))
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
                                .filter(modelo -> idMarca.equals(
                                                modelo.getPadreId())
                                                && activo.equals(
                                                                modelo.getEstadoId()))
                                .toList();
        }

        // ==================================================
        // CATALOGO DE AÑOS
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

                return vehiculos.anios()
                                .stream()
                                .filter(anio -> idModelo.equals(
                                                anio.getPadreId())
                                                && activo.equals(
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

        private String formularioVehiculo(
                        Model model) {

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

                if (detalles == null
                                || detalles.isBlank()) {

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
                                                .equals(
                                                                vehiculo.getIdEstado())) {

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

                if (placa == null
                                || placa.isBlank()) {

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

                if (texto == null
                                || texto.isBlank()) {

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
}