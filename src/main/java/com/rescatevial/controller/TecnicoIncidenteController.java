package com.rescatevial.controller;

import java.math.BigDecimal;

import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.UsuarioService;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/tecnico/incidentes")
public class TecnicoIncidenteController {

    private static final Logger log = LoggerFactory.getLogger(TecnicoIncidenteController.class);

    private final IncidenteService incidenteService;
    private final UsuarioService usuarioService;

    public TecnicoIncidenteController(
            IncidenteService incidenteService,
            UsuarioService usuarioService) {

        this.incidenteService = incidenteService;
        this.usuarioService = usuarioService;
    }

    /*
     * LISTAR INCIDENTES ASIGNADOS AL TECNICO VIAL
     */

    @GetMapping({ "", "/" })
    public String listar(
            Model model,
            Authentication authentication) {

        var responsable = usuarioService
                .getUsuarioPorUsername(authentication.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "No fue posible identificar al técnico autenticado."));

        model.addAttribute(
                "incidentes",
                incidenteService.listarAsignadosA(responsable.getId()));

        return "tecnico/incidentes/listado";
    }

    /*
     * INICIAR DESPLAZAMIENTO DEL TECNICO VIAL
     *
     * DESCRIPCION:
     * REGISTRA EL KILOMETRAJE INICIAL DE LA UNIDAD
     * Y EJECUTA EL PROCEDIMIENTO ALMACENADO EN ORACLE.
     *
     * EL RESPONSABLE SE OBTIENE DE LA SESION AUTENTICADA.
     */

    @PostMapping("/{id}/iniciar-desplazamiento")
    public String iniciarDesplazamiento(
            @PathVariable("id") Long idIncidente,
            @RequestParam(value = "kilometrajeInicial", required = false) BigDecimal kilometrajeInicial,
            Authentication authentication,
            RedirectAttributes redirectAttributes) {

        // IDENTIFICAR AL TECNICO AUTENTICADO

        var responsable = usuarioService
                .getUsuarioPorUsername(authentication.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "No fue posible identificar al técnico autenticado."));

        try {

            // VALIDAR KILOMETRAJE INICIAL

            if (kilometrajeInicial == null
                    || kilometrajeInicial.signum() < 0) {

                throw new IllegalArgumentException(
                        "Ingrese un kilometraje inicial válido.");
            }

            // EJECUTAR EL PROCEDIMIENTO ALMACENADO

            incidenteService.iniciarDesplazamiento(
                    idIncidente,
                    responsable.getId(),
                    kilometrajeInicial);

            // MOSTRAR MENSAJE DE CONFIRMACION

            redirectAttributes.addFlashAttribute(
                    "success",
                    "Desplazamiento iniciado correctamente.");

        } catch (IllegalArgumentException e) {

            // MOSTRAR ERROR DE VALIDACION

            redirectAttributes.addFlashAttribute(
                    "error",
                    e.getMessage());

        } catch (Exception e) {

            // REGISTRAR ERROR EN LA CONSOLA DEL SERVIDOR

            log.error(
                    "Error al iniciar el desplazamiento del incidente {}",
                    idIncidente,
                    e);

            redirectAttributes.addFlashAttribute(
                    "error",
                    "No fue posible iniciar el desplazamiento. "
                            + "Verifique el estado del incidente "
                            + "y la asignación de la unidad.");
        }

        // REGRESAR AL LISTADO DE INCIDENTES

        return "redirect:/tecnico/incidentes";
    }
}