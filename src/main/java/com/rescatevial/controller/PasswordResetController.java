package com.rescatevial.controller;

import com.rescatevial.service.PasswordResetService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class PasswordResetController {
    private static final Logger log = LoggerFactory.getLogger(PasswordResetController.class);
    private final PasswordResetService passwordResetService;
    private final String publicUrl;

    public PasswordResetController(PasswordResetService passwordResetService,
                                   @Value("${app.public-url}") String publicUrl) {
        this.passwordResetService = passwordResetService;
        this.publicUrl = publicUrl;
    }

    @GetMapping("/recuperar-contrasena")
    public String formularioSolicitud() {
        return "auth/password-recovery-request";
    }

    @PostMapping("/recuperar-contrasena")
    public String solicitar(@RequestParam String correo) {
        try {
            passwordResetService.solicitarRestablecimiento(correo, urlPublica());
        } catch (Exception exception) {
            log.error("No se pudo enviar el correo de restablecimiento", exception);
        }
        // La respuesta es igual aunque el correo no exista para proteger las cuentas registradas.
        return "redirect:/recuperar-contrasena?sent=true";
    }

    @GetMapping("/restablecer-contrasena")
    public String formularioRestablecimiento(@RequestParam(required = false) String token, Model model) {
        boolean tokenValido = passwordResetService.tokenValido(token);
        model.addAttribute("token", token);
        model.addAttribute("tokenValido", tokenValido);
        return "auth/password-reset";
    }

    @PostMapping("/restablecer-contrasena")
    public String restablecer(@RequestParam String token, @RequestParam String password,
                              @RequestParam String confirmacion, Model model) {
        try {
            passwordResetService.restablecerContrasena(token, password, confirmacion);
            return "redirect:/login?passwordChanged=true";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("token", token);
            model.addAttribute("tokenValido", passwordResetService.tokenValido(token));
            model.addAttribute("error", exception.getMessage());
            return "auth/password-reset";
        }
    }

    /**
     * El enlace se arma solo con la URL configurada. Usar el encabezado Host de la petición
     * permitiría que un atacante enviara a la víctima un enlace válido hacia otro dominio.
     */
    private String urlPublica() {
        return publicUrl.replaceAll("/+$", "");
    }
}
