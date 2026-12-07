package com.rescatevial.controller;

import com.rescatevial.domain.JefeTaller;
import com.rescatevial.domain.IncidenteTaller;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import com.rescatevial.service.JefeTallerService;
import java.sql.SQLException;
import java.io.IOException;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import com.rescatevial.service.FacturacionIncidenteService;
import com.rescatevial.service.FacturaPdfService;
import com.rescatevial.service.FacturaPdfService.DatosProformaPdf;
import com.rescatevial.service.FacturaPdfService.LineaFacturaPdf;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.format.annotation.DateTimeFormat;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/jefe-taller")
public class JefeTallerController {

        private static final Logger LOGGER = LoggerFactory.getLogger(JefeTallerController.class);

        private final JefeTallerService jefeTallerService;
        private final UsuarioRepository usuarioRepository;
        private final JdbcTemplate jdbc;
        private final FacturacionIncidenteService facturacion;
        private final FacturaPdfService facturaPdfService;

        public JefeTallerController(
                        JefeTallerService jefeTallerService,
                        UsuarioRepository usuarioRepository,
                        JdbcTemplate jdbc,
                        FacturacionIncidenteService facturacion,
                        FacturaPdfService facturaPdfService) {

                this.jefeTallerService = jefeTallerService;
                this.usuarioRepository = usuarioRepository;
                this.jdbc = jdbc;
                this.facturacion = facturacion;
                this.facturaPdfService = facturaPdfService;
        }

        // VALIDAR USUARIO AUTENTICADO Y DESIGNACION VIGENTE

        private JefeTaller obtenerJefeAutenticado(
                        Authentication authentication) {

                if (authentication == null
                                || !authentication.isAuthenticated()) {

                        throw new AccessDeniedException(
                                        "Usuario no autenticado.");
                }

                // VALIDAR PERMISO DEL JEFE DE TALLER

                boolean tienePermiso = authentication.getAuthorities()
                                .stream()
                                .anyMatch(authority -> "ROLE_JEFE_TALLER"
                                                .equals(authority.getAuthority()));

                if (!tienePermiso) {

                        throw new AccessDeniedException(
                                        "No tiene permiso de jefe de taller.");
                }

                // CONSULTAR USUARIO ACTIVO EN ORACLE

                Usuario usuario = usuarioRepository
                                .findByUsernameAndActivoTrue(
                                                authentication.getName())
                                .orElseThrow(() -> new AccessDeniedException(
                                                "Usuario no encontrado o inactivo."));

                // CONSULTAR DESIGNACION ACTUAL DEL JEFE DE TALLER

                return jefeTallerService
                                .obtenerPorUsuario(usuario.getId())
                                .orElseThrow(() -> new AccessDeniedException(
                                                "No tiene un taller activo asignado."));
        }

        // FILTRAR INCIDENTES POR ESTADO CONSERVANDO EL ORDEN FIFO

        private List<IncidenteTaller> filtrarPorEstados(
                        List<IncidenteTaller> incidentes,
                        Set<Long> estados) {

                return incidentes.stream()
                                .filter(incidente -> incidente.idEstado() != null)
                                .filter(incidente -> estados.contains(
                                                incidente.idEstado()))
                                .toList();
        }

        // OBTENER CODIGO DEL ERROR GENERADO POR ORACLE

        private int obtenerCodigoOracle(Throwable error) {

                Throwable causa = error;

                while (causa != null) {

                        if (causa instanceof SQLException sqlException) {

                                SQLException actual = sqlException;

                                while (actual != null) {

                                        int codigo = Math.abs(actual.getErrorCode());

                                        if (codigo >= 20000 && codigo <= 20999) {

                                                return codigo;
                                        }

                                        actual = actual.getNextException();
                                }
                        }

                        causa = causa.getCause();
                }

                return 0;
        }

        // GENERAR MENSAJES DE ERROR PARA EL PORTAL

        private String obtenerMensajeError(
                        DataAccessException error) {

                int codigo = obtenerCodigoOracle(error);

                return switch (codigo) {

                        case 20980 -> "La reparación debe estar finalizada.";
                        case 20981 -> "No existe una reparación finalizada.";
                        case 20982 -> "Pendiente de conformidad del cliente.";
                        case 20983, 20984 -> "Pendiente de pago completo.";
                        case 20985, 20986 -> "No se pudo finalizar el incidente. Verifique la asignación.";
                        case 20840 ->
                                "El vehículo no se encuentra en traslado al taller.";

                        case 20841 ->
                                "No está autorizado para recibir este vehículo.";

                        case 20842 ->
                                "El vehículo debe estar recibido en taller.";

                        case 20843 ->
                                "Debe atender primero el vehículo más antiguo "
                                                + "de la cola de recepción (FIFO).";

                        case 20844 ->
                                "No está autorizado para iniciar este diagnóstico.";

                        case 20845 ->
                                "El incidente no está en diagnóstico o no tiene autorización.";

                        case 20940 -> "El incidente no se encuentra pendiente de iniciar reparación.";
                        case 20941 -> "No existe una reparación autorizada para este incidente.";
                        case 20902 -> "Las horas estimadas deben ser mayores a cero.";
                        case 20903 -> "La fecha estimada de entrega no es válida.";
                        case 20304 ->
                                "El estado actual del incidente no permite "
                                                + "realizar esta operación.";

                        case 20308 ->
                                "El incidente solicitado no existe.";

                        default ->
                                "No fue posible completar la operación. "
                                                + "Intente nuevamente.";
                };
        }

        // REDIRECCION AL INICIO DEL PORTAL

        @GetMapping({ "", "/" })
        public String redireccionInicio(
                        Authentication authentication) {

                obtenerJefeAutenticado(authentication);

                return "redirect:/jefe-taller/inicio";
        }

        // PANTALLA PRINCIPAL DEL JEFE DE TALLER

        @GetMapping("/inicio")
        public String inicio(
                        Authentication authentication,
                        Model model) {

                // VALIDAR JEFE DE TALLER

                JefeTaller jefe = obtenerJefeAutenticado(authentication);

                // CARGAR DATOS DEL TALLER

                model.addAttribute("jefeTaller", jefe);
                model.addAttribute("idTaller", jefe.idTaller());
                model.addAttribute("nombreTaller", jefe.nombreTaller());
                model.addAttribute("idMecanico", jefe.idUsuario());

                // CARGAR DATOS DEL RESPONSABLE

                model.addAttribute("nombreJefe",
                                (jefe.nombre() + " "
                                                + jefe.primerApellido() + " "
                                                + (jefe.segundoApellido() == null
                                                                ? ""
                                                                : jefe.segundoApellido()))
                                                .trim());

                // CONSULTAR INCIDENTES REALES DESDE ORACLE

                List<IncidenteTaller> incidentes = jefeTallerService.consultarIncidentes(
                                jefe.idUsuario());

                // VEHICULOS PENDIENTES DE LLEGAR AL TALLER

                List<IncidenteTaller> vehiculosEnCamino = filtrarPorEstados(
                                incidentes,
                                Set.of(13L, 14L, 15L, 16L, 17L, 7L));

                // VEHICULOS RECIBIDOS EN EL TALLER

                List<IncidenteTaller> vehiculosRecibidos = filtrarPorEstados(
                                incidentes,
                                Set.of(21L));

                // VEHICULOS EN DIAGNOSTICO

                List<IncidenteTaller> diagnosticos = filtrarPorEstados(
                                incidentes,
                                Set.of(22L));

                // INCIDENTES EN ETAPA DE COTIZACION

                List<IncidenteTaller> proformas = filtrarPorEstados(
                                incidentes,
                                Set.of(23L));

                // VEHICULOS EN REPARACION

                List<IncidenteTaller> reparaciones = filtrarPorEstados(
                                incidentes,
                                Set.of(25L));

                // VEHICULOS CON REPARACION FINALIZADA

                List<IncidenteTaller> vehiculosListos = filtrarPorEstados(
                                incidentes,
                                Set.of(26L));

                // HISTORIAL DE INCIDENTES FINALIZADOS

                List<IncidenteTaller> historial = filtrarPorEstados(
                                incidentes,
                                Set.of(8L));

                // OBTENER PRIMER INCIDENTE DE LA COLA FIFO

                Long idPrimerIncidenteFifo = vehiculosRecibidos.isEmpty()
                                ? null
                                : vehiculosRecibidos.get(0).idIncidente();

                model.addAttribute(
                                "idPrimerIncidenteFifo",
                                idPrimerIncidenteFifo);

                // ENVIAR LISTAS DE INCIDENTES A LA INTERFAZ HTML

                model.addAttribute("incidentes", incidentes);
                model.addAttribute("entregables", jefeTallerService.consultarEntregables(jefe.idUsuario()));
                var historialReparaciones = jefeTallerService.consultarHistorialReparaciones(jefe.idUsuario());
                model.addAttribute("historialReparaciones", historialReparaciones);
                model.addAttribute("documentosTaller", consultarDocumentos(jefe));
                Map<Long, List<Map<String, Object>>> gestion = new java.util.HashMap<>();
                for (IncidenteTaller incidente : reparaciones) {
                        gestion.put(incidente.idIncidente(),
                                        jefeTallerService.consultarGestion(incidente.idIncidente(), jefe.idUsuario()));
                }
                model.addAttribute("gestionReparaciones", gestion);

                model.addAttribute(
                                "vehiculosEnCamino", vehiculosEnCamino);

                model.addAttribute(
                                "vehiculosRecibidos", vehiculosRecibidos);

                model.addAttribute(
                                "diagnosticos", diagnosticos);

                model.addAttribute(
                                "proformas", proformas);

                model.addAttribute(
                                "reparaciones", reparaciones);

                model.addAttribute(
                                "vehiculosListos", vehiculosListos);

                model.addAttribute(
                                "historial", historial);

                // CARGAR CONTADORES REALES DEL PORTAL

                model.addAttribute(
                                "totalIncidentes", incidentes.size());

                model.addAttribute(
                                "totalEnCamino", vehiculosEnCamino.size());

                model.addAttribute(
                                "totalRecibidos", vehiculosRecibidos.size());

                model.addAttribute(
                                "totalDiagnosticos", diagnosticos.size());

                model.addAttribute(
                                "totalProformas", proformas.size());

                model.addAttribute(
                                "totalReparaciones", reparaciones.size());

                model.addAttribute(
                                "totalListos", vehiculosListos.size());

                model.addAttribute(
                                "totalHistorial", historialReparaciones.size());

                // CALCULAR TOTAL DE INCIDENTES NO FINALIZADOS

                model.addAttribute(
                                "totalActivos",
                                incidentes.size() - historial.size());

                // RETORNAR PANTALLA PRINCIPAL DEL JEFE DE TALLER

                return "jefe-taller/inicio";
        }

        // REGISTRAR RECEPCION DEL VEHICULO EN EL TALLER

        @PostMapping("/incidentes/{idIncidente}/recibir")
        public String recibirVehiculo(
                        @PathVariable("idIncidente") Long idIncidente,
                        Authentication authentication,
                        RedirectAttributes redirectAttributes) {

                // VALIDAR JEFE DE TALLER AUTENTICADO

                JefeTaller jefe = obtenerJefeAutenticado(authentication);

                // VALIDAR IDENTIFICADOR DEL INCIDENTE

                if (idIncidente == null || idIncidente <= 0) {

                        redirectAttributes.addFlashAttribute(
                                        "mensajeError",
                                        "El identificador del incidente no es válido.");

                        return "redirect:/jefe-taller/inicio#en-camino";
                }

                try {

                        // EJECUTAR PROCEDIMIENTO DE RECEPCION

                        jefeTallerService.recibirVehiculo(
                                        idIncidente,
                                        jefe.idUsuario());

                        // MOSTRAR MENSAJE DE CONFIRMACION

                        redirectAttributes.addFlashAttribute(
                                        "mensajeExito",
                                        "Vehículo recibido correctamente. "
                                                        + "Incidente #" + idIncidente);

                        // REDIRECCIONAR A LA COLA DE RECEPCION

                        return "redirect:/jefe-taller/inicio#recepcion";

                } catch (DataAccessException error) {

                        // REGISTRAR ERROR EN EL SERVIDOR

                        LOGGER.warn(
                                        "Error al recibir incidente {} por usuario {}",
                                        idIncidente,
                                        jefe.idUsuario(),
                                        error);

                        // MOSTRAR MENSAJE DE ERROR

                        redirectAttributes.addFlashAttribute(
                                        "mensajeError",
                                        obtenerMensajeError(error));

                        return "redirect:/jefe-taller/inicio#en-camino";
                }
        }

        // INICIAR DIAGNOSTICO DEL VEHICULO RESPETANDO EL FIFO

        @PostMapping("/incidentes/{idIncidente}/iniciar-diagnostico")
        public String iniciarDiagnostico(
                        @PathVariable("idIncidente") Long idIncidente,
                        Authentication authentication,
                        RedirectAttributes redirectAttributes) {

                // VALIDAR JEFE DE TALLER AUTENTICADO

                JefeTaller jefe = obtenerJefeAutenticado(authentication);

                // VALIDAR IDENTIFICADOR DEL INCIDENTE

                if (idIncidente == null || idIncidente <= 0) {

                        redirectAttributes.addFlashAttribute(
                                        "mensajeError",
                                        "El identificador del incidente no es válido.");

                        return "redirect:/jefe-taller/inicio#recepcion";
                }

                try {

                        // EJECUTAR PROCEDIMIENTO DE INICIO DE DIAGNOSTICO

                        jefeTallerService.iniciarDiagnostico(
                                        idIncidente,
                                        jefe.idUsuario());

                        // MOSTRAR MENSAJE DE CONFIRMACION

                        redirectAttributes.addFlashAttribute(
                                        "mensajeExito",
                                        "Diagnóstico iniciado correctamente. "
                                                        + "Incidente #" + idIncidente);

                        // REDIRECCIONAR A LA SECCION DE DIAGNOSTICOS

                        return "redirect:/jefe-taller/inicio#diagnosticos";

                } catch (DataAccessException error) {

                        // REGISTRAR ERROR EN EL SERVIDOR

                        LOGGER.warn(
                                        "Error al iniciar diagnóstico del incidente {} "
                                                        + "por usuario {}",
                                        idIncidente,
                                        jefe.idUsuario(),
                                        error);

                        // MOSTRAR MENSAJE DE ERROR

                        redirectAttributes.addFlashAttribute(
                                        "mensajeError",
                                        obtenerMensajeError(error));

                        return "redirect:/jefe-taller/inicio#recepcion";
                }
        }

        // CONSULTAR DIAGNOSTICO DEL INCIDENTE AUTORIZADO
        @GetMapping("/incidentes/{idIncidente}/diagnostico")
        public String diagnostico(@PathVariable("idIncidente") Long idIncidente,
                        Authentication authentication, Model model, RedirectAttributes redirectAttributes) {
                JefeTaller jefe = obtenerJefeAutenticado(authentication);
                IncidenteTaller incidente = jefeTallerService.consultarIncidentes(jefe.idUsuario()).stream()
                                .filter(i -> java.util.Objects.equals(i.idIncidente(), idIncidente))
                                .filter(i -> java.util.Objects.equals(i.idEstado(), 22L))
                                .findFirst().orElseThrow(() -> new AccessDeniedException("Diagnóstico no autorizado."));
                try {
                        model.addAttribute("repuestos",
                                        jefeTallerService.consultarRepuestos(idIncidente, jefe.idUsuario()));
                } catch (DataAccessException error) {
                        LOGGER.warn("Error al consultar diagnóstico {}", idIncidente, error);
                        redirectAttributes.addFlashAttribute("mensajeError", obtenerMensajeError(error));
                        return "redirect:/jefe-taller/inicio#diagnosticos";
                }
                model.addAttribute("incidente", incidente);
                model.addAttribute("jefeTaller", jefe);
                model.addAttribute("idTaller", jefe.idTaller());
                model.addAttribute("idMecanico", jefe.idUsuario());
                model.addAttribute("nombreTaller", jefe.nombreTaller());
                model.addAttribute("nombreJefe", (jefe.nombre() + " " + jefe.primerApellido() + " " +
                                (jefe.segundoApellido() == null ? "" : jefe.segundoApellido())).trim());
                return "jefe-taller/diagnostico";
        }

        // FINALIZAR DIAGNOSTICO Y GENERAR PROFORMA
        @PostMapping("/incidentes/{idIncidente}/diagnostico")
        public String generarProforma(@PathVariable("idIncidente") Long idIncidente,
                        @RequestParam("descripcion") String descripcion,
                        @RequestParam("horas") BigDecimal horas,
                        @RequestParam("fechaEntrega") @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fechaEntrega,
                        @RequestParam(value = "idRepuesto", required = false) List<Long> idsRepuestos,
                        @RequestParam(value = "cantidad", required = false) List<Long> cantidades,
                        Authentication authentication, RedirectAttributes redirectAttributes) {
                JefeTaller jefe = obtenerJefeAutenticado(authentication);
                try {
                        Long idProforma = jefeTallerService.generarProforma(idIncidente, jefe.idUsuario(),
                                        descripcion, horas, fechaEntrega,
                                        idsRepuestos == null ? List.of() : idsRepuestos,
                                        cantidades == null ? List.of() : cantidades);
                        redirectAttributes.addFlashAttribute("mensajeExito",
                                        "Diagnóstico finalizado. Proforma #" + idProforma + " generada correctamente.");
                        return "redirect:/jefe-taller/inicio#proformas";
                } catch (IllegalArgumentException error) {
                        redirectAttributes.addFlashAttribute("mensajeError", error.getMessage());
                } catch (DataAccessException error) {
                        LOGGER.warn("Error al generar proforma del incidente {}", idIncidente, error);
                        redirectAttributes.addFlashAttribute("mensajeError", obtenerMensajeError(error));
                } catch (IllegalStateException error) {
                        LOGGER.warn("Resultado inesperado al generar proforma {}", idIncidente, error);
                        redirectAttributes.addFlashAttribute("mensajeError", "No fue posible generar la proforma.");
                }
                redirectAttributes.addFlashAttribute("descripcionAnterior", descripcion);
                redirectAttributes.addFlashAttribute("horasAnteriores", horas);
                redirectAttributes.addFlashAttribute("fechaAnterior", fechaEntrega);
                return "redirect:/jefe-taller/incidentes/" + idIncidente + "/diagnostico";
        }

        // INICIAR REPARACION DE UNA COTIZACION APROBADA
        @PostMapping("/incidentes/{idIncidente}/iniciar-reparacion")
        public String iniciarReparacion(@PathVariable("idIncidente") Long idIncidente,
                        Authentication authentication, RedirectAttributes redirectAttributes) {
                JefeTaller jefe = obtenerJefeAutenticado(authentication);
                try {
                        jefeTallerService.iniciarReparacion(idIncidente, jefe.idUsuario());
                        redirectAttributes.addFlashAttribute("mensajeExito",
                                        "Reparación iniciada correctamente. Incidente #" + idIncidente);
                        return "redirect:/jefe-taller/inicio#reparaciones";
                } catch (IllegalArgumentException error) {
                        redirectAttributes.addFlashAttribute("mensajeError", error.getMessage());
                } catch (DataAccessException error) {
                        LOGGER.warn("Error al iniciar reparación del incidente {}", idIncidente, error);
                        redirectAttributes.addFlashAttribute("mensajeError", obtenerMensajeError(error));
                }
                return "redirect:/jefe-taller/inicio#proformas";
        }

        @PostMapping("/incidentes/{idIncidente}/consumir-repuesto")
        public String consumirRepuesto(@PathVariable("idIncidente") Long idIncidente,
                        @RequestParam("idReserva") Long idReserva, Authentication authentication,
                        RedirectAttributes redirectAttributes) {
                JefeTaller jefe = obtenerJefeAutenticado(authentication);
                try {
                        jefeTallerService.consumirRepuesto(idIncidente, jefe.idUsuario(), idReserva);
                        redirectAttributes.addFlashAttribute("mensajeExito", "Repuesto consumido correctamente.");
                } catch (IllegalArgumentException error) {
                        redirectAttributes.addFlashAttribute("mensajeError", error.getMessage());
                } catch (DataAccessException error) {
                        LOGGER.warn("Error al consumir repuesto del incidente {}", idIncidente, error);
                        redirectAttributes.addFlashAttribute("mensajeError", obtenerMensajeError(error));
                }
                return "redirect:/jefe-taller/inicio#reparaciones";
        }

        @PostMapping("/incidentes/{idIncidente}/finalizar-reparacion")
        public String finalizarReparacion(@PathVariable("idIncidente") Long idIncidente,
                        Authentication authentication, RedirectAttributes redirectAttributes) {
                JefeTaller jefe = obtenerJefeAutenticado(authentication);
                try {
                        jefeTallerService.finalizarReparacion(idIncidente, jefe.idUsuario());
                        redirectAttributes.addFlashAttribute("mensajeExito",
                                        "Reparación finalizada. Vehículo listo para revisión del cliente.");
                        return "redirect:/jefe-taller/inicio#entregas";
                } catch (IllegalArgumentException error) {
                        redirectAttributes.addFlashAttribute("mensajeError", error.getMessage());
                } catch (DataAccessException error) {
                        LOGGER.warn("Error al finalizar reparación del incidente {}", idIncidente, error);
                        redirectAttributes.addFlashAttribute("mensajeError", obtenerMensajeError(error));
                }
                return "redirect:/jefe-taller/inicio#reparaciones";
        }

        // CONSULTAR PROFORMAS DE LOS INCIDENTES DEL JEFE AUTORIZADO
        private List<Map<String, Object>> consultarDocumentos(JefeTaller jefe) {
                return jdbc.queryForList(
                                """
                                                SELECT P.ID_PROFORMA, P.ID_INCIDENTE, P.NUMERO_VERSION,
                                                       P.TOTAL_ESTIMADO,
                                                       CASE WHEN I.ID_ESTADO = 23 AND P.ID_ESTADO = 24
                                                            AND P.NUMERO_VERSION = (SELECT MAX(P2.NUMERO_VERSION)
                                                                FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_PROFORMAS_TB P2
                                                                WHERE P2.ID_INCIDENTE = P.ID_INCIDENTE)
                                                            THEN 1 ELSE 0 END AS PUEDE_INICIAR,
                                                       ROUND(P.TOTAL_ESTIMADO + ROUND(P.TOTAL_ESTIMADO * 0.13, 4), 2) AS TOTAL_CON_IVA,
                                                       CASE WHEN P.ID_ESTADO = 81 THEN 'COTIZACION APROBADA' ELSE E.NOMBRE_ESTADO END AS ESTADO_PROFORMA,
                                                       I.ID_USUARIO, U.NOMBRE || ' ' || U.PRIMER_APELLIDO || ' ' || U.SEGUNDO_APELLIDO AS CLIENTE,
                                                       V.PLACA
                                                FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_PROFORMAS_TB P
                                                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_INCIDENTES_TB I ON I.ID_INCIDENTE = P.ID_INCIDENTE
                                                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_USUARIOS_TB U ON U.ID_USUARIO = I.ID_USUARIO
                                                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_VEHICULOS_TB V ON V.ID_VEHICULO = I.ID_VEHICULO
                                                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_ESTADOS_TB E ON E.ID_ESTADO = P.ID_ESTADO
                                                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_TALLERES_TB T ON T.ID_TALLER = I.ID_TALLER



                                                WHERE I.ID_TALLER = ? AND I.ID_MECANICO_RESPONSABLE = ?
                                                  AND T.ID_MECANICO_RESPONSABLE = ? AND T.ID_ESTADO = 1
                                                  AND P.ID_ESTADO IN (24,27,28,29,81)
                                                ORDER BY P.ID_PROFORMA DESC
                                                """,
                                jefe.idTaller(), jefe.idUsuario(), jefe.idUsuario());
        }

        // VISUALIZAR O DESCARGAR EL PDF ORIGINAL SIN SUPLANTAR AL CLIENTE
        @GetMapping(value = "/proformas/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
        public ResponseEntity<byte[]> proformaPdf(@PathVariable("id") Long id,
                        @RequestParam(value = "descargar", defaultValue = "false") boolean descargar,
                        Authentication authentication) throws IOException {
                JefeTaller jefe = obtenerJefeAutenticado(authentication);
                Map<String, Object> fila = consultarDocumentos(jefe).stream()
                                .filter(p -> ((Number) p.get("ID_PROFORMA")).longValue() == id.longValue())
                                .findFirst().orElseThrow(() -> new AccessDeniedException("Proforma no autorizada."));
                Long idCliente = ((Number) fila.get("ID_USUARIO")).longValue();
                var documento = facturacion.obtenerDocumentoProformaCliente(id, idCliente);
                List<LineaFacturaPdf> lineas = documento.detalles().stream()
                                .filter(d -> d.isActivo())
                                .map(d -> new LineaFacturaPdf(
                                                d.isServicio() ? "SER-" + d.getIdConcepto()
                                                                : "REP-" + d.getIdRepuesto(),
                                                d.getDescripcion(), d.getCantidad(), d.getPrecioUnitario()))
                                .toList();
                DatosProformaPdf datos = new DatosProformaPdf((String) fila.get("CLIENTE"),
                                null, null, null, null, (String) fila.get("PLACA"), null,
                                documento.proforma().getIdIncidente(), null);
                byte[] pdf = facturaPdfService.generarProformaPdf(documento.proforma(), datos, lineas);
                return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                                .header(HttpHeaders.CONTENT_DISPOSITION,
                                                (descargar ? "attachment" : "inline") + "; filename=proforma-" + id
                                                                + ".pdf")
                                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                                .header("X-Content-Type-Options", "nosniff").body(pdf);
        }

        @PostMapping("/incidentes/{idIncidente}/entregar")
        public String entregarVehiculo(@PathVariable("idIncidente") Long idIncidente,
                        Authentication authentication, RedirectAttributes redirectAttributes) {
                JefeTaller jefe = obtenerJefeAutenticado(authentication);
                try {
                        jefeTallerService.entregarVehiculo(idIncidente, jefe.idUsuario());
                        redirectAttributes.addFlashAttribute("mensajeExito",
                                        "Vehículo entregado correctamente. Incidente #" + idIncidente);
                        return "redirect:/jefe-taller/inicio#historial";
                } catch (IllegalArgumentException error) {
                        redirectAttributes.addFlashAttribute("mensajeError", error.getMessage());
                } catch (DataAccessException error) {
                        LOGGER.warn("Error al entregar incidente {}", idIncidente, error);
                        redirectAttributes.addFlashAttribute("mensajeError", obtenerMensajeError(error));
                }
                return "redirect:/jefe-taller/inicio#entregas";
        }
}
