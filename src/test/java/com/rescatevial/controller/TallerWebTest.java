package com.rescatevial.controller;

import com.rescatevial.domain.*;
import com.rescatevial.service.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.test.web.servlet.*;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.csrf.CsrfToken;
import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"logging.level.root=ERROR", "logging.level.org.springframework=ERROR"})
class TallerWebTest {
    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy security;
    @MockitoBean TallerService talleres;
    @MockitoBean IncidenteService incidentes;
    @MockitoBean UsuarioService usuarios;
    @MockitoBean EstadoService estados;
    @MockitoBean DatoContactoService datos;
    MockMvc mvc;
    Taller taller;
    @BeforeEach void setup() {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        taller = new Taller(); taller.setId(4L); taller.setNombreTaller("Taller Central");
        taller.setIdProvincia(1L); taller.setIdCanton(2L); taller.setIdDistrito(3L);
        taller.setNombreEstado("ACTIVO"); taller.setNombreProvincia("Heredia");
        when(talleres.listar()).thenReturn(List.of(taller));
        when(talleres.buscar(4L)).thenReturn(Optional.of(taller));
        when(incidentes.talleres(null)).thenReturn(List.of(taller));
    }
    MockHttpSession session(String role) {
        var s = new MockHttpSession();
        s.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(
                new UsernamePasswordAuthenticationToken("admin", "", List.of(new SimpleGrantedAuthority("ROLE_" + role)))));
        s.setAttribute("nombreUsuario", "Administrador");
        s.setAttribute("usernameUsuario", "admin");
        return s;
    }
    String html(MvcResult result) throws Exception {
        return result.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
    }
    @Test void renderizaListadoFormularioYEdicion() throws Exception {
        var s = session("ADMIN");
        assertTrue(html(mvc.perform(get("/talleres").session(s)).andExpect(status().isOk()).andReturn()).contains("Taller Central"));
        for (String ruta : List.of("/talleres/nuevo", "/talleres/modificar/4")) {
            String pagina = html(mvc.perform(get(ruta).session(s)).andExpect(status().isOk()).andReturn());
            for (String campo : List.of("nombreTaller", "idProvincia", "idCanton", "idDistrito", "_csrf"))
                assertTrue(pagina.contains("name=\"" + campo + "\""), campo);
        }
        when(talleres.listar()).thenReturn(List.of());
        assertTrue(html(mvc.perform(get("/talleres").session(s)).andReturn()).contains("No hay talleres registrados"));
    }
    @Test void protegeAdministracionYExigeCsrf() throws Exception {
        mvc.perform(get("/talleres").session(session("CLIENT"))).andExpect(status().isForbidden()).andExpect(forwardedUrl("/error/403"));
        mvc.perform(post("/talleres/desactivar/4").session(session("ADMIN"))).andExpect(status().isForbidden()).andExpect(forwardedUrl("/error/403"));
        verify(talleres, never()).desactivar(any());
    }
    @Test void validaFormularioYGuardaConCsrf() throws Exception {
        var s = session("ADMIN");
        var result = mvc.perform(get("/talleres/nuevo").session(s)).andReturn();
        CsrfToken token = (CsrfToken) result.getRequest().getAttribute(CsrfToken.class.getName());
        mvc.perform(post("/talleres/guardar").session(s).param(token.getParameterName(), token.getToken())
                .param("nombreTaller", "")).andExpect(status().isOk()).andExpect(model().attributeHasFieldErrors("taller", "nombreTaller"));
        verify(talleres, never()).guardar(any());
        mvc.perform(post("/talleres/guardar").session(s).param(token.getParameterName(), token.getToken())
                .param("nombreTaller", "Central").param("idProvincia", "1").param("idCanton", "2")
                .param("idDistrito", "3").param("idEstado", "1")).andExpect(redirectedUrl("/talleres"));
        verify(talleres).guardar(argThat(t -> t.getNombreTaller().equals("Central") && t.getIdDistrito().equals(3L)));
    }
    @Test void renderizaSelectorYDetalleDelTallerEnIncidentes() throws Exception {
        var s = session("ADMIN");
        Incidente i = new Incidente(); i.setId(1L); i.setIdVehiculo(5L); i.setIdTaller(4L); i.setNombreTaller("Taller Central");
        when(incidentes.listarPagina(1, 10)).thenReturn(new IncidenteService.IncidentesPaginados(List.of(i), 1, 1, 1));
        String listado = html(mvc.perform(get("/incidentes/listado").session(s)).andExpect(status().isOk()).andReturn());
        assertTrue(listado.contains("name=\"idTaller\"")); assertTrue(listado.contains("Taller Central"));
        when(incidentes.buscarDetalle(1L)).thenReturn(Optional.of(i));
        when(incidentes.taller(4L)).thenReturn(Optional.of(taller));
        String detalle = html(mvc.perform(get("/incidentes/detalle/1").session(s)).andExpect(status().isOk()).andReturn());
        assertTrue(detalle.contains("Taller Central")); assertTrue(detalle.contains("Heredia"));
        when(incidentes.buscar(1L)).thenReturn(Optional.of(i));
        when(incidentes.talleres(4L)).thenReturn(List.of(taller));
        String editar = html(mvc.perform(get("/incidentes/modificar/1").session(s)).andExpect(status().isOk()).andReturn());
        assertTrue(editar.contains("name=\"idTaller\"")); assertTrue(editar.contains("Taller Central"));
    }
}
