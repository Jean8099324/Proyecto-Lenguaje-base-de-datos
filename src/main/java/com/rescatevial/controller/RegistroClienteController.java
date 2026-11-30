package com.rescatevial.controller;

import com.rescatevial.domain.RegistroCliente;
import com.rescatevial.service.UsuarioService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

@Controller
@RequestMapping("/registro")
public class RegistroClienteController {
    private final UsuarioService usuarioService;

    public RegistroClienteController(UsuarioService usuarioService) {
        this.usuarioService = usuarioService;
    }

    @GetMapping
    public String formulario(@ModelAttribute("registro") RegistroCliente registro) {
        return "auth/client-registration";
    }

    @PostMapping
    public String registrar(@Valid @ModelAttribute("registro") RegistroCliente registro,
                            BindingResult errores) {
        if (errores.hasErrors()) {
            registro.setPassword(null);
            registro.setConfirmacion(null);
            return "auth/client-registration";
        }
        try {
            usuarioService.registrarClientePublico(registro);
            return "redirect:/login?registered=true";
        } catch (IllegalArgumentException | IllegalStateException exception) {
            errores.reject("registro", exception.getMessage());
            registro.setPassword(null);
            registro.setConfirmacion(null);
            return "auth/client-registration";
        }
    }
}
