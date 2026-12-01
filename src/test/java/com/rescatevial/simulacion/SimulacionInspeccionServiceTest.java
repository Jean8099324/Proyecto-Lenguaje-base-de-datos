package com.rescatevial.simulacion;

import static com.rescatevial.simulacion.EtapaIncidente.*;
import static org.junit.jupiter.api.Assertions.*;

import com.rescatevial.simulacion.CasoSimulado.DecisionKm;
import com.rescatevial.simulacion.CasoSimulado.Resultado;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SimulacionInspeccionServiceTest {
    /** Reloj que la prueba adelanta a voluntad. */
    static class RelojManual extends Clock {
        Instant ahora = Instant.parse("2026-11-30T15:00:00Z");
        void adelantar(Duration d) { ahora = ahora.plus(d); }
        @Override public ZoneId getZone() { return ZoneId.of("UTC"); }
        @Override public Clock withZone(ZoneId zone) { return this; }
        @Override public Instant instant() { return ahora; }
    }

    RelojManual reloj;
    SimulacionInspeccionService sim;

    @BeforeEach void setup() {
        reloj = new RelojManual();
        sim = new SimulacionInspeccionService(reloj);
    }

    CasoSimulado inspeccionar(long id, int salida, int llegada) {
        sim.iniciar(id, "despacho");
        sim.asignarUnidadTecnica(id, 10L, "Unidad 10", "Ana Mora", "despacho");
        sim.salir(id, salida, "ana");
        sim.llegar(id, llegada, "ana");
        return sim.caso(id).orElseThrow();
    }

    @Test void resueltoEnSitioCobraVisitaKmAprobadoYRepuestos() {
        CasoSimulado caso = inspeccionar(1L, 1000, 1022);
        sim.agregarRepuesto(1L, 5L, "Batería", new BigDecimal("45000"), 1, "ana");
        sim.finalizarInspeccion(1L, "Batería descargada", Resultado.RESUELTO_EN_SITIO, null, null, "ana");

        assertEquals(INSPECCION_FINALIZADA, caso.getEtapa());
        assertFalse(sim.unidadOcupada(10L), "La unidad técnica se libera al finalizar la inspección");
        assertEquals(12, caso.getKmVisita().getKmAdicionales());
        assertThrows(IllegalStateException.class, () -> sim.emitirFactura(1L, "facturacion"),
                "No se factura con kilometraje sin aprobar");

        sim.decidirKilometraje(1L, "visita", DecisionKm.AJUSTADO, 5, "La unidad venía de lejos", "despacho");
        sim.emitirFactura(1L, "facturacion");
        assertEquals(INCIDENTE_FINALIZADO, caso.getEtapa());

        ResumenCargos cargos = sim.cargos(caso);
        // Anticipo 18 000 + IVA; complementaria: 5 km × 600 + batería 45 000, + IVA.
        assertEquals(new BigDecimal("20340"), cargos.grupos().get(0).getTotal());
        assertEquals(new BigDecimal("48000"), cargos.grupos().get(1).getSubtotal());
        assertEquals(new BigDecimal("54240"), cargos.grupos().get(1).getTotal());
    }

    @Test void sinGruaVuelveUrgenteYDespachoSoloPuedeAsignarGrua() {
        inspeccionar(2L, 0, 5);
        sim.finalizarInspeccion(2L, "Motor no enciende", Resultado.REQUIERE_GRUA, 7L, "Taller Central", "ana");
        sim.sinGruaDisponible(2L, "ana");
        CasoSimulado caso = sim.caso(2L).orElseThrow();

        assertEquals(INCIDENTE_REPORTADO, caso.getEtapa());
        assertTrue(caso.isUrgentePorGrua());
        assertThrows(IllegalStateException.class,
                () -> sim.asignarUnidadTecnica(2L, 11L, "Unidad 11", "Luis", "despacho"));

        sim.asignarGrua(2L, 20L, "Grúa 20", "Pedro", "despacho");
        sim.gruaSalir(2L, "pedro");
        sim.gruaLlegar(2L, "pedro");
        sim.gruaCargado(2L, 500, "pedro");
        sim.recibirVehiculo(2L, 530, "mecanico");

        assertEquals(TALLER_RECEPCION_DE_VEHICULO, caso.getEtapa());
        assertFalse(sim.unidadOcupada(20L), "La grúa se libera al entregar en el taller");
        assertEquals(20, caso.getKmGrua().getKmAdicionales());
    }

    @Test void tallerCobraRevisionYAlmacenajeDespuesDeLosDiasDeGracia() {
        inspeccionar(3L, 0, 3);
        sim.finalizarInspeccion(3L, "Caja de cambios", Resultado.CLIENTE_AL_TALLER, 7L, "Taller Central", "ana");
        CasoSimulado caso = sim.caso(3L).orElseThrow();
        assertEquals(CLIENTE_TRASLADANDO_VEHICULO, caso.getEtapa());

        sim.recibirVehiculo(3L, null, "mecanico");
        sim.revisar(3L, "mecanico");
        sim.cotizar(3L, new BigDecimal("150000"), "mecanico");
        sim.decidirCotizacion(3L, false, "cliente");
        sim.entregarVehiculo(3L, 7, "taller");

        assertEquals(INCIDENTE_FINALIZADO, caso.getEtapa());
        ResumenCargos.Grupo taller = sim.cargos(caso).grupos().get(1);
        // Revisión 12 000 + almacenaje (7 − 3) × 5 000; sin reparación porque se rechazó.
        assertEquals(new BigDecimal("32000"), taller.getSubtotal());
    }

    @Test void cancelarDentroDeCincoMinutosDevuelveElAnticipo() {
        sim.iniciar(4L, "despacho");
        sim.asignarUnidadTecnica(4L, 10L, "Unidad 10", "Ana", "despacho");
        reloj.adelantar(Duration.ofMinutes(4));
        sim.cancelar(4L, "El carro arrancó", "cliente");
        CasoSimulado caso = sim.caso(4L).orElseThrow();

        assertTrue(caso.isVisitaDevuelta());
        assertFalse(caso.isAnticipoRetenido());
        assertEquals(BigDecimal.ZERO, sim.cargos(caso).getTotalCliente());
        assertFalse(sim.unidadOcupada(10L));
    }

    @Test void cancelarTardeRetieneElAnticipoHastaQueSeAcepteUnReclamo() {
        sim.iniciar(5L, "despacho");
        sim.asignarUnidadTecnica(5L, 10L, "Unidad 10", "Ana", "despacho");
        sim.salir(5L, 100, "ana");
        reloj.adelantar(Duration.ofMinutes(12));
        sim.cancelar(5L, "Ya no lo necesita", "cliente");
        CasoSimulado caso = sim.caso(5L).orElseThrow();

        assertTrue(caso.isAnticipoRetenido());
        sim.aceptarReclamo(5L, "La unidad tardó más de lo prometido", "admin");
        assertTrue(caso.isVisitaDevuelta());
        assertFalse(caso.isAnticipoRetenido());
    }

    @Test void validaElOrdenDeLosEstadosYLaUnidadOcupada() {
        sim.iniciar(6L, "despacho");
        assertThrows(IllegalStateException.class, () -> sim.llegar(6L, 10, "ana"),
                "No se puede llegar sin haber salido");
        sim.asignarUnidadTecnica(6L, 10L, "Unidad 10", "Ana", "despacho");

        sim.iniciar(7L, "despacho");
        assertThrows(IllegalStateException.class,
                () -> sim.asignarUnidadTecnica(7L, 10L, "Unidad 10", "Ana", "despacho"),
                "Una unidad no atiende dos incidentes a la vez");

        sim.salir(6L, 100, "ana");
        assertThrows(IllegalArgumentException.class, () -> sim.llegar(6L, 90, "ana"),
                "El odómetro no puede retroceder");
        assertFalse(INCIDENTE_REPORTADO.puedePasarA(TALLER_REPARANDO));
        assertTrue(INCIDENTE_FINALIZADO.siguientes().isEmpty());
    }
}
