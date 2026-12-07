package com.rescatevial.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rescatevial.domain.Taller;
import com.rescatevial.domain.Usuario;
import com.rescatevial.service.AsignacionTecnico;
import com.rescatevial.service.DespachoService;
import com.rescatevial.service.PersonalTallerSimulado;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.UsuarioService;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class DespachoControllerTest {

    private AsignacionTecnico asignaciones;
    private DespachoController controller;

    @BeforeEach
    void preparar() {

        UsuarioService usuarioService = mock(UsuarioService.class);

        Usuario tecnico = new Usuario();
        tecnico.setId(42L);

        Usuario otro = new Usuario();
        otro.setId(43L);

        Usuario sinTaller = new Usuario();
        sinTaller.setId(44L);

        when(usuarioService.tecnicosActivos())
                .thenReturn(List.of(tecnico, otro, sinTaller));

        TallerService talleres = mock(TallerService.class);

        Taller central = new Taller();
        central.setId(7L);

        Taller norte = new Taller();
        norte.setId(8L);

        when(talleres.disponibles(null))
                .thenReturn(List.of(central, norte));

        // Taller laboral del personal.
        // No determina el taller de destino del incidente.

        PersonalTallerSimulado personal = new PersonalTallerSimulado();

        personal.asignarUsuario(42L, 7L);
        personal.asignarUsuario(43L, 8L);

        asignaciones = mock(AsignacionTecnico.class);

        controller = new DespachoController(
                mock(DespachoService.class),
                usuarioService,
                asignaciones,
                mock(com.rescatevial.service.IncidenteService.class),
                mock(com.rescatevial.service.TecnicoAtencion.class),
                talleres,
                mock(com.rescatevial.service.ServicioGrua.class),
                personal);
    }

    @Test
    void asignaElIncidenteAlTecnicoSinSeleccionarTaller() {

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String resultado = controller.asignar(
                7L,
                42L,
                "Atender incidente",
                null,
                redirect);

        assertEquals("redirect:/despacho", resultado);

        assertTrue(
                redirect.getFlashAttributes()
                        .containsKey("mensajeExito"));

        verify(asignaciones).asignar(
                7L,
                42L,
                null,
                "Atender incidente",
                null);
    }

    @Test
    void rechazaUnResponsableQueNoEsTecnicoActivo() {

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        controller.asignar(
                7L,
                99L,
                null,
                null,
                redirect);

        assertTrue(
                redirect.getFlashAttributes()
                        .containsKey("mensajeError"));

        assertEquals(
                "Seleccione un técnico activo válido para el incidente.",
                redirect.getFlashAttributes().get("mensajeError"));

        verify(asignaciones, never()).asignar(
                any(),
                any(),
                any(),
                any(),
                any());
    }

    @Test
    void permiteAsignarUnTecnicoDeOtroTaller() {

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String resultado = controller.asignar(
                7L,
                43L,
                null,
                null,
                redirect);

        assertEquals("redirect:/despacho", resultado);

        assertTrue(
                redirect.getFlashAttributes()
                        .containsKey("mensajeExito"));

        verify(asignaciones).asignar(
                7L,
                43L,
                null,
                null,
                null);
    }

    @Test
    void permiteAsignarUnTecnicoActivoSinTaller() {

        RedirectAttributesModelMap redirect = new RedirectAttributesModelMap();

        String resultado = controller.asignar(
                7L,
                44L,
                null,
                null,
                redirect);

        assertEquals("redirect:/despacho", resultado);

        assertTrue(
                redirect.getFlashAttributes()
                        .containsKey("mensajeExito"));

        verify(asignaciones).asignar(
                7L,
                44L,
                null,
                null,
                null);
    }
}