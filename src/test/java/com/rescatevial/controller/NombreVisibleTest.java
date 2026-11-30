package com.rescatevial.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.rescatevial.domain.Usuario;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;

/** Qué nombre se muestra en el saludo y la barra superior del portal. */
class NombreVisibleTest {
    private final List<SimpleGrantedAuthority> cliente = List.of(new SimpleGrantedAuthority("ROLE_CLIENT"));
    private final OAuth2AuthenticationToken github = new OAuth2AuthenticationToken(new DefaultOAuth2User(cliente,
            Map.of("localUsername", "github-1", "login", "antoniocrtob-cyber"), "localUsername"), cliente, "github");

    private Usuario usuario(String nombre, String username) {
        Usuario u = new Usuario();
        u.setNombre(nombre);
        u.setUsername(username);
        return u;
    }

    @Test
    void usaElNombreSiExiste() {
        assertEquals("Antonio", ClienteInicioController.nombreVisible(github, usuario("Antonio", "github-1")));
    }

    @Test
    void sinNombreUsaElUsuarioDeGithub() {
        assertEquals("antoniocrtob-cyber", ClienteInicioController.nombreVisible(github, usuario(null, "github-1")));
        assertEquals("antoniocrtob-cyber", ClienteInicioController.nombreVisible(github, usuario("  ", "github-1")));
    }

    @Test
    void sinNombreNiGithubUsaElUsuarioDelSistema() {
        var normal = new UsernamePasswordAuthenticationToken("ana", "", cliente);
        assertEquals("ana", ClienteInicioController.nombreVisible(normal, usuario(null, "ana")));
    }
}
