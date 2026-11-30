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
