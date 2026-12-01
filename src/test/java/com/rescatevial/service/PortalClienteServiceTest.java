package com.rescatevial.service;

import com.rescatevial.domain.*;
import com.rescatevial.repository.*;

import java.util.*;

import org.junit.jupiter.api.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.password.PasswordEncoder;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: PRUEBAS UNITARIAS DEL PORTAL
 * DEL CLIENTE, VALIDACIONES DE SEGURIDAD,
 * VEHICULOS, INCIDENTES Y DATOS PERSONALES.
 */

class PortalClienteServiceTest {

    // DEPENDENCIAS SIMULADAS

    UsuarioService usuarios = mock(UsuarioService.class);

    VehiculoService vehiculos = mock(VehiculoService.class);

    IncidenteService incidentes = mock(IncidenteService.class);

    DatoContactoService datos = mock(DatoContactoService.class);

    EstadoService estados = mock(EstadoService.class);

    PortalClienteService portal = new PortalClienteService(
            usuarios,
            vehiculos,
            incidentes,
            datos,
            estados);

    // USUARIO AUTENTICADO

    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
            "ana",
            "",
            List.of(
                    new SimpleGrantedAuthority("ROLE_CLIENT")));

    /*
     * CONFIGURACION INICIAL DE LAS PRUEBAS
     */

    @BeforeEach
    void setup() {

        Usuario u = new Usuario();

        u.setId(8L);
        u.setUsername("ana");
        u.setNombre("Ana");
        u.setPrimerApellido("Mora");

        when(usuarios.getUsuarioPorUsername("ana"))
                .thenReturn(Optional.of(u));
    }

    /*
     * VALIDAR QUE UN INVITADO NO PUEDA
     * INGRESAR AL PORTAL DEL CLIENTE
     */

    @Test
    void rechazaGuest() {

        var guest = new UsernamePasswordAuthenticationToken(
                "ana",
                "",
                List.of(
                        new SimpleGrantedAuthority("ROLE_GUEST")));

        assertThrows(
                AccessDeniedException.class,
                () -> portal.actual(guest));
    }

    /*
     * VALIDAR QUE EL ADMINISTRADOR CONSERVE
     * SU IDENTIDAD DENTRO DEL PORTAL
     */

    @Test
    void adminEnPortalSigueUsandoSuIdentidadYValidaPropiedad() {

        var admin = new UsernamePasswordAuthenticationToken(
                "ana",
                "",
                List.of(
                        new SimpleGrantedAuthority("ROLE_ADMIN")));

        assertEquals(
                8L,
                portal.actual(admin).getId());

        Incidente propio = new Incidente();

        propio.setIdUsuario(8L);

        Incidente ajeno = new Incidente();

        ajeno.setIdUsuario(99L);

        when(incidentes.buscar(3L))
                .thenReturn(Optional.of(propio));

        when(incidentes.buscar(4L))
                .thenReturn(Optional.of(ajeno));

        assertSame(
                propio,
                portal.incidentePropio(admin, 3L));

        assertThrows(
                AccessDeniedException.class,
                () -> portal.incidentePropio(admin, 4L));
    }

    /*
     * VALIDAR QUE EL CLIENTE NO PUEDA REPORTAR
     * UN VEHICULO AJENO COMO VEHICULO PROPIO
     */

    @Test
    void rechazaVehiculoAjenoAntesDeCrearIncidente() {

        Vehiculo v = new Vehiculo();

        v.setId(90L);
        v.setIdUsuario(99L);
        v.setIdEstado(1L);

        when(vehiculos.buscar(90L))
                .thenReturn(Optional.of(v));

        when(vehiculos.estadoActivo())
                .thenReturn(1L);

        assertThrows(
                AccessDeniedException.class,
                () -> portal.reportar(
                        auth,
                        90L,
                        1L,
                        1L,
                        1L,
                        1L,
                        "",
                        "Auxilio",
                        "Pedro",
                        "Soto",
                        "",
                        "88888888",
                        ""));

        verify(incidentes, never())
                .guardar(any());
    }

    /*
     * VALIDAR QUE UN CLIENTE NO PUEDA
     * CONSULTAR INCIDENTES AJENOS
     */

    @Test
    void rechazaIncidenteAjenoAunqueVehiculoSeaPropio() {

        Incidente i = new Incidente();

        i.setId(90L);
        i.setIdUsuario(99L);

        when(incidentes.buscar(90L))
                .thenReturn(Optional.of(i));

        assertThrows(
                AccessDeniedException.class,
                () -> portal.incidentePropio(auth, 90L));
    }

    /*
     * VALIDAR QUE LOS DATOS DE CONTACTO
     * UTILICEN EL USUARIO AUTENTICADO
     */

    @Test
    void reemplazaIdentidadEnContactoYEstado() {

        DatoContacto d = new DatoContacto();

        d.setIdUsuario(99L);
        d.setValor("88888888");

        portal.guardarDato(
                auth,
                "telefono",
                d,
                true);

        assertEquals(
                8L,
                d.getIdUsuario());

        verify(datos)
                .guardar("telefono", d, true);

        d.setIdUsuario(99L);

        portal.estadoDato(
                auth,
                "telefono",
                d,
                false);

        assertEquals(
                8L,
                d.getIdUsuario());

        verify(datos)
                .cambiarEstado("telefono", d, false);
    }

    /*
     * VALIDAR EL REGISTRO DE INCIDENTES
     * CON LOS DATOS DEL CLIENTE AUTENTICADO
     */

    @Test
    void reporteUsaClienteFechaEstadoYVehiculoValidados() {

        configurarReporteValido();

        portal.reportar(
                auth,
                90L,
                2L,
                1L,
                2L,
                3L,
                "Frente al parque",
                "Falla mecánica",
                " Pedro ",
                "Soto",
                "Rojas",
                "88888888",
                "ana@example.com");

        var captor = org.mockito.ArgumentCaptor.forClass(
                Incidente.class);

        verify(incidentes)
                .guardar(captor.capture());

        Incidente registrado = captor.getValue();

        assertEquals(
                8L,
                registrado.getIdCliente());

        assertEquals(
                4L,
                registrado.getIdEstado());

        assertEquals(
                "Pedro",
                registrado.getNombreReportante());

        assertEquals(
                "Soto",
                registrado.getPrimerApellidoReportante());

        assertEquals(
                "Rojas",
                registrado.getSegundoApellidoReportante());

        assertEquals(
                3L,
                registrado.getIdPrioridad());

        assertNull(
                registrado.getId());
    }

    /*
     * VALIDAR QUE UNA CONTRASENA ACTUAL
     * INCORRECTA NO MODIFIQUE LA BASE DE DATOS
     */

    @Test
    void passwordActualIncorrectaNoEscribe() {

        UsuarioRepository repo = mock(UsuarioRepository.class);

        PasswordEncoder encoder = mock(PasswordEncoder.class);

        Usuario u = new Usuario();

        u.setPassword("hash");

        when(repo.findByUsername("ana"))
                .thenReturn(Optional.of(u));

        var service = new UsuarioService(
                repo,
                encoder,
                mock(DatoContactoRepository.class),
                estados,
                mock(TipoUsuarioService.class));

        assertThrows(
                IllegalArgumentException.class,
                () -> service.cambiarPasswordPropia(
                        "ana",
                        "incorrecta",
                        "nueva1234",
                        "nueva1234"));

        verify(repo, never())
                .updateUsingProcedure(any(), any());
    }

    /*
     * VALIDAR QUE LA CONTRASENA SE CIFRE
     * Y SE CONFIRME MEDIANTE EL PROCEDIMIENTO
     * ALMACENADO
     */

    @Test
    void passwordSeCifraYSeConfirmaConElProcedimiento() {

        UsuarioRepository repo = mock(UsuarioRepository.class);

        PasswordEncoder encoder = mock(PasswordEncoder.class);

        Usuario original = new Usuario();

        original.setPassword("hashAnterior");

        Usuario actualizado = new Usuario();

        actualizado.setPassword("hashNuevo");

        when(repo.findByUsername("ana"))
                .thenAnswer(
                        new org.mockito.stubbing.Answer<Optional<Usuario>>() {

                            private final Iterator<Optional<Usuario>> respuestas = List.of(
                                    Optional.of(original),
                                    Optional.of(actualizado))
                                    .iterator();

                            @Override
                            public Optional<Usuario> answer(
                                    org.mockito.invocation.InvocationOnMock invocation) {

                                return respuestas.next();
                            }
                        });

        when(encoder.matches(
                "actual123",
                "hashAnterior"))
                .thenReturn(true);

        when(encoder.encode("nueva1234"))
                .thenReturn("hashNuevo");

        when(encoder.matches(
                "nueva1234",
                "hashNuevo"))
                .thenReturn(true);

        var service = new UsuarioService(
                repo,
                encoder,
                mock(DatoContactoRepository.class),
                estados,
                mock(TipoUsuarioService.class));

        service.cambiarPasswordPropia(
                "ana",
                "actual123",
                "nueva1234",
                "nueva1234");

        verify(repo)
                .updateUsingProcedure(
                        original,
                        "hashNuevo");
    }

    /*
     * VALIDAR QUE LOS LISTADOS DEL CLIENTE
     * NO DEVUELVAN RECURSOS AJENOS
     */

    @Test
    void listasNuncaDevuelvenRecursosAjenos() {

        IncidenteRepository repo = mock(IncidenteRepository.class);

        /*
         * EL FILTRADO POR CLIENTE SE REALIZA
         * MEDIANTE EL PROCEDIMIENTO:
         *
         * FIDE_OBTENER_INCIDENTES_POR_USUARIO_SP
         */

        Incidente propio = new Incidente();

        propio.setIdUsuario(8L);

        when(repo.findByUserId(8L))
                .thenReturn(List.of(propio));

        var service = new IncidenteService(
                repo,
                estados,
                vehiculos,
                mock(ClienteService.class),
                mock(TallerService.class));

        assertEquals(
                List.of(propio),
                service.listarPorCliente(8L));

        verify(repo)
                .findByUserId(8L);

        verify(repo, never())
                .findAll();

        // VALIDAR LOS VEHICULOS DEL CLIENTE

        VehiculoRepository vr = mock(VehiculoRepository.class);

        Vehiculo mio = new Vehiculo();

        mio.setIdUsuario(8L);

        Vehiculo otro = new Vehiculo();

        otro.setIdUsuario(99L);

        when(vr.listar())
                .thenReturn(List.of(mio, otro));

        var vs = new VehiculoService(
                vr,
                usuarios,
                estados);

        assertEquals(
                List.of(mio),
                vs.listarPorCliente(8L));
    }

    /*
     * VALIDAR QUE EL ADMINISTRADOR CONSERVE
     * EL ACCESO AL DASHBOARD ADMINISTRATIVO
     */

    @Test
    void loginAdminConservaDashboardInclusoConClient()
            throws Exception {

        var admin = new UsernamePasswordAuthenticationToken(
                "admin",
                "",
                List.of(
                        new SimpleGrantedAuthority("ROLE_ADMIN"),
                        new SimpleGrantedAuthority("ROLE_CLIENT")));

        var response = new org.springframework.mock.web.MockHttpServletResponse();

        new com.rescatevial.SecurityConfig()
                .authenticationSuccessHandler()
                .onAuthenticationSuccess(
                        new org.springframework.mock.web.MockHttpServletRequest(),
                        response,
                        admin);

        assertEquals(
                "/dashboard",
                response.getRedirectedUrl());
    }

    /*
     * VALIDAR QUE EL REGISTRO DE VEHICULOS
     * UTILICE EL USUARIO AUTENTICADO
     */

    @Test
    void agregarVehiculoSiempreCreaUnoNuevoParaElUsuarioAutenticado() {

        Vehiculo manipulado = new Vehiculo();

        manipulado.setId(42L);
        manipulado.setIdUsuario(99L);
        manipulado.setIdEstado(2L);

        manipulado.setPlaca("ABC123");
        manipulado.setIdMarca(1L);
        manipulado.setIdModelo(2L);
        manipulado.setIdAnio(3L);

        portal.agregarVehiculo(
                auth,
                manipulado);

        var captor = org.mockito.ArgumentCaptor.forClass(
                Vehiculo.class);

        verify(vehiculos)
                .guardar(captor.capture());

        Vehiculo nuevo = captor.getValue();

        assertNull(
                nuevo.getId());

        assertNull(
                nuevo.getIdEstado());

        assertEquals(
                8L,
                nuevo.getIdUsuario());

        assertEquals(
                "ABC123",
                nuevo.getPlaca());

        assertEquals(
                2L,
                nuevo.getIdModelo());
    }

    /*
     * VALIDAR QUE EL INCIDENTE NO PUEDA
     * REGISTRARSE CON UN NOMBRE DE CONTACTO
     * VACIO O DEMASIADO LARGO
     */

    @Test
    void reporteRechazaContactoVacioYNombreDemasiadoLargo() {

        /*
         * CONFIGURAR UN VEHICULO PROPIO Y ACTIVO,
         * ADEMAS DE LOS CATALOGOS NECESARIOS.
         *
         * ESTO PERMITE SUPERAR LAS VALIDACIONES
         * DE SEGURIDAD Y COMPROBAR DIRECTAMENTE
         * LA VALIDACION DEL NOMBRE DEL CONTACTO.
         */

        configurarReporteValido();

        // NOMBRES NO VALIDOS

        List<String> nombresInvalidos = Arrays.asList(
                null,
                "",
                "   ",
                "a".repeat(101));

        // COMPROBAR CADA NOMBRE

        for (String nombre : nombresInvalidos) {

            assertThrows(
                    IllegalArgumentException.class,
                    () -> portal.reportar(
                            auth,
                            90L,
                            2L,
                            1L,
                            2L,
                            3L,
                            "Frente al parque",
                            "Auxilio",
                            nombre,
                            "Soto",
                            "Rojas",
                            "88888888",
                            "ana@example.com"));
        }

        // VERIFICAR QUE NO SE REGISTRE EL INCIDENTE

        verify(incidentes, never())
                .guardar(any());
    }

    // ------------------------------------------ METODOS AUXILIARES

    /*
     * CONFIGURAR LOS DATOS VALIDOS PARA
     * LAS PRUEBAS DE REGISTRO DE INCIDENTES
     *
     * DESCRIPCION:
     * SIMULA UN VEHICULO PROPIO Y ACTIVO,
     * TIPO DE INCIDENTE, PRIORIDAD, ESTADO
     * Y CATALOGOS DE UBICACION VALIDOS.
     *
     * NO REALIZA CONEXIONES A ORACLE.
     */

    private void configurarReporteValido() {

        // VEHICULO DEL CLIENTE AUTENTICADO

        Vehiculo v = new Vehiculo();

        v.setId(90L);
        v.setIdUsuario(8L);
        v.setIdEstado(1L);

        when(vehiculos.buscar(90L))
                .thenReturn(Optional.of(v));

        when(vehiculos.estadoActivo())
                .thenReturn(1L);

        // TIPO DE INCIDENTE

        OpcionIncidente tipo = new OpcionIncidente();

        tipo.setId(2L);

        when(incidentes.tipos())
                .thenReturn(List.of(tipo));

        // PRIORIDAD DEL INCIDENTE

        OpcionIncidente prioridad = new OpcionIncidente();

        prioridad.setId(3L);
        prioridad.setEtiqueta("MEDIA");

        when(incidentes.prioridades())
                .thenReturn(List.of(prioridad));

        // ESTADO DEL INCIDENTE

        Estado e = new Estado();

        e.setId(4L);
        e.setNombreEstado("REPORTADO");

        when(estados.listar())
                .thenReturn(List.of(e));

        // PROVINCIA

        OpcionUbicacion p = new OpcionUbicacion();

        p.setId(1L);

        when(datos.provincias())
                .thenReturn(List.of(p));

        // CANTON

        OpcionUbicacion c = new OpcionUbicacion();

        c.setId(2L);
        c.setIdPadre(1L);

        when(datos.cantones())
                .thenReturn(List.of(c));

        // DISTRITO

        OpcionUbicacion d = new OpcionUbicacion();

        d.setId(3L);
        d.setIdPadre(2L);

        when(datos.distritos())
                .thenReturn(List.of(d));
    }
}