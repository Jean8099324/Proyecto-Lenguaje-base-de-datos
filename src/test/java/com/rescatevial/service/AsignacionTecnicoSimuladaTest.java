package com.rescatevial.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rescatevial.domain.Incidente;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class AsignacionTecnicoSimuladaTest {

    private static Incidente reportado(long id) {
        Incidente incidente = new Incidente();
        incidente.setId(id);
        incidente.setIdEstado(3L);
        return incidente;
    }

    @Test
    void asignaAPersonaPrimeroQueLlegaPrimeroQueSale() {
        IncidenteService incidentes = mock(IncidenteService.class);
        for (long id = 101; id <= 103; id++) {
            when(incidentes.buscar(id)).thenReturn(Optional.of(reportado(id)));
        }
        HistorialIncidenteSimulado historial = new HistorialIncidenteSimulado();
        AsignacionTecnicoSimulada simulada = new AsignacionTecnicoSimulada(incidentes, historial, mock(UsuarioService.class));

        simulada.asignar(101L, 17L, 7L, null, "despacho");
        simulada.asignar(102L, 17L, 7L, " Llevar cables ", "despacho");
        simulada.asignar(103L, 18L, 7L, null, "despacho");

        var cola = simulada.asignacionesDe(17L);
        assertEquals(2, cola.size());
        assertEquals(101L, cola.get(0).incidente());
        assertEquals(102L, cola.get(1).incidente());
        assertEquals("Llevar cables", cola.get(1).observaciones());
        assertEquals("Asignado a técnico #17. Indicaciones: Llevar cables", historial.eventos(102L).get(0).detalle());
        assertEquals(1, simulada.asignacionesDe(18L).size());
        assertThrows(IllegalArgumentException.class, () -> simulada.asignar(101L, 18L, 7L, null, "despacho"));
    }
}
