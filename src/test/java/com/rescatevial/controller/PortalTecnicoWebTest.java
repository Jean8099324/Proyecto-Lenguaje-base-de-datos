package com.rescatevial.controller;

import com.rescatevial.SecurityConfig;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"logging.level.root=ERROR", "browsersync.enabled=false"})
class PortalTecnicoWebTest {
    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy security;
    MockMvc mvc;

    @BeforeEach void preparar() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
    }

    MockHttpSession sesion(String... roles) {
        var session = new MockHttpSession();
        session.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(
                new UsernamePasswordAuthenticationToken("tecnico", "",
                        Arrays.stream(roles).map(r -> new SimpleGrantedAuthority("ROLE_" + r)).toList())));
        session.setAttribute("nombreUsuario", "Ana Técnica");
        return session;
    }

    @Test void inspectorVeSuPortalSinOpcionesAdministrativas() throws Exception {
        var respuesta = mvc.perform(get("/tecnico/inicio").session(sesion("INSPECTOR")))
                .andExpect(status().isOk()).andExpect(view().name("tecnico/inicio"))
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        assertTrue(respuesta.contains("Ana Técnica"));
        assertFalse(respuesta.contains("Panel administrativo"));
        assertFalse(respuesta.contains("href=\"/inspecciones\""));
        assertFalse(respuesta.contains("sec:authorize="));
    }

    @Test void administradorPuedeAbrirElPortalYVolverASuPanel() throws Exception {
        var html = mvc.perform(get("/tecnico/inicio").session(sesion("ADMIN")))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        assertTrue(html.contains("Panel administrativo"));
    }

    @Test void otrosRolesNoAccedenAlPortalTecnico() throws Exception {
        for (String rol : new String[]{"CLIENT", "GUEST", "MECANICO"}) {
            mvc.perform(get("/tecnico/inicio").session(sesion(rol))).andExpect(status().isForbidden());
        }
        mvc.perform(get("/tecnico/inicio")).andExpect(status().is3xxRedirection());
    }

    @Test void inspectorNoObtieneAccesoAOtrosModulos() throws Exception {
        for (String ruta : new String[]{"/dashboard", "/inspecciones", "/usuarios/listado",
                "/despacho", "/repuestos/listado", "/facturas/listado", "/cliente/inicio"}) {
            mvc.perform(get(ruta).session(sesion("INSPECTOR"))).andExpect(status().isForbidden());
        }
    }

    @Test void inicioRespetaElRolYConservaLaPrioridadExistente() throws Exception {
        String[][] casos = {{"INSPECTOR", "/tecnico/inicio"}, {"ADMIN", "/dashboard"},
                {"CLIENT", "/cliente/inicio"}, {"OPERADOR_DE_GRUA", "/grua/servicios"},
                {"SERVICIO_CLIENTE", "/despacho"}, {"GUEST", "/error/403"}};
        for (String[] caso : casos) {
            mvc.perform(get("/login").session(sesion(caso[0])))
                    .andExpect(redirectedUrl(caso[1]));
        }
        var auth = ((SecurityContextImpl) sesion("ADMIN", "INSPECTOR")
                .getAttribute("SPRING_SECURITY_CONTEXT")).getAuthentication();
        assertEquals("/dashboard", SecurityConfig.paginaInicio(auth));
        mvc.perform(get("/tecnico").session(sesion("INSPECTOR")))
                .andExpect(redirectedUrl("/tecnico/inicio"));
    }

    @Test void servicioAlClienteNoEntraAAdministracion() throws Exception {
        for (String ruta : new String[]{"/dashboard", "/usuarios/listado", "/usuarios/roles", "/personal",
                "/configuracion", "/talleres", "/unidades", "/facturas/listado", "/tecnico/inicio"}) {
            mvc.perform(get(ruta).session(sesion("SERVICIO_CLIENTE"))).andExpect(status().isForbidden());
        }
    }
}
