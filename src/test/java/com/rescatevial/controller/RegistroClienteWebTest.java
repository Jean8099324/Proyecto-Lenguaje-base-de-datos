package com.rescatevial.controller;

import com.rescatevial.domain.RegistroClientePendiente;
import com.rescatevial.service.CorreoService;
import com.rescatevial.service.UsuarioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {"logging.level.root=ERROR", "logging.level.org.springframework=ERROR"})
class RegistroClienteWebTest {
    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy security;
    @MockitoBean UsuarioService usuarios;
    @MockitoBean CorreoService correo;
    MockMvc mvc;
    MockHttpSession session;
    CsrfToken csrf;

    @BeforeEach void setup() throws Exception {
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        session = new MockHttpSession();
        csrf = (CsrfToken) mvc.perform(get("/registro").session(session)).andExpect(status().isOk())
                .andReturn().getRequest().getAttribute(CsrfToken.class.getName());
        when(usuarios.prepararRegistroPublico(any())).thenReturn(new RegistroClientePendiente(
                "Ana", "Mora", null, "ana", "ana@example.com", "hash"));
    }

    private String enviarFormulario() throws Exception {
        mvc.perform(post("/registro").session(session).param(csrf.getParameterName(), csrf.getToken())
                        .param("nombre", "Ana").param("primerApellido", "Mora").param("username", "ana")
                        .param("correo", "ana@example.com").param("password", "clave-segura-1")
                        .param("confirmacion", "clave-segura-1"))
                .andExpect(redirectedUrl("/registro/verificar"));
        var codigo = ArgumentCaptor.forClass(String.class);
        verify(correo).enviarCodigoVerificacion(eq("ana@example.com"), codigo.capture());
        return codigo.getValue();
    }

    @Test void elFormularioNoCreaLaCuentaHastaVerificarElCorreo() throws Exception {
        String codigo = enviarFormulario();
        verify(usuarios, never()).registrarClientePublico(any());
        String html = mvc.perform(get("/registro/verificar").session(session)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(html.contains("ana@example.com"));

        String incorrecto = codigo.equals("000000") ? "111111" : "000000";
        mvc.perform(post("/registro/verificar").session(session).param(csrf.getParameterName(), csrf.getToken())
                        .param("codigo", incorrecto))
                .andExpect(redirectedUrl("/registro/verificar"))
                .andExpect(flash().attribute("errorVerificacion", "El código no es correcto."));
        verify(usuarios, never()).registrarClientePublico(any());

        mvc.perform(post("/registro/verificar").session(session).param(csrf.getParameterName(), csrf.getToken())
                        .param("codigo", codigo))
                .andExpect(redirectedUrl("/login?registered=true"));
        var pendiente = ArgumentCaptor.forClass(RegistroClientePendiente.class);
        verify(usuarios).registrarClientePublico(pendiente.capture());
        assertEquals("ana@example.com", pendiente.getValue().correo());
        assertNull(session.getAttribute(RegistroClienteController.PENDIENTE));
    }

    @Test void muestraElMotivoCuandoElRegistroEsRechazado() throws Exception {
        when(usuarios.prepararRegistroPublico(any()))
                .thenThrow(new IllegalArgumentException("El usuario ya existe."));
        String html = mvc.perform(post("/registro").session(session)
                        .param(csrf.getParameterName(), csrf.getToken())
                        .param("nombre", "Ana").param("primerApellido", "Mora").param("username", "ana")
                        .param("correo", "ana@example.com").param("password", "clave-segura-1")
                        .param("confirmacion", "clave-segura-1"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);
        assertTrue(html.contains("El usuario ya existe."));
        verifyNoInteractions(correo);
    }

    @Test void sinRegistroPendienteVuelveAlFormulario() throws Exception {
        mvc.perform(get("/registro/verificar").session(session)).andExpect(redirectedUrl("/registro"));
        mvc.perform(post("/registro/verificar").session(session).param(csrf.getParameterName(), csrf.getToken())
                .param("codigo", "123456")).andExpect(redirectedUrl("/registro"));
        verify(usuarios, never()).registrarClientePublico(any());
    }

    @Test void noReenviaAntesDeUnMinuto() throws Exception {
        enviarFormulario();
        mvc.perform(post("/registro/reenviar").session(session).param(csrf.getParameterName(), csrf.getToken()))
                .andExpect(redirectedUrl("/registro/verificar"))
                .andExpect(flash().attribute("errorVerificacion", "Espera un minuto antes de solicitar otro código."));
        verify(correo, times(1)).enviarCodigoVerificacion(any(), any());
    }
}
