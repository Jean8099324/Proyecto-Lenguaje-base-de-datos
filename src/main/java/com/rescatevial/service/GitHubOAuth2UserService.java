package com.rescatevial.service;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.userinfo.DefaultOAuth2UserService;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/** Register only the public GitHub identifier and map returning users to their customer profile. */
@Service
public class GitHubOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {
    private static final String PENDING = "ROLE_GITHUB_PENDING";
    private final UsuarioService usuarios;
    private final DefaultOAuth2UserService delegate = new DefaultOAuth2UserService();

    public GitHubOAuth2UserService(UsuarioService usuarios) {
        this.usuarios = usuarios;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest request) throws OAuth2AuthenticationException {
        OAuth2User github = delegate.loadUser(request);
        String login = github.getAttribute("login");
        Object githubId = github.getAttribute("id");
        if (login == null || login.isBlank() || githubId == null || !String.valueOf(githubId).matches("[0-9]+")) {
            throw new OAuth2AuthenticationException(new OAuth2Error("github_login_missing"));
        }
        String localUsername = "github-" + githubId;

        var activeCustomer = usuarios.getUsuarioActivoParaOAuth(localUsername)
                .filter(user -> "CLIENTE".equalsIgnoreCase(user.getTipoUsuarioNombre()));
        var existing = usuarios.getUsuarioPorUsername(localUsername);
        if (existing.isPresent() && activeCustomer.isEmpty()) {
            throw new OAuth2AuthenticationException(new OAuth2Error("github_username_unavailable"));
        }

        var attributes = new HashMap<String, Object>(github.getAttributes());
        if (activeCustomer.isPresent()) {
            var customer = activeCustomer.get();
            if (customer.getPassword() != null && !customer.getPassword().isBlank()) {
                throw new OAuth2AuthenticationException(new OAuth2Error("github_username_unavailable"));
            }
            if (usuarios.tieneCorreoVerificadoOAuth(customer.getId())) {
                attributes.put("localUsername", customer.getUsername());
                installProfileInSession(customer.getUsername(), customer.getNombre(), customer.getPrimerApellido(), customer.getSegundoApellido());
                return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority("ROLE_CLIENT")), attributes, "localUsername");
            }
        }
        attributes.put("localUsername", localUsername);
        return new DefaultOAuth2User(List.of(new SimpleGrantedAuthority(PENDING)), attributes, "localUsername");
    }

    /**
     * Separa el nombre público de GitHub en {nombre, primer apellido, segundo apellido}
     * según la convención costarricense: las dos últimas palabras son los apellidos.
     * Solo se usa si trae nombre y al menos un apellido; si no, los tres quedan en blanco
     * para que la persona los complete en "Mis datos".
     */
    public static String[] nombreYApellidos(String nombreGithub) {
        String limpio = nombreGithub == null ? "" : nombreGithub.trim().replaceAll("\\s+", " ");
        String[] partes = limpio.isEmpty() ? new String[0] : limpio.split(" ");
        return switch (partes.length) {
            case 0, 1 -> new String[]{null, null, null};
            case 2 -> new String[]{recortar(partes[0]), recortar(partes[1]), null};
            default -> new String[]{
                    recortar(String.join(" ", java.util.Arrays.copyOf(partes, partes.length - 2))),
                    recortar(partes[partes.length - 2]),
                    recortar(partes[partes.length - 1])};
        };
    }

    /** Las columnas de nombre y apellidos admiten 100 caracteres. */
    private static String recortar(String valor) {
        return valor == null ? null : valor.substring(0, Math.min(100, valor.length()));
    }

    public static void installProfileInSession(String username, String name, String firstSurname, String secondSurname) {
        var requestAttributes = RequestContextHolder.getRequestAttributes();
        if (!(requestAttributes instanceof ServletRequestAttributes servlet)) return;
        var session = servlet.getRequest().getSession();
        String fullName = java.util.stream.Stream.of(name, firstSurname, secondSurname)
                .filter(value -> value != null && !value.isBlank())
                .collect(java.util.stream.Collectors.joining(" "));
        String initials = java.util.stream.Stream.of(name, firstSurname)
                .filter(value -> value != null && !value.isBlank())
                .map(value -> value.substring(0, 1).toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.joining());
        session.setAttribute("nombreUsuario", fullName);
        session.setAttribute("usernameUsuario", username);
        session.setAttribute("inicialesUsuario", initials);
    }
}
