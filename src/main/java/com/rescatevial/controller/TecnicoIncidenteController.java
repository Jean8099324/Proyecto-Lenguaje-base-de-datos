package com.rescatevial.controller;

import com.rescatevial.domain.Incidente;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.UsuarioService;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/tecnico/incidentes")
public class TecnicoIncidenteController {
    private final IncidenteService incidenteService;
    private final UsuarioService usuarioService;

    public TecnicoIncidenteController(
            IncidenteService incidenteService,
            UsuarioService usuarioService) {
        this.incidenteService = incidenteService;
        this.usuarioService = usuarioService;
    }

    @GetMapping({"", "/"})
    public String listar(Model model, Authentication authentication) {
        var responsable = usuarioService.getUsuarioPorUsername(authentication.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "No fue posible identificar al técnico autenticado."));
        model.addAttribute(
                "incidentes",
                incidenteService.listarAsignadosA(responsable.getId()));
        return "tecnico/incidentes/listado";
    }
}
