package com.rescatevial.controller;

import com.rescatevial.service.GitHubEmailVerificationService;
import com.rescatevial.service.GitHubOAuth2UserService;
import com.rescatevial.service.UsuarioService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/registro/github")
public class RegistroClienteGithubController {
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern CODE = Pattern.compile("^[0-9]{6}$");
    private final GitHubEmailVerificationService verificacion;
    private final UsuarioService usuarios;

    public RegistroClienteGithubController(GitHubEmailVerificationService verificacion, UsuarioService usuarios) {
        this.verificacion = verificacion;
        this.usuarios = usuarios;
    }

    @GetMapping
    public String formulario(Authentication authentication, HttpSession session, Model model) {
        if (!esRegistroPendiente(authentication)) return "redirect:/login";
        OAuth2User github = (OAuth2User) authentication.getPrincipal();
        model.addAttribute("githubLogin", github.getAttribute("login"));
        model.addAttribute("correo", verificacion.correoPendiente(session));
        model.addAttribute("codigoEnviado", verificacion.correoPendiente(session) != null);
        return "auth/github-registration";
    }

    @PostMapping("/enviar-codigo")
    public String enviarCodigo(Authentication authentication, HttpSession session,
                               @RequestParam String correo, RedirectAttributes redirect) {
        if (!esRegistroPendiente(authentication)) return "redirect:/login";
        String email = correo == null ? "" : correo.trim();
        if (email.length() > 150 || !EMAIL.matcher(email).matches()) {
            redirect.addFlashAttribute("errorRegistroGithub", "Escribe un correo electrónico válido.");
            return "redirect:/registro/github";
        }
        try {
            verificacion.enviar(session, email);
            redirect.addFlashAttribute("mensajeCodigo", "Enviamos un código de 6 dígitos a " + email + ".");
        } catch (IllegalArgumentException exception) {
            redirect.addFlashAttribute("errorRegistroGithub", exception.getMessage());
        } catch (RuntimeException exception) {
            redirect.addFlashAttribute("errorRegistroGithub", "No pudimos enviar el código. Inténtalo nuevamente.");
        }
        return "redirect:/registro/github";
    }

    @PostMapping("/verificar")
    public String verificar(Authentication authentication, HttpSession session,
                            @RequestParam String correo, @RequestParam String codigo,
                            HttpServletRequest request, HttpServletResponse response, Model model,
                            RedirectAttributes redirect) {
        if (!esRegistroPendiente(authentication)) return "redirect:/login";
        OAuth2User github = (OAuth2User) authentication.getPrincipal();
        if (codigo == null || !CODE.matcher(codigo.trim()).matches()) {
            model.addAttribute("errorRegistroGithub", "El código debe tener 6 dígitos.");
            return mostrarFormulario(github, session, model);
        }
        try {
            String emailVerificado = verificacion.verificar(session, correo, codigo);
            String username = (String) github.getAttribute("localUsername");
            // El nombre público del perfil de GitHub se entrega sin pedir permisos adicionales.
            String[] nombre = GitHubOAuth2UserService.nombreYApellidos(github.getAttribute("name"));
            var customer = usuarios.registrarClienteOAuth(username, nombre[0], nombre[1], nombre[2], emailVerificado);
            var attributes = new java.util.HashMap<String, Object>(github.getAttributes());
            attributes.put("localUsername", customer.getUsername());
            var principal = new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_CLIENT")), attributes, "localUsername");
            var clientAuthentication = new OAuth2AuthenticationToken(principal,
                    List.of(new SimpleGrantedAuthority("ROLE_CLIENT")), "github");
            var context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(clientAuthentication);
            SecurityContextHolder.setContext(context);
            new HttpSessionSecurityContextRepository().saveContext(context, request, response);
            GitHubOAuth2UserService.installProfileInSession(customer.getUsername(), customer.getNombre(),
                    customer.getPrimerApellido(), customer.getSegundoApellido());
            verificacion.clear(session);
            redirect.addFlashAttribute("mensajeExito", "Correo verificado. Tu perfil de cliente quedó creado.");
            return "redirect:/cliente/inicio";
        } catch (IllegalArgumentException exception) {
            model.addAttribute("errorRegistroGithub", exception.getMessage());
            return mostrarFormulario(github, session, model);
        }
    }

    private String mostrarFormulario(OAuth2User github, HttpSession session, Model model) {
        model.addAttribute("githubLogin", github.getAttribute("login"));
        model.addAttribute("correo", verificacion.correoPendiente(session));
        model.addAttribute("codigoEnviado", verificacion.correoPendiente(session) != null);
        return "auth/github-registration";
    }

    private static boolean esRegistroPendiente(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_GITHUB_PENDING".equals(authority.getAuthority()));
    }
}
