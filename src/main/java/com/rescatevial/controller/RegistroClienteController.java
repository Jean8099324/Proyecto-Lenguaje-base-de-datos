package com.rescatevial.controller;

import com.rescatevial.domain.RegistroCliente;
import com.rescatevial.domain.RegistroClientePendiente;
import com.rescatevial.service.UsuarioService;
import com.rescatevial.service.VerificacionCorreoService;
import jakarta.servlet.http.HttpSession;
import jakarta.validation.Valid;
import java.util.regex.Pattern;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/registro")
public class RegistroClienteController {
    static final String FLUJO = "clientRegistration";
    static final String PENDIENTE = FLUJO + ".pendiente";
    private static final Pattern CODE = Pattern.compile("^[0-9]{6}$");

    private final UsuarioService usuarioService;
    private final VerificacionCorreoService verificacion;

    public RegistroClienteController(UsuarioService usuarioService, VerificacionCorreoService verificacion) {
        this.usuarioService = usuarioService;
        this.verificacion = verificacion;
    }

    @GetMapping
    public String formulario(@ModelAttribute("registro") RegistroCliente registro) {
        return "auth/client-registration";
    }

    /** Valida el formulario y envía un código al correo; la cuenta se crea al verificarlo. */
    @PostMapping
    public String registrar(@Valid @ModelAttribute("registro") RegistroCliente registro,
                            BindingResult errores, HttpSession session, RedirectAttributes redirect) {
        if (errores.hasErrors()) {
            return mostrarFormulario(registro);
        }
        try {
            RegistroClientePendiente pendiente = usuarioService.prepararRegistroPublico(registro);
            // El límite de envíos se conserva aunque se reenvíe el formulario con otros datos.
            verificacion.enviar(session, FLUJO, pendiente.correo());
            session.setAttribute(PENDIENTE, pendiente);
            redirect.addFlashAttribute("mensajeCodigo", "Enviamos un código de 6 dígitos a " + pendiente.correo() + ".");
            return "redirect:/registro/verificar";
        } catch (IllegalArgumentException exception) {
            errores.reject("registro", exception.getMessage());
            return mostrarFormulario(registro);
        } catch (RuntimeException exception) {
            errores.reject("registro", "No pudimos enviar el código de verificación. Inténtalo nuevamente.");
            return mostrarFormulario(registro);
        }
    }

    @GetMapping("/verificar")
    public String verificacion(HttpSession session, Model model) {
        RegistroClientePendiente pendiente = pendiente(session);
        if (pendiente == null) return "redirect:/registro";
        model.addAttribute("correo", pendiente.correo());
        return "auth/client-verification";
    }

    @PostMapping("/verificar")
    public String verificar(@RequestParam(required = false) String codigo, HttpSession session,
                            RedirectAttributes redirect) {
        RegistroClientePendiente pendiente = pendiente(session);
        if (pendiente == null) return "redirect:/registro";
        if (codigo == null || !CODE.matcher(codigo.trim()).matches()) {
            redirect.addFlashAttribute("errorVerificacion", "El código debe tener 6 dígitos.");
            return "redirect:/registro/verificar";
        }
        try {
            verificacion.verificar(session, FLUJO, pendiente.correo(), codigo);
        } catch (IllegalArgumentException exception) {
            redirect.addFlashAttribute("errorVerificacion", exception.getMessage());
            return "redirect:/registro/verificar";
        }
        session.removeAttribute(PENDIENTE);
        try {
            usuarioService.registrarClientePublico(pendiente);
            return "redirect:/login?registered=true";
        } catch (IllegalArgumentException | IllegalStateException exception) {
            redirect.addFlashAttribute("errorRegistro", exception.getMessage());
            return "redirect:/registro";
        }
    }

    @PostMapping("/reenviar")
    public String reenviar(HttpSession session, RedirectAttributes redirect) {
        RegistroClientePendiente pendiente = pendiente(session);
        if (pendiente == null) return "redirect:/registro";
        try {
            verificacion.enviar(session, FLUJO, pendiente.correo());
            redirect.addFlashAttribute("mensajeCodigo", "Enviamos un código nuevo a " + pendiente.correo() + ".");
        } catch (IllegalArgumentException exception) {
            redirect.addFlashAttribute("errorVerificacion", exception.getMessage());
        } catch (RuntimeException exception) {
            redirect.addFlashAttribute("errorVerificacion", "No pudimos enviar el código. Inténtalo nuevamente.");
        }
        return "redirect:/registro/verificar";
    }

    @PostMapping("/cancelar")
    public String cancelar(HttpSession session) {
        session.removeAttribute(PENDIENTE);
        verificacion.clear(session, FLUJO);
        return "redirect:/registro";
    }

    private static RegistroClientePendiente pendiente(HttpSession session) {
        return session.getAttribute(PENDIENTE) instanceof RegistroClientePendiente pendiente ? pendiente : null;
    }

    private static String mostrarFormulario(RegistroCliente registro) {
        registro.setPassword(null);
        registro.setConfirmacion(null);
        return "auth/client-registration";
    }
}
