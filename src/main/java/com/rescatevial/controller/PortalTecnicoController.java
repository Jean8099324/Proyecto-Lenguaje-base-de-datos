package com.rescatevial.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/** Inicio del portal de campo. Las asignaciones se incorporan en la siguiente etapa. */
@Controller
@RequestMapping("/tecnico")
public class PortalTecnicoController {
    @GetMapping({"", "/"})
    public String portal() {
        return "redirect:/tecnico/inicio";
    }

    @GetMapping("/inicio")
    public String inicio() {
        return "tecnico/inicio";
    }
}
