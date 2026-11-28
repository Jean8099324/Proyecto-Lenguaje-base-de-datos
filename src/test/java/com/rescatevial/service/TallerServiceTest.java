package com.rescatevial.service;

import com.rescatevial.domain.*;
import com.rescatevial.repository.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TallerServiceTest {
    final TallerRepository repo = mock(TallerRepository.class);
    final IncidenteRepository ubicaciones = mock(IncidenteRepository.class);
    final TallerService service = new TallerService(repo, ubicaciones);

    @Test void permitePendienteYActivoPeroNoUnaNuevaAsignacionInactiva() {
        service.validarAsignacion(null, null);
        verifyNoInteractions(repo);
        Taller t = taller(1L);
        when(repo.findById(4L)).thenReturn(Optional.of(t));
        assertDoesNotThrow(() -> service.validarAsignacion(4L, null));
        t.setIdEstado(2L);
        assertThrows(IllegalArgumentException.class, () -> service.validarAsignacion(4L, null));
        assertDoesNotThrow(() -> service.validarAsignacion(4L, 4L));
        when(repo.findById(9L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.validarAsignacion(9L, null));
    }
    @Test void conservaElTallerInactivoActualEnElSelector() {
        Taller activo = taller(1L), inactivo = taller(2L);
        inactivo.setId(5L);
        when(repo.findAll()).thenReturn(List.of(activo, inactivo));
        assertEquals(List.of(activo), service.disponibles(null));
        assertEquals(List.of(activo, inactivo), service.disponibles(5L));
    }
    @Test void rechazaUbicacionQueNoPerteneceAlCantonYGuardaUnaValida() {
        Taller t = taller(1L); t.setId(null);
        when(ubicaciones.findProvinces()).thenReturn(List.of(opcion(1L)));
        when(ubicaciones.findCantonsByProvince(1L)).thenReturn(List.of(opcion(2L)));
        when(ubicaciones.findDistrictsByCanton(2L)).thenReturn(List.of(opcion(99L)));
        assertThrows(IllegalArgumentException.class, () -> service.guardar(t));
        verify(repo, never()).save(any());
        when(ubicaciones.findDistrictsByCanton(2L)).thenReturn(List.of(opcion(3L)));
        service.guardar(t);
        verify(repo).save(t);
    }
    @Test void validaAsignacionAntesDeGuardarIncidente() {
        TallerService talleres = mock(TallerService.class);
        IncidenteService incidentes = new IncidenteService(ubicaciones, mock(EstadoService.class),
                mock(VehiculoService.class), mock(ClienteService.class), talleres);
        Incidente original = new Incidente(); original.setIdTaller(4L);
        when(ubicaciones.findById(1L)).thenReturn(Optional.of(original));
        Incidente editado = new Incidente(); editado.setId(1L); editado.setIdTaller(7L);
        doThrow(new IllegalArgumentException("Inactivo")).when(talleres).validarAsignacion(7L, 4L);
        assertThrows(IllegalArgumentException.class, () -> incidentes.guardar(editado));
        verify(ubicaciones, never()).update(any());
        editado.setIdTaller(null);
        incidentes.guardar(editado);
        verify(talleres).validarAsignacion(null, 4L);
        verify(ubicaciones).update(editado);
    }
    private Taller taller(Long estado) {
        Taller t = new Taller(); t.setId(4L); t.setNombreTaller("Central"); t.setIdEstado(estado);
        t.setIdProvincia(1L); t.setIdCanton(2L); t.setIdDistrito(3L); return t;
    }
    private OpcionIncidente opcion(Long id) { OpcionIncidente o = new OpcionIncidente(); o.setId(id); return o; }
}
