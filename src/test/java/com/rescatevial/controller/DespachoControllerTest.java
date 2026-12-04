package com.rescatevial.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rescatevial.domain.Usuario;
import com.rescatevial.service.DespachoService;
import com.rescatevial.service.UsuarioService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class DespachoControllerTest {

    @Test
    void asignaAlTecnicoSeleccionado() {
        DespachoService despachoService = mock(DespachoService.class);
        UsuarioService usuarioService = mock(UsuarioService.class);
        Usuario tecnico = new Usuario();
        tecnico.setId(42L);
        when(usuarioService.tecnicosActivos()).thenReturn(List.of(tecnico));
        DespachoController controller = new DespachoController(despachoService, usuarioService);

        String resultado = controller.asignar(
                7L,
                3L,
                42L,
                "Atender incidente",
                new RedirectAttributesModelMap());

        assertEquals("redirect:/despacho", resultado);
        verify(despachoService).asignar(7L, 3L, 42L, "Atender incidente");
    }

    @Test
    void rechazaUnResponsableQueNoEsTecnicoActivo() {
        DespachoService despachoService = mock(DespachoService.class);
        UsuarioService usuarioService = mock(UsuarioService.class);
        Usuario tecnico = new Usuario();
        tecnico.setId(42L);
        when(usuarioService.tecnicosActivos()).thenReturn(List.of(tecnico));
        DespachoController controller = new DespachoController(despachoService, usuarioService);
        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String resultado = controller.asignar(7L, 3L, 99L, null, redirect);

        assertEquals("redirect:/despacho", resultado);
        assertTrue(redirect.getFlashAttributes().containsKey("mensajeError"));
        verify(despachoService, never()).asignar(7L, 3L, 99L, null);
    }
}
