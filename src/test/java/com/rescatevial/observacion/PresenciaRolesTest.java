package com.rescatevial.observacion;

import java.util.List;
import java.util.Set;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PresenciaRolesTest {
    @ParameterizedTest
    @ValueSource(strings = {"CLIENT", "ADMIN", "SERVICIO_CLIENTE", "JEFE_TALLER", "INSPECTOR", "OPERADOR_DE_GRUA"})
    void soloElPersonalGeneraLogoYSonido(String rol) {
        var eventos = mock(EventosConexiones.class);
        var presencia = new PresenciaTemporal("", eventos);
        var controlador = new ObservacionTemporalController(presencia, eventos);
        var autenticacion = new UsernamePasswordAuthenticationToken("persona", "",
                List.of(new SimpleGrantedAuthority("ROLE_" + rol)));
        var solicitud = new MockHttpServletRequest();
        solicitud.getSession().setAttribute("nombreUsuario", "Persona Prueba");

        assertEquals(204, controlador.registrar(autenticacion, solicitud, "p1", 0, false).getStatusCode().value());
        if (rol.equals("CLIENT")) {
            assertTrue(presencia.consultar().isEmpty());
            assertTrue(presencia.administradoresConectados().isEmpty());
            controlador.registrar(autenticacion, solicitud, "p1", 0, true);
            presencia.cerrarSesion(solicitud.getSession().getId(), java.time.Instant.now());
            verifyNoInteractions(eventos);
        } else {
            assertEquals("PP", presencia.administradoresConectados().getFirst().iniciales());
            verify(eventos).publicarUsuarios(Set.of("persona"), Set.of());
            presencia.cerrarSesion(solicitud.getSession().getId(), java.time.Instant.now());
            verify(eventos).publicarUsuarios(Set.of(), Set.of("persona"));
        }
    }
}
