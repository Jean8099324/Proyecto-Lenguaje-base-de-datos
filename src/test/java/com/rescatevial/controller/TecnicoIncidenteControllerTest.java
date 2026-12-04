package com.rescatevial.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rescatevial.domain.Usuario;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.UsuarioService;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.ui.ExtendedModelMap;

class TecnicoIncidenteControllerTest {

    @Test
    void listaAsignacionesDelUsuarioAutenticado() {
        IncidenteService incidentes = mock(IncidenteService.class);
        UsuarioService usuarios = mock(UsuarioService.class);
        TecnicoIncidenteController controller = new TecnicoIncidenteController(incidentes, usuarios);
        Authentication authentication = mock(Authentication.class);
        when(authentication.getName()).thenReturn("tecnico_prueba");
        Usuario tecnico = new Usuario();
        tecnico.setId(17L);
        when(usuarios.getUsuarioPorUsername("tecnico_prueba")).thenReturn(Optional.of(tecnico));

        assertEquals(
                "tecnico/incidentes/listado",
                controller.listar(new ExtendedModelMap(), authentication));

        verify(incidentes).listarAsignadosA(17L);
    }
}
