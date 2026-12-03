package com.rescatevial.observacion;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "logging.level.root=ERROR")
class ObservacionTemporalTest {

    @Autowired WebApplicationContext contexto;
    @Autowired FilterChainProxy seguridad;

    @Test
    void soloAdministradoresPuedenConsultarElPanelYLaActividadExigeCsrf() throws Exception {
        var mvc = MockMvcBuilders.webAppContextSetup(contexto).addFilters(seguridad).build();
        var admin = sesion("admin", "ADMIN", "Administradora");
        var cliente = sesion("cliente", "CLIENT", "Nombre visible");
        String consulta = "/api/observacion-temporal/panel";
        String presencia = "/api/observacion-temporal/presencia";

        mvc.perform(get(consulta)).andExpect(status().is3xxRedirection());
        mvc.perform(get(consulta).session(cliente)).andExpect(status().isForbidden());
        mvc.perform(post(presencia).session(cliente)).andExpect(status().isForbidden());
        var pagina = mvc.perform(get("/acerca-de").session(cliente)).andExpect(status().isOk()).andReturn();
        String htmlCliente = pagina.getResponse().getContentAsString();
        assertTrue(htmlCliente.contains("data-presencia="));
        assertTrue(htmlCliente.contains("data-administradores="));
        assertTrue(htmlCliente.contains("data-acceso-chat"));
        assertFalse(htmlCliente.contains("data-panel="));
        CsrfToken token = (CsrfToken) pagina.getRequest().getAttribute(CsrfToken.class.getName());
        mvc.perform(post(presencia).session(cliente).header(token.getHeaderName(), token.getToken()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/observacion-temporal/administradores"))
                .andExpect(status().is3xxRedirection());
        mvc.perform(get("/api/observacion-temporal/administradores").session(cliente))
                .andExpect(jsonPath("$.length()").value(0));
        admin.setAttribute("inicialesUsuario", "XM");
        var paginaAdmin = mvc.perform(get("/acerca-de").session(admin)).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("data-panel="))).andReturn();
        CsrfToken tokenAdmin = (CsrfToken) paginaAdmin.getRequest().getAttribute(CsrfToken.class.getName());
        mvc.perform(post(presencia).session(admin).header(tokenAdmin.getHeaderName(), tokenAdmin.getToken()))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/observacion-temporal/administradores").session(cliente))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].iniciales").value("XM"))
                .andExpect(jsonPath("$[0].estado").value("CONECTADO"));
        mvc.perform(post(presencia).session(admin).param("pestana", "no valida!")
                        .header(tokenAdmin.getHeaderName(), tokenAdmin.getToken()))
                .andExpect(status().isBadRequest());
        mvc.perform(post(presencia).session(admin).param("pestana", "abc-123").param("salida", "true")
                        .header(tokenAdmin.getHeaderName(), tokenAdmin.getToken()))
                .andExpect(status().isNoContent());
        mvc.perform(get(consulta).session(admin)).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.personas[1].nombre").value("Nombre visible"))
                .andExpect(jsonPath("$.personas[1].conectado").value(true))
                .andExpect(jsonPath("$.personas[1].estado").value("CONECTADO"))
                .andExpect(jsonPath("$.personas[1].ultimaActividad").doesNotExist())
                .andExpect(jsonPath("$.conexiones").isArray());
    }

    @Test
    void conservaLaUltimaActividadYEliminaRegistrosDeMasDeUnDia(@TempDir Path directorio) throws Exception {
        Path archivo = directorio.resolve("presencia.properties");
        Properties datos = new Properties();
        datos.setProperty("anterior", Instant.now().minus(25, ChronoUnit.HOURS).toEpochMilli() + "\tAnterior");
        try (var salida = Files.newOutputStream(archivo)) {
            datos.store(salida, null);
        }
        var presencia = new PresenciaTemporal(archivo.toString(), new EventosConexiones());
        presencia.cargar();
        assertTrue(presencia.consultar().isEmpty());
        assertFalse(Files.readString(archivo).contains("anterior"));
        presencia.registrar("actual", "Persona actual", "PA", true, "p1", "s1", 0);
        assertTrue(presencia.consultar().getFirst().conectado());
        assertEquals(List.of(new PresenciaTemporal.Administrador("PA", PresenciaTemporal.Estado.CONECTADO)),
                presencia.administradoresConectados());
        presencia.guardarAlCerrar();

        var reinicio = new PresenciaTemporal(archivo.toString(), new EventosConexiones());
        reinicio.cargar();
        assertEquals("Persona actual", reinicio.consultar().getFirst().nombre());
        assertFalse(reinicio.consultar().getFirst().conectado());
        assertTrue(reinicio.administradoresConectados().isEmpty());
    }

    private MockHttpSession sesion(String cuenta, String rol, String nombre) {
        var sesion = new MockHttpSession();
        sesion.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(
                new UsernamePasswordAuthenticationToken(cuenta, "", List.of(new SimpleGrantedAuthority("ROLE_" + rol)))));
        sesion.setAttribute("nombreUsuario", nombre);
        sesion.setAttribute("usernameUsuario", cuenta);
        return sesion;
    }
}
