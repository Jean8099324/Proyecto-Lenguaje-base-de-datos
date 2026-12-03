package com.rescatevial.chat;

import com.rescatevial.domain.Rol;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "logging.level.root=ERROR")
class ChatTest {

    @Autowired WebApplicationContext contexto;
    @Autowired FilterChainProxy seguridad;
    @MockitoBean UsuarioRepository usuarios;
    @Autowired ChatController chat;

    @Test
    void permiteEnviarYResponderSoloEntreParticipantes() throws Exception {
        Usuario administrador = usuario(100, "operador", "ADMIN");
        Usuario cliente = usuario(101, "cliente", "CLIENT");
        Usuario otro = usuario(102, "otro", "CLIENT");
        for (Usuario usuario : List.of(administrador, cliente, otro)) {
            when(usuarios.findById(usuario.getId())).thenReturn(Optional.of(usuario));
            when(usuarios.findByUsernameAndActivoTrue(usuario.getUsername())).thenReturn(Optional.of(usuario));
        }
        var mvc = MockMvcBuilders.webAppContextSetup(contexto).addFilters(seguridad).build();
        var sesionCliente = sesion("cliente", "CLIENT");
        var sesionAdmin = sesion("operador", "ADMIN");
        var sesionOtro = sesion("otro", "CLIENT");

        mvc.perform(get("/api/chat/bandeja")).andExpect(status().is3xxRedirection());
        var clientePagina = mvc.perform(get("/chat").session(sesionCliente))
                .andExpect(status().isOk()).andExpect(content().string(containsString("data-api=\"/api/chat\"")))
                .andReturn();
        var adminPagina = mvc.perform(get("/chat").session(sesionAdmin)).andExpect(status().isOk())
                .andExpect(header().string("X-Frame-Options", "SAMEORIGIN")).andReturn();
        var csrfCliente = (CsrfToken) clientePagina.getRequest().getAttribute(CsrfToken.class.getName());
        var csrfAdmin = (CsrfToken) adminPagina.getRequest().getAttribute(CsrfToken.class.getName());
        mvc.perform(get("/api/chat/contacto").param("cuenta", "otro").session(sesionCliente))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/chat/contacto").param("cuenta", "operador").session(sesionCliente))
                .andExpect(jsonPath("$.id").value(100));

        String mensaje = "{\"texto\":\"Necesito ayuda\",\"solicitud\":\"" + UUID.randomUUID() + "\"}";
        mvc.perform(post("/api/chat/mensajes/100").session(sesionCliente)
                .contentType("application/json").content(mensaje)).andExpect(status().isForbidden());
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/chat/mensajes/100").session(sesionCliente)
                    .header(csrfCliente.getHeaderName(), csrfCliente.getToken())
                    .contentType("application/json").content(mensaje)).andExpect(status().isNoContent());
        }
        mvc.perform(get("/api/chat/bandeja").session(sesionAdmin))
                .andExpect(jsonPath("$[0].contacto").value(101))
                .andExpect(jsonPath("$[0].recibido").value(true))
                .andExpect(jsonPath("$[0].zumbido").value(false));
        mvc.perform(get("/api/chat/bandeja").session(sesionCliente))
                .andExpect(jsonPath("$[0].recibido").value(false));
        mvc.perform(get("/api/chat/mensajes/101").session(sesionAdmin))
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].texto").value("Necesito ayuda"))
                .andExpect(jsonPath("$[0].propio").value(false));
        mvc.perform(get("/api/chat/mensajes/100").session(sesionOtro)).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/api/chat/bandeja").session(sesionOtro)).andExpect(jsonPath("$.length()").value(0));

        mvc.perform(post("/api/chat/mensajes/101").session(sesionAdmin)
                .header(csrfAdmin.getHeaderName(), csrfAdmin.getToken()).contentType("application/json")
                .content("{\"texto\":\"Te ayudo\",\"solicitud\":\"" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/chat/mensajes/100").session(sesionCliente))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].texto").value("Te ayudo"))
                .andExpect(jsonPath("$[1].zumbido").value(false));

        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/chat/mensajes/100").session(sesionCliente)
                    .header(csrfCliente.getHeaderName(), csrfCliente.getToken()).contentType("application/json")
                    .content("{\"zumbido\":true,\"solicitud\":\"" + UUID.randomUUID() + "\"}"))
                    .andExpect(i == 0 ? status().isNoContent() : status().isTooManyRequests());
        }
        mvc.perform(get("/api/chat/mensajes/101").session(sesionAdmin))
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[2].zumbido").value(true))
                .andExpect(jsonPath("$[2].propio").value(false));
        mvc.perform(get("/api/chat/mensajes/100").session(sesionOtro)).andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void listaSoloLosContactosPermitidos() throws Exception {
        Usuario administrador = usuario(200, "admin-lista", "ADMIN");
        Usuario otroAdmin = usuario(201, "admin-dos", "ADMIN");
        Usuario cliente = usuario(202, "cliente-lista", "CLIENT");
        Usuario empleado = usuario(203, "empleado-lista", "USER");
        List<Usuario> todos = List.of(administrador, otroAdmin, cliente, empleado);
        when(usuarios.findByActivoTrue()).thenReturn(todos);
        for (Usuario usuario : todos) {
            when(usuarios.findByUsernameAndActivoTrue(usuario.getUsername())).thenReturn(Optional.of(usuario));
            when(usuarios.findRolesByUserId(usuario.getId())).thenReturn(List.copyOf(usuario.getRoles()));
        }
        chat.refrescarCandidatos();
        var mvc = MockMvcBuilders.webAppContextSetup(contexto).addFilters(seguridad).build();

        mvc.perform(get("/api/chat/contactos")).andExpect(status().is3xxRedirection());
        mvc.perform(get("/api/chat/contactos").session(sesion("admin-lista", "ADMIN")))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value(201))
                .andExpect(jsonPath("$[0].equipo").value(true))
                .andExpect(jsonPath("$[1].id").value(202))
                .andExpect(jsonPath("$[1].equipo").value(false));
        mvc.perform(get("/api/chat/contactos").session(sesion("cliente-lista", "CLIENT")))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[*].id", org.hamcrest.Matchers.containsInAnyOrder(200, 201)));
    }

    @Test
    void conservaMensajesYRecuperaLosAnteriores(@TempDir Path dir) throws Exception {
        String ruta = dir.resolve("mensajes").toString();
        var repositorio = new ChatRepository(ruta);
        var ana = new ChatRepository.Contacto(1, "Ana");
        var beto = new ChatRepository.Contacto(2, "Beto");
        for (int i = 1; i <= 51; i++) {
            repositorio.enviar(ana, beto, "Mensaje " + i, UUID.randomUUID(), false);
        }
        repositorio.cerrar();
        var reabierto = new ChatRepository(ruta);
        var recientes = reabierto.mensajes(2, 1, Long.MAX_VALUE);
        assertEquals(50, recientes.size());
        assertEquals("Mensaje 51", recientes.getLast().texto());
        assertEquals("Mensaje 1", reabierto.mensajes(2, 1, recientes.getFirst().id()).getFirst().texto());
        assertTrue(reabierto.mensajes(3, 1, Long.MAX_VALUE).isEmpty());
    }

    private static Usuario usuario(long id, String cuenta, String permiso) {
        var usuario = new Usuario();
        usuario.setId(id);
        usuario.setUsername(cuenta);
        usuario.setNombre(cuenta);
        usuario.setTipoUsuarioNombre(permiso.equals("CLIENT") ? "CLIENTE" : "PERSONAL");
        var rol = new Rol();
        rol.setNombre(permiso);
        usuario.getRoles().add(rol);
        return usuario;
    }

    private static MockHttpSession sesion(String cuenta, String permiso) {
        var sesion = new MockHttpSession();
        sesion.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(
                new UsernamePasswordAuthenticationToken(cuenta, "", List.of(new SimpleGrantedAuthority("ROLE_" + permiso)))));
        return sesion;
    }
}
