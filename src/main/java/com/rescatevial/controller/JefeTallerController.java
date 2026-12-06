package com.rescatevial.controller;

import com.rescatevial.domain.JefeTaller;
import com.rescatevial.domain.IncidenteTaller;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import com.rescatevial.service.JefeTallerService;
import java.sql.SQLException;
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

    public JefeTallerController(
            JefeTallerService jefeTallerService,
            UsuarioRepository usuarioRepository) {

        this.jefeTallerService = jefeTallerService;
        this.usuarioRepository = usuarioRepository;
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
                "totalHistorial", historial.size());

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
}