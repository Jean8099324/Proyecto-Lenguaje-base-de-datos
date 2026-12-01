package com.rescatevial.service;

import java.util.Arrays;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.rescatevial.domain.FacturacionIncidente;
import com.rescatevial.domain.Incidente;
import com.rescatevial.repository.IncidenteRepository;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: PRUEBAS UNITARIAS DEL SERVICIO
 * DE INCIDENTES Y FACTURACION AGRUPADA.
 *
 * VALIDA LA SEGURIDAD, PERTENENCIA DE LOS
 * INCIDENTES Y OPTIMIZACION DE LAS CONSULTAS
 * DE FACTURACION POR CLIENTE.
 */

class IncidenteServiceTest {

    // DEPENDENCIAS SIMULADAS

    private IncidenteRepository repository;

    private EstadoService estadoService;

    private VehiculoService vehiculoService;

    private ClienteService clienteService;

    private TallerService tallerService;

    private IncidenteService service;

    // IDENTIFICADORES DE PRUEBA

    private static final Long ID_CLIENTE = 8L;

    private static final Long ID_CLIENTE_AJENO = 99L;

    /*
     * CONFIGURACION INICIAL DE LAS PRUEBAS
     */

    @BeforeEach
    void setup() {

        repository = mock(IncidenteRepository.class);

        estadoService = mock(EstadoService.class);

        vehiculoService = mock(VehiculoService.class);

        clienteService = mock(ClienteService.class);

        tallerService = mock(TallerService.class);

        service = new IncidenteService(
                repository,
                estadoService,
                vehiculoService,
                clienteService,
                tallerService);
    }

    // ------------------------------------------ FACTURACION

    /*
     * PRUEBA 1
     *
     * VALIDAR QUE LA FACTURACION DE VARIOS
     * INCIDENTES SE CONSULTE UNA SOLA VEZ
     */

    @Test
    void consultaFacturacionAgrupadaUnaSolaVez() {

        Incidente incidente1 = crearIncidente(81L, ID_CLIENTE);

        Incidente incidente2 = crearIncidente(182L, ID_CLIENTE);

        Incidente incidente3 = crearIncidente(221L, ID_CLIENTE);

        Incidente incidente4 = crearIncidente(222L, ID_CLIENTE);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(
                        incidente1,
                        incidente2,
                        incidente3,
                        incidente4));

        FacturacionIncidente factura = crearFacturacion(
                81L,
                20261122000081L);

        Set<Long> ids = Set.of(81L, 182L, 221L, 222L);

        when(repository.findBillingByIncidentIds(ids))
                .thenReturn(List.of(factura));

        List<FacturacionIncidente> resultado = service.facturacionPorCliente(ID_CLIENTE);

        assertEquals(
                1,
                resultado.size());

        assertEquals(
                20261122000081L,
                resultado.get(0).getIdFactura());

        assertEquals(
                81L,
                resultado.get(0).getIdIncidente());

        // VALIDAR UNA SOLA CONSULTA AGRUPADA

        verify(repository, times(1))
                .findByUserId(ID_CLIENTE);

        verify(repository, times(1))
                .findBillingByIncidentIds(ids);

        // VALIDAR QUE NO SE REALICEN CONSULTAS
        // INDIVIDUALES POR CADA INCIDENTE

        verify(repository, never())
                .findBilling(anyLong());

        verify(repository, never())
                .findById(anyLong());

        verify(repository, never())
                .findAll();
    }

    /*
     * PRUEBA 2
     *
     * VALIDAR QUE NO SE CONSULTE FACTURACION
     * CUANDO EL CLIENTE NO TIENE INCIDENTES
     */

    @Test
    void clienteSinIncidentesNoConsultaFacturacion() {

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of());

        List<FacturacionIncidente> resultado = service.facturacionPorCliente(ID_CLIENTE);

        assertNotNull(resultado);

        assertTrue(resultado.isEmpty());

        verify(repository)
                .findByUserId(ID_CLIENTE);

        verify(repository, never())
                .findBillingByIncidentIds(anySet());

        verify(repository, never())
                .findBilling(anyLong());
    }

    /*
     * PRUEBA 3
     *
     * VALIDAR QUE LOS INCIDENTES SIN FACTURAS
     * PUEDAN DEVOLVER UNA LISTA VACIA
     */

    @Test
    void clienteConIncidentesSinFacturas() {

        Incidente incidente = crearIncidente(81L, ID_CLIENTE);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(incidente));

        when(repository.findBillingByIncidentIds(
                Set.of(81L)))
                .thenReturn(List.of());

        List<FacturacionIncidente> resultado = service.facturacionPorCliente(ID_CLIENTE);

        assertNotNull(resultado);

        assertTrue(resultado.isEmpty());

        verify(repository, times(1))
                .findBillingByIncidentIds(Set.of(81L));
    }

    /*
     * PRUEBA 4
     *
     * VALIDAR QUE LOS INCIDENTES DUPLICADOS
     * NO GENEREN CONSULTAS REPETIDAS
     */

    @Test
    void eliminaIdentificadoresDuplicados() {

        Incidente incidente1 = crearIncidente(81L, ID_CLIENTE);

        Incidente incidente2 = crearIncidente(81L, ID_CLIENTE);

        Incidente incidente3 = crearIncidente(222L, ID_CLIENTE);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(
                        incidente1,
                        incidente2,
                        incidente3));

        when(repository.findBillingByIncidentIds(
                Set.of(81L, 222L)))
                .thenReturn(List.of());

        service.facturacionPorCliente(ID_CLIENTE);

        verify(repository, times(1))
                .findBillingByIncidentIds(
                        Set.of(81L, 222L));

        verify(repository, never())
                .findBilling(anyLong());
    }

    // ------------------------------------------ SEGURIDAD

    /*
     * PRUEBA 5
     *
     * RECHAZAR IDENTIFICADORES DE CLIENTES
     * NULOS, NEGATIVOS O IGUALES A CERO
     */

    @Test
    void rechazaIdentificadoresDeClienteInvalidos() {

        List<Long> identificadores = Arrays.asList(
                null,
                0L,
                -1L,
                -99L);

        for (Long id : identificadores) {

            assertThrows(
                    IllegalArgumentException.class,
                    () -> service.facturacionPorCliente(id));
        }

        verifyNoInteractions(repository);
    }

    /*
     * PRUEBA 6
     *
     * RECHAZAR INCIDENTES QUE PERTENEZCAN
     * A OTRO CLIENTE
     */

    @Test
    void rechazaIncidentesAjenos() {

        Incidente propio = crearIncidente(81L, ID_CLIENTE);

        Incidente ajeno = crearIncidente(
                222L,
                ID_CLIENTE_AJENO);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(
                        propio,
                        ajeno));

        assertThrows(
                IllegalStateException.class,
                () -> service.facturacionPorCliente(
                        ID_CLIENTE));

        verify(repository, never())
                .findBillingByIncidentIds(anySet());

        verify(repository, never())
                .findBilling(anyLong());
    }

    /*
     * PRUEBA 7
     *
     * RECHAZAR INCIDENTES CON IDENTIDADES
     * DE CLIENTE Y USUARIO INCONSISTENTES
     */

    @Test
    void rechazaIdentidadInconsistente() {

        Incidente incidente = crearIncidente(81L, ID_CLIENTE);

        incidente.setIdCliente(
                ID_CLIENTE_AJENO);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(incidente));

        assertThrows(
                IllegalStateException.class,
                () -> service.facturacionPorCliente(
                        ID_CLIENTE));

        verify(repository, never())
                .findBillingByIncidentIds(anySet());
    }

    /*
     * PRUEBA 8
     *
     * RECHAZAR INCIDENTES SIN PROPIETARIO
     */

    @Test
    void rechazaIncidenteSinPropietario() {

        Incidente incidente = crearIncidente(81L, null);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(incidente));

        assertThrows(
                IllegalStateException.class,
                () -> service.facturacionPorCliente(
                        ID_CLIENTE));

        verify(repository, never())
                .findBillingByIncidentIds(anySet());
    }

    /*
     * PRUEBA 9
     *
     * RECHAZAR INCIDENTES CON IDENTIFICADORES
     * INVALIDOS DEVUELTOS POR EL REPOSITORIO
     */

    @Test
    void rechazaIdentificadoresDeIncidenteInvalidos() {

        for (Long id : Arrays.asList(null, 0L, -1L)) {

            Incidente incidente = crearIncidente(id, ID_CLIENTE);

            when(repository.findByUserId(ID_CLIENTE))
                    .thenReturn(List.of(incidente));

            assertThrows(
                    IllegalStateException.class,
                    () -> service.facturacionPorCliente(
                            ID_CLIENTE));
        }

        verify(repository, never())
                .findBillingByIncidentIds(anySet());
    }

    /*
     * PRUEBA 10
     *
     * RECHAZAR FACTURAS ASOCIADAS A INCIDENTES
     * QUE NO FUERON AUTORIZADOS
     */

    @Test
    void rechazaFacturacionDeIncidentesNoAutorizados() {

        Incidente propio = crearIncidente(81L, ID_CLIENTE);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(propio));

        FacturacionIncidente facturaAjena = crearFacturacion(
                999L,
                20261122000999L);

        when(repository.findBillingByIncidentIds(
                Set.of(81L)))
                .thenReturn(List.of(facturaAjena));

        assertThrows(
                IllegalStateException.class,
                () -> service.facturacionPorCliente(
                        ID_CLIENTE));

        verify(repository, times(1))
                .findBillingByIncidentIds(Set.of(81L));
    }

    /*
     * PRUEBA 11
     *
     * VALIDAR QUE DOS CLIENTES NO COMPARTAN
     * INFORMACION FINANCIERA
     */

    @Test
    void mantieneFacturacionSeparadaPorCliente() {

        Incidente incidente1 = crearIncidente(
                81L,
                ID_CLIENTE);

        Incidente incidente2 = crearIncidente(
                222L,
                ID_CLIENTE_AJENO);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(incidente1));

        when(repository.findByUserId(ID_CLIENTE_AJENO))
                .thenReturn(List.of(incidente2));

        FacturacionIncidente factura1 = crearFacturacion(
                81L,
                20261122000081L);

        FacturacionIncidente factura2 = crearFacturacion(
                222L,
                20261201000222L);

        when(repository.findBillingByIncidentIds(
                Set.of(81L)))
                .thenReturn(List.of(factura1));

        when(repository.findBillingByIncidentIds(
                Set.of(222L)))
                .thenReturn(List.of(factura2));

        List<FacturacionIncidente> resultado1 = service.facturacionPorCliente(
                ID_CLIENTE);

        List<FacturacionIncidente> resultado2 = service.facturacionPorCliente(
                ID_CLIENTE_AJENO);

        assertEquals(
                List.of(factura1),
                resultado1);

        assertEquals(
                List.of(factura2),
                resultado2);

        assertNotEquals(
                resultado1.get(0).getIdFactura(),
                resultado2.get(0).getIdFactura());

        verify(repository, times(1))
                .findBillingByIncidentIds(Set.of(81L));

        verify(repository, times(1))
                .findBillingByIncidentIds(Set.of(222L));
    }

    // ------------------------------------------ VALIDACIONES

    /*
     * PRUEBA 12
     *
     * RECHAZAR UNA RESPUESTA NULA DEL
     * REPOSITORIO DE INCIDENTES
     */

    @Test
    void rechazaRespuestaNulaDeIncidentes() {

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(null);

        assertThrows(
                IllegalStateException.class,
                () -> service.facturacionPorCliente(
                        ID_CLIENTE));

        verify(repository, never())
                .findBillingByIncidentIds(anySet());
    }

    /*
     * PRUEBA 13
     *
     * RECHAZAR UNA RESPUESTA NULA DEL
     * REPOSITORIO DE FACTURACION
     */

    @Test
    void rechazaRespuestaNulaDeFacturacion() {

        Incidente incidente = crearIncidente(81L, ID_CLIENTE);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(incidente));

        when(repository.findBillingByIncidentIds(
                Set.of(81L)))
                .thenReturn(null);

        assertThrows(
                IllegalStateException.class,
                () -> service.facturacionPorCliente(
                        ID_CLIENTE));
    }

    /*
     * PRUEBA 14
     *
     * RECHAZAR FACTURACION SIN IDENTIFICADOR
     * DEL INCIDENTE ASOCIADO
     */

    @Test
    void rechazaFacturacionSinIncidenteAsociado() {

        Incidente incidente = crearIncidente(81L, ID_CLIENTE);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(incidente));

        FacturacionIncidente factura = crearFacturacion(
                null,
                20261122000081L);

        when(repository.findBillingByIncidentIds(
                Set.of(81L)))
                .thenReturn(List.of(factura));

        assertThrows(
                IllegalStateException.class,
                () -> service.facturacionPorCliente(
                        ID_CLIENTE));
    }

    /*
     * PRUEBA 15
     *
     * VALIDAR QUE LA FACTURACION INDIVIDUAL
     * CONTINUE FUNCIONANDO PARA ADMINISTRACION
     */

    @Test
    void conservaConsultaIndividualDeFacturacion() {

        FacturacionIncidente factura = crearFacturacion(
                81L,
                20261122000081L);

        when(repository.findBilling(81L))
                .thenReturn(List.of(factura));

        List<FacturacionIncidente> resultado = service.facturacion(81L);

        assertEquals(
                List.of(factura),
                resultado);

        verify(repository, times(1))
                .findBilling(81L);

        verify(repository, never())
                .findByUserId(anyLong());
    }

    /*
     * PRUEBA 16
     *
     * VALIDAR QUE LA INFORMACION FINANCIERA
     * SE CONSULTE NUEVAMENTE Y NO USE CACHE
     */

    @Test
    void consultaFacturacionActualizadaSinCache() {

        Incidente incidente = crearIncidente(81L, ID_CLIENTE);

        when(repository.findByUserId(ID_CLIENTE))
                .thenReturn(List.of(incidente));

        FacturacionIncidente facturaInicial = crearFacturacion(
                81L,
                20261122000081L);

        facturaInicial.setTotalFactura(
                new java.math.BigDecimal("10000"));

        facturaInicial.setTotalPagado(
                java.math.BigDecimal.ZERO);

        FacturacionIncidente facturaActualizada = crearFacturacion(
                81L,
                20261122000081L);

        facturaActualizada.setTotalFactura(
                new java.math.BigDecimal("10000"));

        facturaActualizada.setTotalPagado(
                new java.math.BigDecimal("5000"));

        when(repository.findBillingByIncidentIds(
                Set.of(81L)))
                .thenReturn(List.of(facturaInicial))
                .thenReturn(List.of(facturaActualizada));

        List<FacturacionIncidente> primeraConsulta = service.facturacionPorCliente(ID_CLIENTE);

        List<FacturacionIncidente> segundaConsulta = service.facturacionPorCliente(ID_CLIENTE);

        assertEquals(
                0,
                primeraConsulta.get(0)
                        .getTotalPagado()
                        .compareTo(java.math.BigDecimal.ZERO));

        assertEquals(
                0,
                segundaConsulta.get(0)
                        .getTotalPagado()
                        .compareTo(
                                new java.math.BigDecimal("5000")));

        verify(repository, times(2))
                .findByUserId(ID_CLIENTE);

        verify(repository, times(2))
                .findBillingByIncidentIds(Set.of(81L));
    }

    // ------------------------------------------ METODOS AUXILIARES

    /*
     * CREAR INCIDENTE SIMULADO
     *
     * NO REGISTRA INFORMACION EN ORACLE.
     */

    private Incidente crearIncidente(
            Long idIncidente,
            Long idUsuario) {

        Incidente incidente = new Incidente();

        incidente.setId(idIncidente);

        incidente.setIdUsuario(idUsuario);

        incidente.setIdCliente(idUsuario);

        return incidente;
    }

    /*
     * CREAR FACTURACION SIMULADA
     *
     * NO GENERA FACTURAS REALES NI REGISTRA
     * PAGOS EN LA BASE DE DATOS.
     */

    private FacturacionIncidente crearFacturacion(
            Long idIncidente,
            Long idFactura) {

        FacturacionIncidente factura = new FacturacionIncidente();

        factura.setIdIncidente(idIncidente);

        factura.setIdFactura(idFactura);

        return factura;
    }
}