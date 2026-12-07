package com.rescatevial.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.UnidadDisponibleDespacho;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TecnicoAtencionSimuladaTest {

    @Test
    void salidaYLlegadaCalculanKmAdicionales() {
        IncidenteService incidentes = mock(IncidenteService.class);
        Incidente asignado = new Incidente();
        asignado.setId(5L);
        asignado.setIdEstado(4L);
        when(incidentes.buscar(5L)).thenReturn(Optional.of(asignado));
        DespachoService despacho = mock(DespachoService.class);
        HistorialIncidenteSimulado historial = new HistorialIncidenteSimulado();
        UnidadDisponibleDespacho unidad = new UnidadDisponibleDespacho();
        unidad.setId(3L);
        when(despacho.unidadesDisponibles()).thenReturn(List.of(unidad));
        TecnicoAtencionSimulada simulada = new TecnicoAtencionSimulada(incidentes, mock(AsignacionTecnico.class), despacho, historial, mock(TallerService.class),
                mock(ServicioGrua.class));

        assertThrows(IllegalArgumentException.class, () -> simulada.registrarLlegada(5L, 17L, 100L));
        assertThrows(IllegalArgumentException.class, () -> simulada.registrarSalida(5L, 17L, 8L, 1000L));
        simulada.registrarSalida(5L, 17L, 3L, 1000L);
        assertEquals(Optional.of(3L), simulada.ultimaUnidad(17L));
        assertEquals(java.util.Set.of(3L), simulada.unidadesEnUso());
        assertThrows(IllegalArgumentException.class, () -> simulada.registrarSalida(5L, 17L, 3L, 1000L));
        assertThrows(IllegalArgumentException.class, () -> simulada.registrarLlegada(5L, 17L, 999L));
        assertThrows(IllegalArgumentException.class, () -> simulada.registrarLlegada(5L, 99L, 1020L));

        simulada.registrarLlegada(5L, 17L, 1025L);
        var llegada = simulada.llegada(5L).orElseThrow();
        assertEquals(25, llegada.kmRecorridos());
        assertEquals(15, llegada.kmAdicionales());
        assertEquals(9000, llegada.montoPendiente());
        assertThrows(IllegalArgumentException.class, () -> simulada.registrarLlegada(5L, 17L, 1030L));

        var eventos = historial.eventos(5L);
        assertEquals(List.of("LLEGADA", "INICIADO"), eventos.stream().map(item -> item.tipo()).toList());
        assertEquals("Llegó al sitio, odómetro 1025 km (25 km recorridos, 15 adicionales).", eventos.get(0).detalle());
    }

    private ServicioGruaSimulado grua;

    private PersonalTallerSimulado personal;

    /* Inspección en el sitio del incidente 5 con la unidad técnica 3; grúa 22 disponible; taller 7 activo; operador 40 activo. */
    private TecnicoAtencionSimulada enSitio(HistorialIncidenteSimulado historial, TallerService talleres) {
        IncidenteService incidentes = mock(IncidenteService.class);
        Incidente asignado = new Incidente();
        asignado.setId(5L);
        asignado.setIdEstado(4L);
        when(incidentes.buscar(5L)).thenReturn(Optional.of(asignado));
        DespachoService despacho = mock(DespachoService.class);
        UnidadDisponibleDespacho tecnica = new UnidadDisponibleDespacho();
        tecnica.setId(3L);
        tecnica.setTipo("UNIDAD MOVIL DE ASISTENCIA TECNICA");
        UnidadDisponibleDespacho gruaLibre = new UnidadDisponibleDespacho();
        gruaLibre.setId(22L);
        gruaLibre.setNombre("GRUA 05");
        gruaLibre.setTipo("GRUA DE ARRASTRE");
        UnidadDisponibleDespacho gruaNorte = new UnidadDisponibleDespacho();
        gruaNorte.setId(23L);
        gruaNorte.setNombre("GRUA 06");
        gruaNorte.setTipo("GRUA PLATAFORMA");
        when(despacho.unidadesDisponibles()).thenReturn(List.of(tecnica, gruaLibre, gruaNorte));
        com.rescatevial.domain.Taller taller = new com.rescatevial.domain.Taller();
        taller.setId(7L);
        taller.setNombreTaller("Taller Central");
        when(talleres.disponibles(null)).thenReturn(List.of(taller));
        when(talleres.buscar(7L)).thenReturn(Optional.of(taller));
        UsuarioService usuarios = mock(UsuarioService.class);
        when(usuarios.operadoresGruaActivos()).thenReturn(List.of(operador(40L, "Ana"), operador(41L, "Luis"),
                operador(42L, "Marta"), operador(43L, "Pablo")));
        // Taller 7: Ana, Luis y la grúa 22. Taller 8: Marta y la grúa 23. Pablo no tiene taller.
        personal = new PersonalTallerSimulado();
        personal.asignarUsuario(40L, 7L);
        personal.asignarUsuario(41L, 7L);
        personal.asignarUsuario(42L, 8L);
        personal.asignarUnidad(22L, 7L);
        personal.asignarUnidad(23L, 8L);
        grua = new ServicioGruaSimulado(despacho, historial, usuarios, personal);
        TecnicoAtencionSimulada simulada = new TecnicoAtencionSimulada(incidentes, mock(AsignacionTecnico.class),
                despacho, historial, talleres, grua);
        simulada.registrarSalida(5L, 17L, 3L, 1000L);
        simulada.registrarLlegada(5L, 17L, 1005L);
        return simulada;
    }

    private static com.rescatevial.domain.Usuario operador(Long id, String nombre) {
        var operador = new com.rescatevial.domain.Usuario();
        operador.setId(id);
        operador.setNombre(nombre);
        operador.setPrimerApellido("Mora");
        return operador;
    }

    @Test
    void finalizarDEntraALaBolsaYElOperadorDeTurnoLaToma() {
        var historial = new HistorialIncidenteSimulado();
        var simulada = enSitio(historial, mock(TallerService.class));

        assertThrows(IllegalArgumentException.class, () -> simulada.finalizar(5L, 17L,
                new TecnicoAtencion.Finalizacion(" ", "A", null)));
        assertThrows(IllegalArgumentException.class, () -> simulada.finalizar(5L, 17L,
                new TecnicoAtencion.Finalizacion("Motor dañado", "D", null)));
        assertThrows(IllegalArgumentException.class, () -> simulada.finalizar(5L, 99L,
                new TecnicoAtencion.Finalizacion("Motor dañado", "A", null)));

        simulada.finalizar(5L, 17L, new TecnicoAtencion.Finalizacion(" Motor dañado ", "D", 7L));
        assertEquals(13L, simulada.finalizacion(5L).orElseThrow().estado());
        assertEquals("Motor dañado", simulada.finalizacion(5L).orElseThrow().hallazgos());
        assertEquals(List.of(5L), grua.porTomar().stream().map(item -> item.incidente()).toList());
        assertEquals(13L, grua.servicio(5L).orElseThrow().estado());
        assertEquals(java.util.Set.of(), simulada.unidadesEnUso());

        // Sin turno no puede tomar; marcar entrada con una unidad técnica tampoco.
        assertThrows(IllegalArgumentException.class, () -> grua.tomar(5L, 40L, null));
        assertThrows(IllegalArgumentException.class, () -> grua.marcarEntrada(40L, 3L));
        assertThrows(IllegalArgumentException.class, () -> grua.marcarEntrada(99L, 22L));
        grua.marcarEntrada(40L, 22L);
        assertThrows(IllegalArgumentException.class, () -> grua.marcarEntrada(41L, 22L));
        assertEquals(java.util.Set.of(22L), simulada.unidadesEnUso());
        assertEquals(true, grua.disponible(40L));

        grua.tomar(5L, 40L, null);
        assertEquals(14L, grua.servicio(5L).orElseThrow().estado());
        assertEquals("GRUA 05 · GRUA DE ARRASTRE", grua.servicio(5L).orElseThrow().gruaEtiqueta());
        assertEquals(List.of(), grua.porTomar());
        assertEquals(false, grua.disponible(40L));
        assertThrows(IllegalArgumentException.class, () -> grua.marcarSalida(40L));

        // Tomar y luego Salir → Llegué → Cargado → Entrega.
        assertThrows(IllegalArgumentException.class, () -> grua.llegar(5L, 40L));
        assertThrows(IllegalArgumentException.class, () -> grua.salir(5L, 41L, null));
        grua.salir(5L, 40L, null);
        assertEquals(15L, grua.servicio(5L).orElseThrow().estado());
        grua.llegar(5L, 40L);
        assertThrows(IllegalArgumentException.class, () -> grua.entregar(5L, 40L, 2000L, null));
        grua.cargar(5L, 40L, 2000L);
        assertEquals(7L, grua.servicio(5L).orElseThrow().estado());
        assertThrows(IllegalArgumentException.class, () -> grua.entregar(5L, 40L, 1999L, null));
        grua.entregar(5L, 40L, 2025L, null);
        var servicio = grua.servicio(5L).orElseThrow();
        assertEquals(21L, servicio.estado());
        assertEquals(25, servicio.kmRecorridos());
        assertEquals(15, servicio.kmAdicionales());
        assertEquals(12000, servicio.montoPendiente());
        assertEquals(true, grua.disponible(40L));
        assertEquals(List.of(5L), grua.entregadosDe(40L).stream().map(item -> item.incidente()).toList());
        assertEquals(List.of("ENTREGA_TALLER", "VEHICULO_CARGADO", "GRUA_LLEGADA", "GRUA_SALIDA", "OPERADOR_ASIGNADO", "SOLICITUD_GRUA"),
                historial.eventos(5L).stream().limit(6).map(item -> item.tipo()).toList());

        // Al marcar salida la grúa queda libre.
        grua.marcarSalida(40L);
        assertEquals(java.util.Set.of(), grua.gruasEnUso());
    }

    @Test
    void bolsaSeTomaEnOrdenDeLlegada() {
        var simulada = enSitio(new HistorialIncidenteSimulado(), mock(TallerService.class));
        simulada.finalizar(5L, 17L, new TecnicoAtencion.Finalizacion("No enciende", "D", 7L));
        grua.solicitar(6L, 7L);
        grua.marcarEntrada(40L, 22L);
        assertThrows(IllegalArgumentException.class, () -> grua.tomar(6L, 40L, null));
        grua.tomar(5L, 40L, null);
        assertThrows(IllegalArgumentException.class, () -> grua.tomar(6L, 40L, null));
        assertEquals(List.of(6L), grua.porTomar().stream().map(item -> item.incidente()).toList());
    }

    @Test
    void cadaOperadorVeYTomaSoloLaBolsaDeSuTaller() {
        var simulada = enSitio(new HistorialIncidenteSimulado(), mock(TallerService.class));
        simulada.finalizar(5L, 17L, new TecnicoAtencion.Finalizacion("No enciende", "D", 7L));
        grua.solicitar(6L, 8L);

        // Sin taller no marca entrada; con taller solo con una grúa de su taller.
        assertThrows(IllegalArgumentException.class, () -> grua.marcarEntrada(43L, 22L));
        assertThrows(IllegalArgumentException.class, () -> grua.marcarEntrada(42L, 22L));
        grua.marcarEntrada(42L, 23L);
        grua.marcarEntrada(40L, 22L);
        assertEquals(8L, grua.turno(42L).orElseThrow().taller());

        assertEquals(List.of(5L), grua.porTomar(7L).stream().map(item -> item.incidente()).toList());
        assertEquals(List.of(6L), grua.porTomar(8L).stream().map(item -> item.incidente()).toList());
        assertThrows(IllegalArgumentException.class, () -> grua.tomar(5L, 42L, null));
        assertThrows(IllegalArgumentException.class, () -> grua.tomar(6L, 40L, null));
        grua.tomar(6L, 42L, null);
        grua.tomar(5L, 40L, null);
        assertEquals(List.of(), grua.porTomar());
    }

    @Test
    void resultadoCVaAlTallerSinGrua() {
        var simulada = enSitio(new HistorialIncidenteSimulado(), mock(TallerService.class));
        simulada.finalizar(5L, 17L, new TecnicoAtencion.Finalizacion("Freno suave", "C", 7L));
        assertEquals(17L, simulada.finalizacion(5L).orElseThrow().estado());
        assertEquals(7L, simulada.finalizacion(5L).orElseThrow().taller());
    }
}
