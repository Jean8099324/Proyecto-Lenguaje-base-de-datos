
package com.rescatevial.controller;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import com.rescatevial.domain.DatoContacto;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.domain.VehiculoIncidenteForm;
import com.rescatevial.service.ContactoService;
import com.rescatevial.service.DatoContactoService;
import com.rescatevial.service.EstadoService;
import com.rescatevial.service.EvidenciaService;
import com.rescatevial.service.FacturacionIncidenteService;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.ServicioIncidenteService;
import com.rescatevial.service.UsuarioService;

import jakarta.validation.Valid;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: CONTROLADOR PARA ADMINISTRAR
 * LOS INCIDENTES, CLIENTES, VEHICULOS,
 * EVIDENCIAS, SERVICIOS Y FACTURACION.
 *
 * OPTIMIZACION: CARGA INDEPENDIENTE DE LAS
 * SECCIONES DEL DETALLE DEL INCIDENTE.
 *
 * INTEGRACION: REGISTRO DE SERVICIOS Y
 * GENERACION DE PROFORMAS DESDE LA APLICACION.
 */

@Controller
@RequestMapping("/incidentes")
public class IncidenteController {

        private static final long ESTADO_REPORTADO_ID = 3L;

        private static final long CUOTA_FREE_BYTES = 2L * 1024 * 1024 * 1024;

        private final IncidenteService incidenteService;
        private final EstadoService estadoService;
        private final UsuarioService usuarioService;
        private final ContactoService contactoService;
        private final DatoContactoService datoContactoService;
        private final EvidenciaService evidenciaService;

        // SERVICIOS PARA LA FACTURACION

        private final ServicioIncidenteService servicioIncidenteService;
        private final FacturacionIncidenteService facturacionIncidenteService;

        // HISTORIAL DE EVENTOS DEL INCIDENTE (MODULO DE INSPECCIONES)

        private final com.rescatevial.service.HistorialIncidente historialIncidente;

        // INYECCION DE DEPENDENCIAS

        public IncidenteController(
                        IncidenteService incidenteService,
                        EstadoService estadoService,
                        UsuarioService usuarioService,
                        ContactoService contactoService,
                        DatoContactoService datoContactoService,
                        EvidenciaService evidenciaService,
                        ServicioIncidenteService servicioIncidenteService,
                        FacturacionIncidenteService facturacionIncidenteService) {

                this(incidenteService, estadoService, usuarioService, contactoService,
                                datoContactoService, evidenciaService, servicioIncidenteService,
                                facturacionIncidenteService, null);
        }

        @org.springframework.beans.factory.annotation.Autowired
        public IncidenteController(
                        IncidenteService incidenteService,
                        EstadoService estadoService,
                        UsuarioService usuarioService,
                        ContactoService contactoService,
                        DatoContactoService datoContactoService,
                        EvidenciaService evidenciaService,
                        ServicioIncidenteService servicioIncidenteService,
                        FacturacionIncidenteService facturacionIncidenteService,
                        com.rescatevial.service.HistorialIncidente historialIncidente) {

                this.incidenteService = incidenteService;
                this.estadoService = estadoService;
                this.usuarioService = usuarioService;
                this.contactoService = contactoService;
                this.datoContactoService = datoContactoService;
                this.evidenciaService = evidenciaService;
                this.servicioIncidenteService = servicioIncidenteService;
                this.facturacionIncidenteService = facturacionIncidenteService;
                this.historialIncidente = historialIncidente;
        }

        // ------------------------------------------ LISTADO

        // CONSULTAR EL LISTADO DE INCIDENTES

        @GetMapping("/listado")
        public String listado(
                        @RequestParam(defaultValue = "false") boolean nuevo,
                        @RequestParam(defaultValue = "1") int pagina,
                        Model model) {

                var resultado = incidenteService.listarPagina(pagina, 10);

                model.addAttribute("incidentes", resultado.incidentes());
                model.addAttribute("totalIncidentes", resultado.total());
                model.addAttribute("paginaActual", resultado.pagina());
                model.addAttribute("totalPaginas", resultado.totalPaginas());

                catalogosVacios(model);

                if (!model.containsAttribute("incidenteForm")) {

                        var ahora = ZonedDateTime.now(
                                        ZoneId.of("America/Costa_Rica"));

                        var formulario = new Incidente();

                        formulario.setFechaReporte(
                                        ahora.toLocalDate());

                        formulario.setHoraReporte(
                                        ahora.format(
                                                        DateTimeFormatter.ofPattern("HH:mm")));

                        formulario.setIdEstado(ESTADO_REPORTADO_ID);

                        model.addAttribute(
                                        "incidenteForm",
                                        formulario);
                }

                if (nuevo) {

                        model.addAttribute("modalAbierto", true);
                }

                return "incidentes/listado";
        }

        // ------------------------------------------ EVIDENCIAS

        // CONSULTAR LAS EVIDENCIAS DE LOS INCIDENTES

        @GetMapping("/evidencias")
        public String evidencias(Model model) {

                var grupos = incidenteService.listar()
                                .stream()
                                .map(incidente -> Map.entry(
                                                incidente,
                                                evidenciaService.listar(
                                                                incidente.getId())))
                                .filter(grupo -> !grupo.getValue().isEmpty())
                                .toList();

                model.addAttribute(
                                "gruposEvidencias",
                                grupos);

                model.addAttribute(
                                "totalEvidencias",
                                grupos.stream()
                                                .mapToInt(grupo -> grupo.getValue().size())
                                                .sum());

                agregarUsoBucket(model);

                return "incidentes/evidencias";
        }

        // ------------------------------------------ MODIFICAR

        // CONSULTAR EL FORMULARIO DE MODIFICACION

        @GetMapping("/modificar/{id}")
        public String modificar(
                        @PathVariable Long id,
                        @RequestParam(required = false) Long clienteId,
                        Model model,
                        RedirectAttributes redirect) {

                Incidente incidente = model.containsAttribute("incidenteForm")

                                ? (Incidente) model.getAttribute("incidenteForm")

                                : incidenteService.buscar(id)
                                                .orElse(null);

                if (incidente == null) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "No se encontró el incidente indicado.");

                        return "redirect:/incidentes/listado";
                }

                if (!model.containsAttribute("incidenteForm")
                                && clienteId != null) {

                        incidente.setIdCliente(clienteId);
                }

                if (!model.containsAttribute("incidenteForm")) {

                        incidenteService
                                        .vehiculoDetalle(incidente.getIdVehiculo())
                                        .ifPresent(vehiculo -> {

                                                incidente.setPlacaVehiculo(
                                                                vehiculo.getPlaca());
                                        });

                        if (incidente.getIdCliente() != null) {

                                usuarioService
                                                .getUsuarioPorId(incidente.getIdCliente())
                                                .ifPresent(cliente -> {

                                                        incidente.setUsernameCliente(
                                                                        cliente.usernameParaMostrar());

                                                        incidente.setNombreCliente(
                                                                        cliente.getNombre());

                                                        incidente.setPrimerApellidoCliente(
                                                                        cliente.getPrimerApellido());

                                                        incidente.setSegundoApellidoCliente(
                                                                        cliente.getSegundoApellido());
                                                });

                                datoContactoService
                                                .direcciones(incidente.getIdCliente())
                                                .stream()
                                                .filter(direccion -> "ACTIVO".equalsIgnoreCase(
                                                                direccion.getNombreEstado()))
                                                .findFirst()
                                                .ifPresent(direccion -> {

                                                        incidente.setIdProvinciaCliente(
                                                                        direccion.getIdProvincia());

                                                        incidente.setIdCantonCliente(
                                                                        direccion.getIdCanton());

                                                        incidente.setIdDistritoCliente(
                                                                        direccion.getIdDistrito());

                                                        incidente.setIdProvinciaClienteOriginal(
                                                                        direccion.getIdProvincia());

                                                        incidente.setIdCantonClienteOriginal(
                                                                        direccion.getIdCanton());

                                                        incidente.setIdDistritoClienteOriginal(
                                                                        direccion.getIdDistrito());

                                                        incidente.setOtrasSenasCliente(
                                                                        direccion.getOtrasSenas());
                                                });
                        }

                        incidenteService.contactos(id)
                                        .stream()
                                        .findFirst()
                                        .ifPresent(contacto -> {

                                                incidente.setIdContactoIncidente(
                                                                contacto.getId());

                                                incidente.setNombreContactoIncidente(
                                                                contacto.getNombre());

                                                incidente.setPrimerApellidoContactoIncidente(
                                                                contacto.getPrimerApellido());

                                                incidente.setSegundoApellidoContactoIncidente(
                                                                contacto.getSegundoApellido());

                                                incidente.setTelefonoContactoIncidente(
                                                                contacto.getTelefono());
                                        });
                }

                model.addAttribute(
                                "incidenteForm",
                                incidente);

                model.addAttribute(
                                "vehiculoForm",

                                model.containsAttribute("vehiculoForm")

                                                ? model.getAttribute("vehiculoForm")

                                                : incidenteService
                                                                .vehiculoParaEdicion(id)
                                                                .orElse(null));

                Long clienteSeleccionadoId = incidente.getIdCliente();

                model.addAttribute(
                                "correosCliente",

                                clienteSeleccionadoId == null

                                                ? List.<DatoContacto>of()

                                                : datoContactoService
                                                                .correos(clienteSeleccionadoId)
                                                                .stream()
                                                                .filter(dato -> "ACTIVO".equalsIgnoreCase(
                                                                                dato.getNombreEstado()))
                                                                .toList());

                model.addAttribute(
                                "telefonosCliente",

                                clienteSeleccionadoId == null

                                                ? List.<DatoContacto>of()

                                                : datoContactoService
                                                                .telefonos(clienteSeleccionadoId)
                                                                .stream()
                                                                .filter(dato -> "ACTIVO".equalsIgnoreCase(
                                                                                dato.getNombreEstado()))
                                                                .toList());

                model.addAttribute(
                                "clientes",

                                usuarioService.getUsuarios(true)
                                                .stream()
                                                .filter(cliente -> "CLIENTE".equalsIgnoreCase(
                                                                cliente.getTipoUsuarioNombre()))
                                                .toList());

                catalogos(model, id);

                return "incidentes/modifica";
        }

        // ------------------------------------------ DETALLE DEL INCIDENTE

        // MANTENER COMPATIBILIDAD CON LAS PRUEBAS UNITARIAS

        public String detalle(
                        Long id,
                        Model model,
                        RedirectAttributes redirect) {

                return detalle(
                                id,
                                "general",
                                model,
                                redirect);
        }

        // CONSULTAR EL DETALLE DEL INCIDENTE POR SECCION

        @GetMapping("/detalle/{id}")
        public String detalle(
                        @PathVariable Long id,
                        @RequestParam(defaultValue = "general") String seccion,
                        Model model,
                        RedirectAttributes redirect) {

                long tiempoInicio = System.nanoTime();

                // VALIDAR LA SECCION SOLICITADA

                seccion = validarSeccionDetalle(seccion);

                // CONSULTAR EL INCIDENTE

                Incidente incidente = incidenteService
                                .buscarDetalle(id)
                                .orElse(null);

                if (incidente == null) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "No se encontró el incidente indicado.");

                        return "redirect:/incidentes/listado";
                }

                // INFORMACION COMUN DEL INCIDENTE

                model.addAttribute(
                                "incidente",
                                incidente);

                model.addAttribute(
                                "seccionActiva",
                                seccion);

                model.addAttribute(
                                "tieneClienteAsociado",
                                incidente.getIdUsuario() != null
                                                && incidente.getIdUsuario() > 0);

                // INICIALIZAR LOS ATRIBUTOS DEL MODELO

                inicializarDetalleIncidente(model);

                // CARGAR UNICAMENTE LA SECCION SOLICITADA

                switch (seccion) {

                        case "general" ->
                                cargarInformacionGeneral(
                                                id,
                                                incidente,
                                                model);

                        case "servicios" ->
                                cargarServiciosIncidente(
                                                id,
                                                model);

                        case "taller" ->
                                cargarReparacionesIncidente(
                                                id,
                                                incidente,
                                                model);

                        case "proformas" ->
                                cargarProformasIncidente(
                                                id,
                                                model);

                        case "facturacion" ->
                                cargarFacturacionIncidente(
                                                id,
                                                model);

                        case "evidencias" ->
                                cargarEvidenciasIncidente(
                                                id,
                                                model);

                        case "historial" ->
                                cargarHistorialIncidente(
                                                id,
                                                model);

                        default ->
                                cargarInformacionGeneral(
                                                id,
                                                incidente,
                                                model);
                }

                // MEDIR EL TIEMPO DE EJECUCION DEL CONTROLADOR

                long tiempoTotal = (System.nanoTime() - tiempoInicio) / 1_000_000;

                System.out.println(
                                "DETALLE INCIDENTE | ID: "
                                                + id
                                                + " | SECCION: "
                                                + seccion
                                                + " | TIEMPO: "
                                                + tiempoTotal
                                                + " MS");

                return "incidentes/detalle";
        }

        // ------------------------------------------ VALIDAR SECCION

        // VALIDAR LAS SECCIONES DISPONIBLES

        private String validarSeccionDetalle(String seccion) {

                if (seccion == null || seccion.isBlank()) {

                        return "general";
                }

                String valor = seccion
                                .trim()
                                .toLowerCase(Locale.ROOT);

                return switch (valor) {

                        case "general",
                                        "servicios",
                                        "taller",
                                        "proformas",
                                        "facturacion",
                                        "evidencias",
                                        "historial" ->
                                valor;

                        default -> "general";
                };
        }

        // ------------------------------------------ INICIALIZAR MODELO

        // INICIALIZAR LOS ATRIBUTOS DEL DETALLE

        private void inicializarDetalleIncidente(Model model) {

                model.addAttribute("tallerDestino", null);

                model.addAttribute("vehiculo", null);

                model.addAttribute("clienteIncidente", null);

                model.addAttribute(
                                "contactos",
                                List.of());

                model.addAttribute(
                                "direccionesCliente",
                                List.of());

                model.addAttribute(
                                "correosCliente",
                                List.of());

                model.addAttribute(
                                "telefonosCliente",
                                List.of());

                model.addAttribute(
                                "historialServicios",
                                List.of());

                model.addAttribute(
                                "facturacion",
                                List.of());

                model.addAttribute(
                                "conceptosServicio",
                                List.of());

                model.addAttribute(
                                "serviciosRegistrados",
                                List.of());

                model.addAttribute(
                                "totalServicios",
                                BigDecimal.ZERO);

                model.addAttribute(
                                "proformasIncidente",
                                List.of());

                model.addAttribute(
                                "reparacionesIncidente",
                                List.of());

                model.addAttribute(
                                "evidencias",
                                List.of());

                model.addAttribute(
                                "tieneProformas",
                                false);

                model.addAttribute(
                                "tieneFacturacion",
                                false);

                model.addAttribute(
                                "bucketUsoDisponible",
                                false);

                model.addAttribute(
                                "bucketBytesUsados",
                                0L);

                model.addAttribute(
                                "bucketCuotaBytes",
                                CUOTA_FREE_BYTES);

                model.addAttribute(
                                "bucketPorcentaje",
                                0L);

                model.addAttribute(
                                "bucketBytesRestantes",
                                CUOTA_FREE_BYTES);
        }

        // ------------------------------------------ INFORMACION GENERAL

        // CONSULTAR LOS DATOS GENERALES DEL INCIDENTE

        private void cargarInformacionGeneral(
                        Long id,
                        Incidente incidente,
                        Model model) {

                // CONSULTAR EL TALLER DE DESTINO

                model.addAttribute(
                                "tallerDestino",

                                incidente.getIdTaller() == null

                                                ? null

                                                : incidenteService
                                                                .taller(incidente.getIdTaller())
                                                                .orElse(null));

                // CONSULTAR LOS CONTACTOS DEL INCIDENTE

                model.addAttribute(
                                "contactos",
                                incidenteService.contactos(id));

                // CONSULTAR LA INFORMACION DEL VEHICULO

                var vehiculo = incidenteService
                                .vehiculoDetalle(
                                                incidente.getIdVehiculo())
                                .orElse(null);

                model.addAttribute(
                                "vehiculo",
                                vehiculo);

                // CONSULTAR LAS DIRECCIONES DEL CLIENTE

                model.addAttribute(
                                "direccionesCliente",

                                vehiculo == null

                                                ? List.of()

                                                : vehiculo.getDireccionesCliente());

                // IDENTIFICAR EL CLIENTE DEL INCIDENTE

                Long clienteId = incidente.getIdCliente() != null

                                ? incidente.getIdCliente()

                                : incidente.getIdUsuario() != null

                                                ? incidente.getIdUsuario()

                                                : vehiculo == null
                                                                ? null
                                                                : vehiculo.getIdCliente();

                // CONSULTAR LA INFORMACION DEL CLIENTE

                model.addAttribute(
                                "clienteIncidente",

                                clienteId == null

                                                ? null

                                                : usuarioService
                                                                .getUsuarioPorId(clienteId)
                                                                .orElse(null));

                // CONSULTAR LOS CORREOS ACTIVOS

                var correosCliente = clienteId == null

                                ? List.<DatoContacto>of()

                                : datoContactoService
                                                .correos(clienteId)
                                                .stream()
                                                .filter(dato -> "ACTIVO".equalsIgnoreCase(
                                                                dato.getNombreEstado()))
                                                .toList();

                // CONSULTAR LOS TELEFONOS ACTIVOS

                var telefonosCliente = clienteId == null

                                ? List.<DatoContacto>of()

                                : datoContactoService
                                                .telefonos(clienteId)
                                                .stream()
                                                .filter(dato -> "ACTIVO".equalsIgnoreCase(
                                                                dato.getNombreEstado()))
                                                .toList();

                model.addAttribute(
                                "correosCliente",
                                correosCliente);

                model.addAttribute(
                                "telefonosCliente",
                                telefonosCliente);
        }

        // ------------------------------------------ SERVICIOS

        // CONSULTAR LOS SERVICIOS DEL INCIDENTE

        private void cargarServiciosIncidente(
                        Long id,
                        Model model) {

                // CONSULTAR LOS CONCEPTOS ACTIVOS

                model.addAttribute(
                                "conceptosServicio",
                                servicioIncidenteService
                                                .listarConceptosActivos());

                // CONSULTAR LOS SERVICIOS COBRABLES

                var serviciosRegistrados = facturacionIncidenteService
                                .listarServicios(id);

                model.addAttribute(
                                "serviciosRegistrados",
                                serviciosRegistrados);

                // CALCULAR EL TOTAL DE LOS SERVICIOS

                BigDecimal totalServicios = serviciosRegistrados
                                .stream()
                                .map(servicio -> servicio.getSubtotal())
                                .reduce(
                                                BigDecimal.ZERO,
                                                (acumulado, valor) -> acumulado.add(valor));

                model.addAttribute(
                                "totalServicios",
                                totalServicios);
        }

        // ------------------------------------------ REGISTRAR SERVICIOS

        /*
         * REGISTRAR SERVICIO DEL INCIDENTE
         * DESCRIPCION: REGISTRA LOS SERVICIOS
         * REALIZADOS DURANTE LA ASISTENCIA VIAL.
         */

        @PostMapping("/{id}/servicios/registrar")
        public String registrarServicioIncidente(
                        @PathVariable Long id,
                        @RequestParam Long idConcepto,
                        @RequestParam BigDecimal cantidad,
                        RedirectAttributes redirect) {

                try {

                        // VALIDAR EL IDENTIFICADOR DEL INCIDENTE

                        if (id == null || id <= 0) {

                                throw new IllegalArgumentException(
                                                "El incidente indicado no es válido.");
                        }

                        // VALIDAR EL CONCEPTO DEL SERVICIO

                        if (idConcepto == null || idConcepto <= 0) {

                                throw new IllegalArgumentException(
                                                "Seleccione un concepto de servicio válido.");
                        }

                        // VALIDAR LA CANTIDAD DEL SERVICIO

                        if (cantidad == null
                                        || cantidad.compareTo(BigDecimal.ZERO) <= 0) {

                                throw new IllegalArgumentException(
                                                "La cantidad debe ser mayor que cero.");
                        }

                        // VALIDAR QUE NO EXISTAN PROFORMAS

                        if (!facturacionIncidenteService
                                        .listarProformas(id)
                                        .isEmpty()) {

                                throw new IllegalStateException(
                                                "El incidente ya tiene una proforma registrada.");
                        }

                        // VALIDAR QUE NO EXISTA FACTURACION

                        if (!incidenteService
                                        .facturacion(id)
                                        .isEmpty()) {

                                throw new IllegalStateException(
                                                "El incidente ya tiene facturación registrada.");
                        }

                        // VALIDAR QUE EL SERVICIO NO ESTE REGISTRADO

                        boolean servicioRegistrado = servicioIncidenteService
                                        .listarActivosPorIncidente(id)
                                        .stream()
                                        .anyMatch(servicio -> idConcepto.equals(servicio.getIdConcepto()));

                        if (servicioRegistrado) {

                                throw new IllegalStateException(
                                                "El servicio seleccionado ya está registrado.");
                        }

                        // REGISTRAR EL SERVICIO DEL INCIDENTE

                        servicioIncidenteService.registrarServicio(
                                        id,
                                        idConcepto,
                                        cantidad);

                        // VERIFICAR EL REGISTRO DEL SERVICIO

                        boolean servicioConfirmado = servicioIncidenteService
                                        .listarActivosPorIncidente(id)
                                        .stream()
                                        .anyMatch(servicio -> idConcepto.equals(servicio.getIdConcepto())
                                                        && servicio.isFacturable()
                                                        && servicio.getCantidad()
                                                                        .compareTo(cantidad) == 0);

                        if (!servicioConfirmado) {

                                throw new IllegalStateException(
                                                "No se pudo confirmar el registro del servicio.");
                        }

                        // MOSTRAR EL MENSAJE DE CONFIRMACION

                        redirect.addFlashAttribute(
                                        "mensajeExito",
                                        "Servicio registrado correctamente.");

                } catch (IllegalArgumentException | IllegalStateException ex) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        ex.getMessage());

                } catch (Exception ex) {

                        System.err.println(
                                        "ERROR AL REGISTRAR SERVICIO | INCIDENTE: "
                                                        + id
                                                        + " | ERROR: "
                                                        + ex.getMessage());

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "No se pudo registrar el servicio.");
                }

                return "redirect:/incidentes/detalle/"
                                + id
                                + "?seccion=servicios";
        }

        // ------------------------------------------ GENERAR PROFORMA

        /*
         * GENERAR PROFORMA DEL INCIDENTE
         * DESCRIPCION: GENERA UNA PROFORMA CON
         * LOS SERVICIOS, MANO DE OBRA Y REPUESTOS
         * ASOCIADOS AL INCIDENTE.
         */

        @PostMapping("/{id}/proformas/generar")
        public String generarProformaIncidente(
                        @PathVariable Long id,
                        RedirectAttributes redirect) {

                try {

                        // VALIDAR EL IDENTIFICADOR DEL INCIDENTE

                        if (id == null || id <= 0) {

                                throw new IllegalArgumentException(
                                                "El incidente indicado no es válido.");
                        }

                        // GENERAR LA PROFORMA COMPLETA
                        // APLICA PARA INCIDENTES CON O SIN TALLER

                        var proforma = facturacionIncidenteService
                                        .generarProformaCompleta(id);

                        // VALIDAR EL RESULTADO

                        if (proforma == null
                                        || proforma.getIdProforma() == null
                                        || proforma.getIdProforma() <= 0) {

                                throw new IllegalStateException(
                                                "No se pudo confirmar la generación de la proforma.");
                        }

                        // MOSTRAR EL MENSAJE DE CONFIRMACION

                        redirect.addFlashAttribute(
                                        "mensajeExito",
                                        "Proforma generada correctamente. "
                                                        + "Número de proforma: "
                                                        + proforma.getIdProforma());

                } catch (IllegalArgumentException | IllegalStateException ex) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        ex.getMessage());

                } catch (Exception ex) {

                        System.err.println(
                                        "ERROR AL GENERAR PROFORMA | INCIDENTE: "
                                                        + id
                                                        + " | ERROR: "
                                                        + ex.getMessage());

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "No se pudo generar la proforma.");
                }

                return "redirect:/incidentes/detalle/"
                                + id
                                + "?seccion=proformas";
        }

        // ------------------------------------------ TALLER Y REPARACIONES

        // CONSULTAR LAS REPARACIONES DEL INCIDENTE

        private void cargarReparacionesIncidente(
                        Long id,
                        Incidente incidente,
                        Model model) {

                // CONSULTAR EL TALLER DE DESTINO

                model.addAttribute(
                                "tallerDestino",

                                incidente.getIdTaller() == null

                                                ? null

                                                : incidenteService
                                                                .taller(incidente.getIdTaller())
                                                                .orElse(null));

                // CONSULTAR LAS REPARACIONES

                var reparaciones = facturacionIncidenteService
                                .listarReparaciones(id);

                model.addAttribute(
                                "reparacionesIncidente",
                                reparaciones);
        }

        // ------------------------------------------ PROFORMAS

        // CONSULTAR LAS PROFORMAS DEL INCIDENTE

        private void cargarProformasIncidente(
                        Long id,
                        Model model) {

                var proformas = facturacionIncidenteService
                                .listarProformas(id);

                model.addAttribute(
                                "proformasIncidente",
                                proformas);

                // VERIFICAR SI EXISTEN PROFORMAS

                model.addAttribute(
                                "tieneProformas",
                                !proformas.isEmpty());
        }

        // ------------------------------------------ FACTURACION

        // CONSULTAR LAS FACTURAS DEL INCIDENTE

        private void cargarFacturacionIncidente(
                        Long id,
                        Model model) {

                var facturas = incidenteService.facturacion(id);

                model.addAttribute(
                                "facturacion",
                                facturas);

                // VERIFICAR SI EXISTE FACTURACION

                model.addAttribute(
                                "tieneFacturacion",
                                !facturas.isEmpty());
        }

        // ------------------------------------------ EVIDENCIAS DEL INCIDENTE

        // CONSULTAR LAS EVIDENCIAS DEL INCIDENTE

        private void cargarEvidenciasIncidente(
                        Long id,
                        Model model) {

                model.addAttribute(
                                "evidencias",
                                evidenciaService.listar(id));

                // CONSULTAR EL ALMACENAMIENTO DE APPWRITE

                agregarUsoBucket(model);
        }

        // ------------------------------------------ HISTORIAL

        // CONSULTAR EL HISTORIAL DE SERVICIOS

        private void cargarHistorialIncidente(
                        Long id,
                        Model model) {

                model.addAttribute(
                                "historialServicios",
                                incidenteService.historialServicios(id));

                model.addAttribute(
                                "eventosIncidente",
                                historialIncidente == null
                                                ? java.util.List.of()
                                                : historialIncidente.eventos(id));
        }

        // ------------------------------------------ ALMACENAMIENTO

        // CONSULTAR EL ALMACENAMIENTO DE APPWRITE

        private void agregarUsoBucket(Model model) {

                try {

                        long usado = evidenciaService
                                        .consultarBucket()
                                        .getTotalSize();

                        model.addAttribute(
                                        "bucketUsoDisponible",
                                        true);

                        model.addAttribute(
                                        "bucketBytesUsados",
                                        usado);

                        model.addAttribute(
                                        "bucketCuotaBytes",
                                        CUOTA_FREE_BYTES);

                        model.addAttribute(
                                        "bucketPorcentaje",

                                        Math.min(
                                                        100,
                                                        Math.round(
                                                                        usado * 100.0
                                                                                        / CUOTA_FREE_BYTES)));

                        model.addAttribute(
                                        "bucketBytesRestantes",

                                        Math.max(
                                                        0,
                                                        CUOTA_FREE_BYTES - usado));

                } catch (RuntimeException error) {

                        model.addAttribute(
                                        "bucketUsoDisponible",
                                        false);
                }
        }

        // ------------------------------------------ PROPIETARIO

        // CONSULTAR EL PROPIETARIO DEL VEHICULO

        @GetMapping("/vehiculos/{id}/propietario")
        @ResponseBody
        public ResponseEntity<Map<String, String>> propietarioVehiculo(
                        @PathVariable Long id) {

                String nombre = incidenteService
                                .nombrePropietarioVehiculo(id)
                                .orElse("Sin propietario registrado");

                return ResponseEntity.ok(
                                Map.of(
                                                "nombre",
                                                nombre));
        }

        // ------------------------------------------ GUARDAR INCIDENTE

        // MANTENER COMPATIBILIDAD CON LAS PRUEBAS UNITARIAS

        public String guardar(
                        @Valid @ModelAttribute("incidenteForm") Incidente incidente,
                        BindingResult result,
                        RedirectAttributes redirect,
                        Authentication authentication) {

                return guardar(
                                incidente,
                                result,
                                redirect,
                                authentication,
                                null,
                                null);
        }

        // REGISTRAR O MODIFICAR UN INCIDENTE

        @PostMapping("/guardar")
        public String guardar(
                        @Valid @ModelAttribute("incidenteForm") Incidente incidente,
                        BindingResult result,
                        RedirectAttributes redirect,
                        Authentication authentication,
                        @RequestParam(required = false) List<String> correosClienteNuevos,
                        @RequestParam(required = false) List<String> telefonosClienteNuevos) {

                boolean nuevo = incidente.getId() == null;

                boolean contactoIngresado = Stream.of(

                                incidente.getNombreContactoIncidente(),

                                incidente.getPrimerApellidoContactoIncidente(),

                                incidente.getSegundoApellidoContactoIncidente(),

                                incidente.getTelefonoContactoIncidente())

                                .anyMatch(v -> v != null && !v.isBlank());

                if (nuevo) {

                        incidente.setIdEstado(
                                        ESTADO_REPORTADO_ID);
                }

                if (nuevo
                                && (incidente.getNombreReportante() == null
                                                || incidente.getNombreReportante().isBlank())) {

                        result.rejectValue(
                                        "nombreReportante",
                                        "required",
                                        "Indique quién reporta el incidente.");
                }

                if (nuevo
                                && (incidente.getTelefonoReportante() == null
                                                || incidente.getTelefonoReportante().isBlank())) {

                        result.rejectValue(
                                        "telefonoReportante",
                                        "required",
                                        "Indique el teléfono de la persona que reporta.");
                }

                if (!nuevo) {

                        if (incidente.getIdCliente() != null) {

                                if (incidente.getNombreCliente() == null
                                                || incidente.getNombreCliente().isBlank()) {

                                        result.rejectValue(
                                                        "nombreCliente",
                                                        "required",
                                                        "Indique el nombre del cliente.");
                                }

                                if (incidente.getPrimerApellidoCliente() == null
                                                || incidente.getPrimerApellidoCliente().isBlank()) {

                                        result.rejectValue(
                                                        "primerApellidoCliente",
                                                        "required",
                                                        "Indique el primer apellido del cliente.");
                                }
                        }

                        if (incidente.getIdContactoIncidente() != null
                                        || contactoIngresado) {

                                if (incidente.getNombreContactoIncidente() == null
                                                || incidente.getNombreContactoIncidente().isBlank()) {

                                        result.rejectValue(
                                                        "nombreContactoIncidente",
                                                        "required",
                                                        "Indique el nombre del contacto.");
                                }

                                if (incidente.getPrimerApellidoContactoIncidente() == null
                                                || incidente.getPrimerApellidoContactoIncidente().isBlank()) {

                                        result.rejectValue(
                                                        "primerApellidoContactoIncidente",
                                                        "required",
                                                        "Indique el primer apellido del contacto.");
                                }
                        }
                }

                if (!nuevo

                                && incidente.getIdContactoIncidente() == null

                                && contactoIngresado

                                && (incidente.getTelefonoContactoIncidente() == null
                                                || incidente.getTelefonoContactoIncidente().isBlank())) {

                        result.rejectValue(
                                        "telefonoContactoIncidente",
                                        "required",
                                        "Indique el teléfono del nuevo contacto.");
                }

                if (result.hasErrors()) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "Complete los campos requeridos del incidente.");

                        redirect.addFlashAttribute(
                                        "incidenteForm",
                                        incidente);

                        redirect.addFlashAttribute(
                                        "modalAbierto",
                                        true);

                        return incidente.getId() == null

                                        ? "redirect:/incidentes/listado"

                                        : "redirect:/incidentes/modificar/"
                                                        + incidente.getId();
                }

                try {

                        incidente.setIdUsuario(
                                        incidente.getIdCliente());

                        if (!nuevo) {

                                if (incidente.getIdContactoIncidente() != null

                                                && contactoService
                                                                .buscar(
                                                                                incidente.getIdContactoIncidente())
                                                                .isEmpty()) {

                                        throw new IllegalArgumentException(
                                                        "El contacto asociado ya no existe.");
                                }
                        }

                        incidenteService.guardar(incidente);

                        if (!nuevo
                                        && incidente.getIdCliente() != null) {

                                usuarioService.actualizarNombreDesdeIncidente(

                                                incidente.getIdCliente(),

                                                incidente.getNombreCliente(),

                                                incidente.getPrimerApellidoCliente(),

                                                incidente.getSegundoApellidoCliente());

                                if (incidente.getIdProvinciaCliente() != null

                                                && incidente.getIdCantonCliente() != null

                                                && incidente.getIdDistritoCliente() != null) {

                                        DatoContacto direccion = new DatoContacto();

                                        direccion.setIdProvincia(
                                                        incidente.getIdProvinciaCliente());

                                        direccion.setIdCanton(
                                                        incidente.getIdCantonCliente());

                                        direccion.setIdDistrito(
                                                        incidente.getIdDistritoCliente());

                                        direccion.setOtrasSenas(
                                                        incidente.getOtrasSenasCliente());

                                        if (incidente.getIdProvinciaClienteOriginal() != null

                                                        && incidente.getIdCantonClienteOriginal() != null

                                                        && incidente.getIdDistritoClienteOriginal() != null) {

                                                datoContactoService
                                                                .actualizarDireccionDesdeIncidente(

                                                                                incidente.getIdCliente(),

                                                                                incidente.getIdProvinciaClienteOriginal(),

                                                                                incidente.getIdCantonClienteOriginal(),

                                                                                incidente.getIdDistritoClienteOriginal(),

                                                                                direccion);

                                        } else {

                                                datoContactoService
                                                                .crearDireccionDesdeIncidente(

                                                                                incidente.getIdCliente(),

                                                                                direccion);
                                        }
                                }
                        }

                        if (incidente.getIdContactoIncidente() != null) {

                                contactoService.actualizarDesdeIncidente(

                                                incidente.getIdContactoIncidente(),

                                                incidente.getNombreContactoIncidente(),

                                                incidente.getPrimerApellidoContactoIncidente(),

                                                incidente.getSegundoApellidoContactoIncidente(),

                                                incidente.getTelefonoContactoIncidente());

                        } else if (contactoIngresado) {

                                incidenteService
                                                .crearContactoDesdeIncidente(incidente);
                        }

                        guardarDatosContactoNuevos(

                                        incidente.getIdCliente(),

                                        "correo",

                                        correosClienteNuevos);

                        guardarDatosContactoNuevos(

                                        incidente.getIdCliente(),

                                        "telefono",

                                        telefonosClienteNuevos);

                        redirect.addFlashAttribute(
                                        "mensajeExito",

                                        nuevo

                                                        ? "Incidente registrado correctamente."

                                                        : "Incidente actualizado correctamente.");

                } catch (Exception ex) {

                        redirect.addFlashAttribute(
                                        "mensajeError",

                                        "No se pudo guardar el incidente: "
                                                        + ex.getMessage());

                        return prepararFormularioConError(
                                        incidente,
                                        ex.getMessage(),
                                        redirect);
                }

                return "redirect:/incidentes/listado";
        }

        // ------------------------------------------ DATOS DE CONTACTO

        // GUARDAR LOS NUEVOS DATOS DE CONTACTO

        private void guardarDatosContactoNuevos(
                        Long clienteId,
                        String tipo,
                        List<String> valores) {

                if (clienteId == null || valores == null) {

                        return;
                }

                for (String valor : valores) {

                        if (valor != null && !valor.isBlank()) {

                                DatoContacto dato = new DatoContacto();

                                dato.setIdUsuario(clienteId);

                                dato.setValor(valor);

                                datoContactoService.guardar(
                                                tipo,
                                                dato,
                                                false);
                        }
                }
        }

        // ------------------------------------------ MANEJO DE ERRORES

        // PREPARAR EL FORMULARIO CUANDO OCURRE UN ERROR

        private String prepararFormularioConError(
                        Incidente incidente,
                        String mensaje,
                        RedirectAttributes redirect) {

                redirect.addFlashAttribute(
                                "mensajeError",

                                "No se pudo guardar el incidente: "
                                                + mensaje);

                redirect.addFlashAttribute(
                                "incidenteForm",
                                incidente);

                if (incidente.getId() == null) {

                        redirect.addFlashAttribute(
                                        "modalAbierto",
                                        true);

                        return "redirect:/incidentes/listado";
                }

                return "redirect:/incidentes/modificar/"
                                + incidente.getId();
        }

        // ------------------------------------------ DESACTIVAR INCIDENTE

        // DESACTIVAR UN INCIDENTE

        @PostMapping("/desactivar/{id}")
        public String desactivar(
                        @PathVariable Long id,
                        RedirectAttributes redirect) {

                incidenteService.desactivar(id);

                redirect.addFlashAttribute(
                                "mensajeExito",
                                "Incidente desactivado correctamente.");

                return "redirect:/incidentes/listado";
        }

        // ------------------------------------------ VEHICULOS

        // ACTUALIZAR EL VEHICULO DEL INCIDENTE

        @PostMapping("/vehiculo/actualizar")
        public String actualizarVehiculo(
                        @RequestParam Long incidenteId,
                        @Valid @ModelAttribute("vehiculoForm") Vehiculo vehiculo,
                        BindingResult result,
                        RedirectAttributes redirect) {

                if (result.hasErrors()) {

                        redirect.addFlashAttribute(
                                        "mensajeError",
                                        "Complete los datos requeridos del vehículo.");

                        redirect.addFlashAttribute(
                                        "vehiculoForm",
                                        vehiculo);

                        return "redirect:/incidentes/modificar/"
                                        + incidenteId;
                }

                try {

                        incidenteService.actualizarVehiculoDesdeIncidente(
                                        incidenteId,
                                        vehiculo);

                        redirect.addFlashAttribute(
                                        "mensajeExito",
                                        "Datos del vehículo actualizados correctamente.");

                } catch (Exception ex) {

                        redirect.addFlashAttribute(
                                        "mensajeError",

                                        "No se pudo actualizar el vehículo: "
                                                        + ex.getMessage());

                        redirect.addFlashAttribute(
                                        "vehiculoForm",
                                        vehiculo);
                }

                return "redirect:/incidentes/modificar/"
                                + incidenteId;
        }

        // REGISTRAR UN NUEVO VEHICULO

        @PostMapping("/vehiculo/guardar")
        @ResponseBody
        public ResponseEntity<Map<String, Object>> guardarVehiculo(
                        @Valid @ModelAttribute VehiculoIncidenteForm vehicle,
                        BindingResult result,
                        Authentication authentication) {

                if (result.hasErrors()) {

                        return ResponseEntity.badRequest()

                                        .body(Map.of(

                                                        "error",

                                                        "Complete todos los datos requeridos del vehículo."));
                }

                try {

                        if (authentication == null

                                        || !authentication.isAuthenticated()

                                        || authentication instanceof AnonymousAuthenticationToken) {

                                throw new IllegalStateException(
                                                "Debe iniciar sesión para registrar un vehículo.");
                        }

                        var saved = incidenteService.registrarVehiculo(vehicle);

                        return ResponseEntity.ok(

                                        Map.of(

                                                        "id",
                                                        saved.getId(),

                                                        "placa",
                                                        saved.getEtiqueta()));

                } catch (Exception ex) {

                        return ResponseEntity.status(HttpStatus.CONFLICT)

                                        .body(Map.of(

                                                        "error",

                                                        "No se pudo registrar el vehículo: "
                                                                        + ex.getMessage()));
                }
        }

        // ------------------------------------------ CATALOGOS

        // CONSULTAR LOS CATALOGOS BAJO DEMANDA

        @GetMapping("/catalogos/{tipo}")
        @ResponseBody
        public ResponseEntity<?> catalogoDiferido(
                        @PathVariable String tipo,
                        @RequestParam(required = false) Long padre) {

                return switch (tipo) {

                        case "vehiculos" ->
                                ResponseEntity.ok(
                                                incidenteService.vehiculos());

                        case "tipos" ->
                                ResponseEntity.ok(
                                                incidenteService.tipos());

                        case "estados" ->
                                ResponseEntity.ok(
                                                estadoService.listar());

                        case "provincias" ->
                                ResponseEntity.ok(
                                                incidenteService.provincias());

                        case "cantones" ->

                                padre == null

                                                ? ResponseEntity.badRequest().build()

                                                : ResponseEntity.ok(
                                                                incidenteService.cantones(padre));

                        case "distritos" ->

                                padre == null

                                                ? ResponseEntity.badRequest().build()

                                                : ResponseEntity.ok(
                                                                incidenteService.distritos(padre));

                        case "marcas" ->
                                ResponseEntity.ok(
                                                incidenteService.marcasVehiculo());

                        case "modelos" ->
                                ResponseEntity.ok(
                                                incidenteService.modelosVehiculo());

                        case "anios" ->
                                ResponseEntity.ok(
                                                incidenteService.aniosVehiculo());

                        default ->
                                ResponseEntity.notFound().build();
                };
        }

        // ------------------------------------------ CATALOGOS VACIOS

        // INICIALIZAR LOS CATALOGOS VACIOS

        private void catalogosVacios(Model model) {

                model.addAttribute(
                                "talleres",
                                incidenteService.talleres(null));

                model.addAttribute(
                                "vehiculos",
                                List.of());

                model.addAttribute(
                                "tiposIncidente",
                                List.of());

                model.addAttribute(
                                "provincias",
                                List.of());

                model.addAttribute(
                                "cantones",
                                List.of());

                model.addAttribute(
                                "distritos",
                                List.of());

                model.addAttribute(
                                "marcasVehiculo",
                                List.of());

                model.addAttribute(
                                "modelosVehiculo",
                                List.of());

                model.addAttribute(
                                "aniosVehiculo",
                                List.of());

                model.addAttribute(
                                "estados",
                                List.of());

                model.addAttribute(
                                "estadosIncidente",
                                List.of());

                model.addAttribute(
                                "estadosFiltro",
                                List.of());
        }

        // ------------------------------------------ CATALOGOS DEL INCIDENTE

        // CONSULTAR LOS CATALOGOS DEL INCIDENTE

        private void catalogos(
                        Model model,
                        Long incidentId) {

                Incidente formulario = (Incidente) model.getAttribute("incidenteForm");

                model.addAttribute(
                                "talleres",

                                incidenteService.talleres(

                                                formulario == null

                                                                ? null

                                                                : formulario.getIdTaller()));

                model.addAttribute(
                                "vehiculos",

                                incidentId == null

                                                ? incidenteService.vehiculos()

                                                : incidenteService.vehiculos(incidentId));

                model.addAttribute(
                                "tiposIncidente",
                                incidenteService.tipos());

                model.addAttribute(
                                "provincias",
                                incidenteService.provincias());

                model.addAttribute(
                                "cantones",
                                incidenteService.cantones());

                model.addAttribute(
                                "distritos",
                                incidenteService.distritos());

                model.addAttribute(
                                "marcasVehiculo",
                                incidenteService.marcasVehiculo());

                model.addAttribute(
                                "modelosVehiculo",
                                incidenteService.modelosVehiculo());

                model.addAttribute(
                                "aniosVehiculo",
                                incidenteService.aniosVehiculo());

                var estados = estadoService.listar();

                model.addAttribute(
                                "estados",
                                estados);

                model.addAttribute(
                                "estadosIncidente",

                                estados.stream()

                                                .filter(estado ->

                                                estado.getId() != null

                                                                && estado.getId() >= 3

                                                                && estado.getId() <= 8)

                                                .toList());

                model.addAttribute(
                                "estadosFiltro",
                                estados);
        }
}
