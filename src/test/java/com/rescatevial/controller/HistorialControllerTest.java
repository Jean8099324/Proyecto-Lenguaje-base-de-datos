package com.rescatevial.controller;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.rescatevial.repository.HistorialConsultaRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;

class HistorialControllerTest {
    private HistorialConsultaRepository repositorio;
    private HistorialController controller;

    @BeforeEach
    void preparar() {
        repositorio = mock(HistorialConsultaRepository.class);
        controller = new HistorialController(repositorio);
    }

    @Test
    void buscaPorClientePlacaOIncidenteSinModificarDatos() {
        var model = new ExtendedModelMap();
        when(repositorio.buscar("ABC123", null, null, null, 1))
                .thenReturn(new HistorialConsultaRepository.Pagina(
                        List.of(Map.of("ID_INCIDENTE", 241)), 1, 1, 1));
        assertEquals("historial/listado", controller.listado("ABC123", null, null, null, 1, model));
        assertEquals(1, model.get("total"));
        assertEquals(1, ((List<?>) model.get("incidentes")).size());
        verify(repositorio).buscar("ABC123", null, null, null, 1);
        verifyNoMoreInteractions(repositorio);
    }

    @Test
    void noConsultaFechasInconsistentes() {
        var model = new ExtendedModelMap();
        assertEquals("historial/listado", controller.listado(null, null,
                LocalDate.of(2026, 12, 5), LocalDate.of(2026, 12, 1), 1, model));
        assertNotNull(model.get("mensajeError"));
        verifyNoInteractions(repositorio);
    }

    @Test
    void noExponeIncidentesInexistentes() {
        var redirect = new RedirectAttributesModelMap();
        when(repositorio.detalle(999L)).thenReturn(null);
        assertEquals("redirect:/historial", controller.detalle(999L, new ExtendedModelMap(), redirect));
        verify(repositorio).detalle(999L);
    }

    @Test
    void muestraTodasLasSeccionesQueExisten() {
        var model = new ExtendedModelMap();
        when(repositorio.detalle(241L)).thenReturn(Map.of("ID_INCIDENTE", 241));
        when(repositorio.eventos(241L)).thenReturn(List.of());
        when(repositorio.recursos(241L)).thenReturn(List.of());
        when(repositorio.servicios(241L)).thenReturn(List.of());
        when(repositorio.reparaciones(241L)).thenReturn(List.of());
        when(repositorio.repuestos(241L)).thenReturn(List.of());
        when(repositorio.movimientos(241L)).thenReturn(List.of());
        when(repositorio.evidencias(241L)).thenReturn(List.of());
        when(repositorio.proformas(241L)).thenReturn(List.of());
        when(repositorio.facturas(241L)).thenReturn(List.of());
        when(repositorio.pagos(241L)).thenReturn(List.of());
        when(repositorio.transacciones(241L)).thenReturn(List.of());
        assertEquals("historial/detalle", controller.detalle(241L, model, new RedirectAttributesModelMap()));
        for (String seccion : List.of("eventos", "recursos", "servicios", "reparaciones", "repuestos",
                "movimientos", "evidencias", "proformas", "facturas", "pagos", "transacciones")) {
            assertNotNull(model.get(seccion), seccion);
        }
    }
}
