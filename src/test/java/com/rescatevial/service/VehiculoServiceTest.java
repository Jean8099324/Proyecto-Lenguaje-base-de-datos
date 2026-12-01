package com.rescatevial.service;

import com.rescatevial.domain.Estado;
import com.rescatevial.domain.OpcionVehiculo;
import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.repository.VehiculoRepository;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DuplicateKeyException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/*
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * PRUEBAS UNITARIAS DEL SERVICIO
 * DE ADMINISTRACION DE VEHICULOS.
 *
 * PERMITE VALIDAR:
 *
 * - NORMALIZACION DE PLACAS.
 * - REGISTRO DE VEHICULOS.
 * - VEHICULOS SIN PROPIETARIO.
 * - VALIDACION DE DUPLICADOS.
 * - MODIFICACION DE PLACAS.
 * - CONFIRMACION DE REGISTROS.
 * - INTEGRIDAD DE LOS DATOS.
 * - CACHE DE CATALOGOS.
 * - SEPARACION DE VEHICULOS POR CLIENTE.
 *
 * LAS PRUEBAS UTILIZAN MOCKITO.
 *
 * NO REALIZAN INSERCIONES,
 * MODIFICACIONES NI ELIMINACIONES
 * EN LA BASE DE DATOS ORACLE.
 */

class VehiculoServiceTest {

    private final VehiculoRepository repository = mock(VehiculoRepository.class);

    private final UsuarioService usuarios = mock(UsuarioService.class);

    private final EstadoService estados = mock(EstadoService.class);

    private final VehiculoService service = new VehiculoService(
            repository,
            usuarios,
            estados);

    // ==================================================
    // CREAR VEHICULO DE PRUEBA
    // ==================================================

    private Vehiculo vehiculo(
            long id,
            String placa) {

        Vehiculo v = new Vehiculo();

        v.setId(id);

        v.setPlaca(placa);

        v.setIdUsuario(9L);

        v.setCodigoChasis("CHASIS1");

        return v;
    }

    // ==================================================
    // CONFIGURAR CATALOGOS DE PRUEBA
    // ==================================================

    private void configurarCatalogos() {

        /*
         * CONFIGURAR ESTADO ACTIVO.
         */

        Estado estado = new Estado();

        estado.setId(1L);

        estado.setNombreEstado("ACTIVO");

        when(estados.listar())
                .thenReturn(List.of(estado));

        /*
         * CONFIGURAR PROPIETARIO.
         */

        Usuario propietario = new Usuario();

        propietario.setId(9L);

        when(usuarios.getUsuarios(false))
                .thenReturn(List.of(propietario));

        /*
         * CONFIGURAR MARCA.
         */

        OpcionVehiculo marca = new OpcionVehiculo();

        marca.setId(10L);

        marca.setNombre("HYUNDAI");

        marca.setEstadoId(1L);

        /*
         * CONFIGURAR MODELO.
         */

        OpcionVehiculo modelo = new OpcionVehiculo();

        modelo.setId(20L);

        modelo.setNombre("ACCENT");

        modelo.setEstadoId(1L);

        modelo.setPadreId(10L);

        /*
         * CONFIGURAR ANIO.
         */

        OpcionVehiculo anio = new OpcionVehiculo();

        anio.setId(30L);

        anio.setNombre("2016");

        anio.setEstadoId(1L);

        anio.setPadreId(20L);

        /*
         * SIMULAR RESPUESTAS
         * DE LOS CATALOGOS DE ORACLE.
         */

        when(repository.marcas())
                .thenReturn(List.of(marca));

        when(repository.modelos())
                .thenReturn(List.of(modelo));

        when(repository.anios())
                .thenReturn(List.of(anio));
    }

    // ==================================================
    // CREAR VEHICULO NUEVO VALIDO
    // ==================================================

    private Vehiculo nuevoValido(
            String placa) {

        configurarCatalogos();

        Vehiculo v = vehiculo(0L, placa);

        v.setId(null);

        v.setIdMarca(10L);

        v.setIdModelo(20L);

        v.setIdAnio(30L);

        v.setCodigoChasis(null);

        /*
         * EL ESTADO SERA ASIGNADO
         * POR EL SERVICIO AL INSERTAR.
         */

        v.setIdEstado(null);

        return v;
    }

    // ==================================================
    // SIMULAR VEHICULO REGISTRADO EN ORACLE
    // ==================================================

    private Vehiculo vehiculoRegistrado(

            Long id,

            String placa,

            Long idUsuario) {

        Vehiculo v = new Vehiculo();

        v.setId(id);

        v.setPlaca(placa);

        v.setIdUsuario(idUsuario);

        v.setIdMarca(10L);

        v.setIdModelo(20L);

        v.setIdAnio(30L);

        v.setCodigoChasis(null);

        /*
         * CORRECCION PRINCIPAL:
         *
         * ORACLE DEBE DEVOLVER EL
         * VEHICULO CON ESTADO ACTIVO.
         */

        v.setIdEstado(1L);

        return v;
    }

    // ==================================================
    // PRUEBA 1
    // ACTUALIZAR PLACA NORMALIZADA
    // ==================================================

    @Test
    void actualizaPlacaNormalizadaConservandoVehiculo() {

        Vehiculo original = vehiculo(1L, "ABC123");

        when(repository.buscar(1L))

                .thenReturn(
                        Optional.of(original))

                .thenReturn(
                        Optional.of(
                                vehiculo(1L, "XYZ789")));

        when(repository.listar())

                .thenReturn(List.of(original));

        service.actualizarPlaca(

                1L,

                " xyz789 ");

        verify(repository).modificar(

                argThat(v ->

                Long.valueOf(1L).equals(v.getId())

                        && "XYZ789".equals(v.getPlaca())

                        && Long.valueOf(9L).equals(
                                v.getIdUsuario())

                        && "CHASIS1".equals(
                                v.getCodigoChasis())));
    }

    // ==================================================
    // PRUEBA 2
    // RECHAZAR PLACA DE OTRO VEHICULO
    // ==================================================

    @Test
    void rechazaPlacaDeOtroVehiculo() {

        when(repository.buscar(1L))

                .thenReturn(
                        Optional.of(
                                vehiculo(1L, "ABC123")));

        when(repository.listar())

                .thenReturn(
                        List.of(
                                vehiculo(2L, "XYZ789")));

        assertThrows(

                IllegalArgumentException.class,

                () -> service.actualizarPlaca(

                        1L,

                        "xyz789"));

        verify(repository, never())

                .modificar(any());
    }

    // ==================================================
    // PRUEBA 3
    // DETECTAR MODIFICACION NO CONFIRMADA
    // ==================================================

    @Test
    void detectaCuandoOracleNoGuardaElCambio() {

        when(repository.buscar(1L))

                .thenReturn(
                        Optional.of(
                                vehiculo(1L, "ABC123")))

                .thenReturn(
                        Optional.of(
                                vehiculo(1L, "ABC123")));

        when(repository.listar())

                .thenReturn(List.of());

        assertThrows(

                IllegalStateException.class,

                () -> service.actualizarPlaca(

                        1L,

                        "XYZ789"));

        verify(repository, times(1))

                .modificar(any());
    }

    // ==================================================
    // PRUEBA 4
    // RECHAZAR PLACA DUPLICADA INACTIVA
    // ==================================================

    @Test
    void noPermitePlacaEquivalenteDeOtroPropietarioInclusoInactiva() {

        Vehiculo nuevo = nuevoValido("abc123");

        Vehiculo existente = vehiculo(5L, " AbC-123 ");

        existente.setIdUsuario(99L);

        existente.setIdEstado(2L);

        when(repository.listar())

                .thenReturn(List.of(existente));

        assertThrows(

                IllegalArgumentException.class,

                () -> service.guardar(nuevo));

        verify(repository, never())

                .insertar(any());
    }

    // ==================================================
    // PRUEBA 5
    // REGISTRAR VEHICULO CON PROPIETARIO
    // ==================================================

    @Test
    void normalizaPlacaYConfirmaRegistroNuevoConTodosSusDatos() {

        Vehiculo nuevo = nuevoValido(" abc-123 ");

        /*
         * SIMULAR VEHICULO REGISTRADO
         * CORRECTAMENTE EN ORACLE.
         */

        Vehiculo creado = vehiculoRegistrado(

                7L,

                "ABC123",

                9L);

        /*
         * PRIMERA CONSULTA:
         * EL VEHICULO NO EXISTE.
         *
         * SEGUNDA CONSULTA:
         * EL VEHICULO YA FUE REGISTRADO.
         */

        when(repository.listar())

                .thenReturn(List.<Vehiculo>of())

                .thenReturn(List.of(creado));

        service.guardar(nuevo);

        /*
         * VERIFICAR INSERCION.
         */

        verify(repository, times(1))

                .insertar(

                        argThat(v ->

                        "ABC123".equals(
                                v.getPlaca())

                                && Long.valueOf(9L).equals(
                                        v.getIdUsuario())

                                && Long.valueOf(10L).equals(
                                        v.getIdMarca())

                                && Long.valueOf(20L).equals(
                                        v.getIdModelo())

                                && Long.valueOf(30L).equals(
                                        v.getIdAnio())

                                && Long.valueOf(1L).equals(
                                        v.getIdEstado())));

        /*
         * VERIFICAR IDENTIFICADOR
         * GENERADO Y DATOS FINALES.
         */

        assertEquals(
                Long.valueOf(7L),
                nuevo.getId());

        assertEquals(
                "ABC123",
                nuevo.getPlaca());

        assertEquals(
                Long.valueOf(9L),
                nuevo.getIdUsuario());

        assertEquals(
                Long.valueOf(1L),
                nuevo.getIdEstado());

        verify(repository, times(2))

                .listar();
    }

    // ==================================================
    // PRUEBA 6
    // REGISTRAR VEHICULO SIN PROPIETARIO
    // ==================================================

    @Test
    void permiteRegistrarVehiculoSinPropietario() {

        Vehiculo nuevo = nuevoValido("abc123");

        nuevo.setIdUsuario(null);

        /*
         * SIMULAR VEHICULO REGISTRADO
         * SIN PROPIETARIO Y ACTIVO.
         */

        Vehiculo creado = vehiculoRegistrado(

                7L,

                "ABC123",

                null);

        when(repository.listar())

                .thenReturn(List.<Vehiculo>of())

                .thenReturn(List.of(creado));

        service.guardar(nuevo);

        /*
         * VERIFICAR QUE NO SE ASIGNE
         * UN PROPIETARIO AUTOMATICAMENTE.
         */

        verify(repository, times(1))

                .insertar(

                        argThat(v ->

                        "ABC123".equals(
                                v.getPlaca())

                                && v.getIdUsuario() == null

                                && Long.valueOf(1L).equals(
                                        v.getIdEstado())));

        assertEquals(
                Long.valueOf(7L),
                nuevo.getId());

        assertEquals(
                "ABC123",
                nuevo.getPlaca());

        assertNull(
                nuevo.getIdUsuario());

        assertEquals(
                Long.valueOf(1L),
                nuevo.getIdEstado());

        verify(repository, times(2))

                .listar();
    }

    // ==================================================
    // PRUEBA 7
    // VALIDAR PLACA OBLIGATORIA
    // ==================================================

    @Test
    void exigePlacaAunqueSeProporcioneCodigoDeChasis() {

        Vehiculo nuevo = nuevoValido(" ");

        nuevo.setCodigoChasis("VIN123");

        var error = assertThrows(

                IllegalArgumentException.class,

                () -> service.guardar(nuevo));

        assertEquals(

                "La placa es obligatoria.",

                error.getMessage());

        verify(repository, never())

                .insertar(any());
    }

    // ==================================================
    // PRUEBA 8
    // VALIDAR PLACA DEL VEHICULO EDITADO
    // ==================================================

    @Test
    void detectaPlacaExistenteYPermiteLaPlacaDelVehiculoEditado() {

        Vehiculo existente = new Vehiculo();

        existente.setId(12L);

        existente.setPlaca("AB-C123");

        when(repository.listar())

                .thenReturn(List.of(existente));

        /*
         * LA PLACA EXISTE.
         */

        assertTrue(

                service.placaRegistrada(

                        "abc123",

                        null));

        /*
         * LA PLACA PERTENECE
         * AL VEHICULO EDITADO.
         */

        assertFalse(

                service.placaRegistrada(

                        "ABC123",

                        12L));

        /*
         * LA PLACA NO EXISTE.
         */

        assertFalse(

                service.placaRegistrada(

                        "XYZ789",

                        null));
    }

    // ==================================================
    // PRUEBA 9
    // RECHAZAR CONFIRMACION DE OTRO CLIENTE
    // ==================================================

    @Test
    void noMuestraExitoSiOracleSoloDevuelveRegistroDeOtroCliente() {

        Vehiculo nuevo = nuevoValido("ABC123");

        /*
         * EL VEHICULO DEVUELTO TIENE
         * TODOS LOS DATOS CORRECTOS,
         * EXCEPTO EL PROPIETARIO.
         */

        Vehiculo ajeno = vehiculoRegistrado(

                7L,

                "ABC123",

                99L);

        when(repository.listar())

                .thenReturn(List.<Vehiculo>of())

                .thenReturn(List.of(ajeno));

        var error = assertThrows(

                IllegalStateException.class,

                () -> service.guardar(nuevo));

        assertEquals(

                "Oracle no confirmó de forma "
                        + "inequívoca la inserción del vehículo.",

                error.getMessage());

        /*
         * NO ASIGNAR EL IDENTIFICADOR
         * DEL VEHICULO DE OTRO CLIENTE.
         */

        assertNull(
                nuevo.getId());
    }

    // ==================================================
    // PRUEBA 10
    // VALIDAR DUPLICADO CONCURRENTE
    // ==================================================

    @Test
    void traduceDuplicadoConcurrenteDeOracleEnErrorDeValidacion() {

        Vehiculo nuevo = nuevoValido("ABC123");

        when(repository.listar())

                .thenReturn(List.of());

        doThrow(

                new DuplicateKeyException(

                        "ORA-00001"))

                .when(repository)

                .insertar(any());

        var error = assertThrows(

                IllegalArgumentException.class,

                () -> service.guardar(nuevo));

        assertEquals(

                "Ya existe un vehículo con esa placa o chasis.",

                error.getMessage());

        assertInstanceOf(

                DuplicateKeyException.class,

                error.getCause());

        assertNull(
                nuevo.getId());
    }

    // ==================================================
    // PRUEBA 11
    // RECHAZAR EDICION CON PLACA DUPLICADA
    // ==================================================

    @Test
    void noPermiteEditarOtraPlacaEquivalente() {

        Vehiculo editado = nuevoValido("abc123");

        editado.setId(1L);

        when(repository.listar())

                .thenReturn(

                        List.of(

                                vehiculo(

                                        2L,

                                        "ABC-123")));

        assertThrows(

                IllegalArgumentException.class,

                () -> service.guardar(editado));

        verify(repository, never())

                .modificar(any());
    }

    // ==================================================
    // PRUEBA 12
    // RECHAZAR VEHICULO CON ESTADO INCORRECTO
    // ==================================================

    @Test
    void noConfirmaRegistroSiOracleDevuelveEstadoIncorrecto() {

        Vehiculo nuevo = nuevoValido("ABC123");

        Vehiculo creado = vehiculoRegistrado(

                7L,

                "ABC123",

                9L);

        /*
         * SIMULAR VEHICULO REGISTRADO
         * CON ESTADO INCORRECTO.
         */

        creado.setIdEstado(2L);

        when(repository.listar())

                .thenReturn(List.<Vehiculo>of())

                .thenReturn(List.of(creado));

        assertThrows(

                IllegalStateException.class,

                () -> service.guardar(nuevo));

        assertNull(
                nuevo.getId());
    }

    // ==================================================
    // PRUEBA 13
    // REUTILIZAR CATALOGOS EN CACHE
    // ==================================================

    @Test
    void reutilizaCatalogosSinConsultarOracleNuevamente() {

        configurarCatalogos();

        Vehiculo primero = vehiculoRegistrado(

                7L,

                "ABC123",

                9L);

        Vehiculo segundo = vehiculoRegistrado(

                8L,

                "XYZ789",

                9L);

        when(repository.listar())

                .thenReturn(List.of(primero))

                .thenReturn(
                        List.of(primero, segundo));

        /*
         * PRIMERA CONSULTA:
         * CARGAR CATALOGOS DESDE ORACLE.
         */

        List<Vehiculo> primeraConsulta = service.listarPorCliente(9L);

        /*
         * SEGUNDA CONSULTA:
         * REUTILIZAR CATALOGOS EN CACHE.
         *
         * LOS VEHICULOS DEBEN
         * CONSULTARSE NUEVAMENTE.
         */

        List<Vehiculo> segundaConsulta = service.listarPorCliente(9L);

        assertEquals(
                1,
                primeraConsulta.size());

        assertEquals(
                2,
                segundaConsulta.size());

        assertEquals(

                "HYUNDAI",

                segundaConsulta.get(0)
                        .getNombreMarca());

        assertEquals(

                "ACCENT",

                segundaConsulta.get(0)
                        .getNombreModelo());

        assertEquals(

                "2016",

                segundaConsulta.get(0)
                        .getAnioTexto());

        /*
         * LOS VEHICULOS SE CONSULTAN
         * DOS VECES EN ORACLE.
         */

        verify(repository, times(2))

                .listar();

        /*
         * LOS CATALOGOS SOLAMENTE
         * SE CONSULTAN UNA VEZ.
         */

        verify(repository, times(1))

                .marcas();

        verify(repository, times(1))

                .modelos();

        verify(repository, times(1))

                .anios();
    }

    // ==================================================
    // PRUEBA 14
    // VALIDAR SEPARACION DE VEHICULOS POR CLIENTE
    // ==================================================

    @Test
    void noMezclaVehiculosDeDistintosClientes() {

        configurarCatalogos();

        Vehiculo clienteUno = vehiculoRegistrado(

                7L,

                "ABC123",

                9L);

        Vehiculo clienteDos = vehiculoRegistrado(

                8L,

                "XYZ789",

                99L);

        Vehiculo sinPropietario = vehiculoRegistrado(

                10L,

                "DEF456",

                null);

        when(repository.listar())

                .thenReturn(

                        List.of(

                                clienteUno,

                                clienteDos,

                                sinPropietario));

        List<Vehiculo> resultadoClienteUno = service.listarPorCliente(9L);

        List<Vehiculo> resultadoClienteDos = service.listarPorCliente(99L);

        /*
         * CADA CLIENTE SOLAMENTE
         * DEBE RECIBIR SUS VEHICULOS.
         */

        assertEquals(

                1,

                resultadoClienteUno.size());

        assertEquals(

                1,

                resultadoClienteDos.size());

        assertEquals(

                Long.valueOf(9L),

                resultadoClienteUno.get(0)
                        .getIdUsuario());

        assertEquals(

                Long.valueOf(99L),

                resultadoClienteDos.get(0)
                        .getIdUsuario());

        assertEquals(

                "ABC123",

                resultadoClienteUno.get(0)
                        .getPlaca());

        assertEquals(

                "XYZ789",

                resultadoClienteDos.get(0)
                        .getPlaca());

        /*
         * LOS CATALOGOS SON COMPARTIDOS.
         *
         * LOS VEHICULOS NO SE COMPARTEN
         * ENTRE LOS CLIENTES.
         */

        verify(repository, times(2))

                .listar();

        verify(repository, times(1))

                .marcas();

        verify(repository, times(1))

                .modelos();

        verify(repository, times(1))

                .anios();
    }

    // ==================================================
    // PRUEBA 15
    // INVALIDAR CACHE DE CATALOGOS
    // ==================================================

    @Test
    void vuelveAConsultarCatalogosCuandoSeInvalidaCache() {

        configurarCatalogos();

        Vehiculo registrado = vehiculoRegistrado(

                7L,

                "ABC123",

                9L);

        when(repository.listar())

                .thenReturn(List.of(registrado));

        /*
         * CARGAR CACHE INICIAL.
         */

        service.listarPorCliente(9L);

        /*
         * INVALIDAR CACHE.
         */

        service.invalidarCacheCatalogos();

        /*
         * CONSULTAR NUEVAMENTE.
         */

        service.listarPorCliente(9L);

        verify(repository, times(2))

                .listar();

        verify(repository, times(2))

                .marcas();

        verify(repository, times(2))

                .modelos();

        verify(repository, times(2))

                .anios();
    }

    // ==================================================
    // PRUEBA 16
    // EVITAR CATALOGOS CUANDO NO HAY VEHICULOS
    // ==================================================

    @Test
    void noConsultaCatalogosSiClienteNoTieneVehiculos() {

        when(repository.listar())

                .thenReturn(List.of());

        List<Vehiculo> resultado = service.listarPorCliente(9L);

        assertNotNull(resultado);

        assertTrue(resultado.isEmpty());

        verify(repository, times(1))

                .listar();

        verify(repository, never())

                .marcas();

        verify(repository, never())

                .modelos();

        verify(repository, never())

                .anios();
    }

    // ==================================================
    // PRUEBA 17
    // RECHAZAR IDENTIFICADORES INVALIDOS
    // ==================================================

    @Test
    void noConsultaOracleConIdentificadorDeClienteInvalido() {

        assertTrue(

                service.listarPorCliente(null)
                        .isEmpty());

        assertTrue(

                service.listarPorCliente(0L)
                        .isEmpty());

        assertTrue(

                service.listarPorCliente(-1L)
                        .isEmpty());

        /*
         * NO DEBEN REALIZARSE CONSULTAS
         * CON IDENTIFICADORES INVALIDOS.
         */

        verifyNoInteractions(repository);
    }
}