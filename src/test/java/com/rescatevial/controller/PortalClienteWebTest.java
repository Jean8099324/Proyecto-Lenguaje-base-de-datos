package com.rescatevial.controller;

import com.rescatevial.domain.DatoContacto;
import com.rescatevial.domain.Estado;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.OpcionIncidente;
import com.rescatevial.domain.OpcionUbicacion;
import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Vehiculo;

import com.rescatevial.service.UsuarioService;
import com.rescatevial.service.DatoContactoService;
import com.rescatevial.service.VehiculoService;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.EstadoService;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.time.LocalDate;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import org.springframework.web.context.WebApplicationContext;

import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import org.springframework.mock.web.MockHttpSession;

import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.web.csrf.CsrfToken;

import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.client.authentication.OAuth2AuthenticationToken;

import static org.mockito.Mockito.*;
import static org.junit.jupiter.api.Assertions.*;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/*
 * PRUEBAS DEL PORTAL DEL CLIENTE
 *
 * DESCRIPCION:
 * VALIDAR EL FUNCIONAMIENTO DEL PORTAL,
 * REGISTRO DE VEHICULOS, INCIDENTES,
 * DATOS DE CONTACTO Y SEGURIDAD.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@SpringBootTest(properties = {
                "logging.level.root=ERROR",
                "logging.level.org.springframework=ERROR"
})
class PortalClienteWebTest {

        @Autowired
        WebApplicationContext context;

        @Autowired
        FilterChainProxy security;

        @MockitoBean
        UsuarioService usuarios;

        @MockitoBean
        DatoContactoService datos;

        @MockitoBean
        VehiculoService vehiculos;

        @MockitoBean
        IncidenteService incidentes;

        @MockitoBean
        EstadoService estados;

        MockMvc mvc;

        /*
         * CREAR SESION DE PRUEBA
         */
        MockHttpSession session(String role) {

                MockHttpSession s = new MockHttpSession();

                s.setAttribute(
                                "SPRING_SECURITY_CONTEXT",
                                new SecurityContextImpl(
                                                new UsernamePasswordAuthenticationToken(
                                                                "ana",
                                                                "",
                                                                List.of(
                                                                                new SimpleGrantedAuthority(
                                                                                                "ROLE_" + role)))));

                s.setAttribute(
                                "nombreUsuario",
                                "Ana Mora");

                s.setAttribute(
                                "usernameUsuario",
                                "ana");

                return s;
        }

        /*
         * CONFIGURACION INICIAL
         */
        @BeforeEach
        void setup() {

                mvc = MockMvcBuilders
                                .webAppContextSetup(context)
                                .addFilters(security)
                                .build();

                Usuario u = new Usuario();

                u.setId(8L);
                u.setUsername("ana");
                u.setNombre("Ana");
                u.setPrimerApellido("Mora");
                u.setPassword("hash");

                when(usuarios.getUsuarioPorUsername("ana"))
                                .thenReturn(Optional.of(u));
        }

        /*
         * PRUEBA 1
         *
         * VALIDAR INFORMACION Y FORMULARIOS
         * DEL PORTAL DEL CLIENTE.
         */
        @Test
        void renderizaPortalConTodosLosDatosYFormularios()
                        throws Exception {

                DatoContacto correo = new DatoContacto();

                correo.setValor("ana@example.com");
                correo.setNombreEstado("ACTIVO");

                DatoContacto otro = new DatoContacto();

                otro.setValor("otro@example.com");
                otro.setNombreEstado("ACTIVO");

                when(datos.correos(8L))
                                .thenReturn(List.of(correo, otro));

                DatoContacto tel = new DatoContacto();

                tel.setValor("88888888");
                tel.setNombreEstado("ACTIVO");

                when(datos.telefonos(8L))
                                .thenReturn(List.of(tel));

                DatoContacto dir = new DatoContacto();

                dir.setIdProvincia(1L);
                dir.setIdCanton(1L);
                dir.setIdDistrito(1L);

                dir.setNombreProvincia("San José");
                dir.setNombreCanton("Central");
                dir.setNombreDistrito("Carmen");

                dir.setNombreEstado("ACTIVO");

                when(datos.direcciones(8L))
                                .thenReturn(List.of(dir));

                Vehiculo v = new Vehiculo();

                v.setId(4L);
                v.setPlaca("ABC123");

                when(vehiculos.listarPorCliente(8L))
                                .thenReturn(List.of(v));

                Incidente i = new Incidente();

                i.setId(2L);
                i.setEstadoEtiqueta("REPORTADO");

                when(incidentes.listarPorCliente(8L))
                                .thenReturn(List.of(i));

                /*
                 * CONSULTAR PAGINA PRINCIPAL
                 * DEL PORTAL DEL CLIENTE.
                 */
                String html = mvc.perform(

                                get("/cliente/inicio")
                                                .session(session("CLIENT")))

                                .andExpect(status().isOk())

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                /*
                 * VALIDAR FORMULARIOS Y CAMPOS
                 * DISPONIBLES EN EL PORTAL.
                 */
                for (String texto : List.of(

                                "ABC123",
                                "REPORTADO",
                                "/logout",
                                "_csrf",
                                "Nombre del contacto",
                                "name=\"nombreContacto\"",
                                "name=\"primerApellidoContacto\"",
                                "name=\"segundoApellidoContacto\"",
                                "son obligatorios",
                                "name=\"correo\"",
                                "Otras señas")) {

                        assertTrue(
                                        html.contains(texto),
                                        texto);
                }

                /*
                 * CONSULTAR INFORMACION DE LA CUENTA
                 *
                 * CORRECCION:
                 * DECLARAR LA VARIABLE CUENTA ANTES
                 * DE VALIDAR SU CONTENIDO.
                 */
                String cuenta = mvc.perform(

                                get("/cliente/cuenta")
                                                .session(session("CLIENT")))

                                .andExpect(status().isOk())

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                /*
                 * VALIDAR DATOS DE LA CUENTA
                 */
                for (String texto : List.of(

                                "ana@example.com",
                                "otro@example.com",
                                "88888888",
                                "Mi información",
                                "Mis datos de contacto",
                                "Direcciones registradas",
                                "/cliente/password",
                                "/cliente/perfil",
                                "Cambiar mi contraseña")) {

                        assertTrue(
                                        cuenta.contains(texto),
                                        texto);
                }

                /*
                 * EL CLIENTE NO DEBE VISUALIZAR
                 * EL MENU ADMINISTRATIVO.
                 */
                assertFalse(
                                html.contains("href=\"/usuarios"));
        }

        /*
         * PRUEBA 2
         *
         * VALIDAR RESTRICCION DE RUTAS
         * ADMINISTRATIVAS.
         */
        @Test
        void clienteNoAccedeARutasAdministrativas()
                        throws Exception {

                for (String ruta : List.of(

                                "/dashboard",
                                "/usuarios/listado",
                                "/usuarios/roles",
                                "/clientes",
                                "/personal",
                                "/unidades",
                                "/despacho",
                                "/reparaciones/listado",
                                "/repuestos/listado",
                                "/facturas/listado",
                                "/configuracion",
                                "/incidentes/listado",
                                "/vehiculos",
                                "/incidentes/clientes",
                                "/datos-contacto")) {

                        mvc.perform(

                                        get(ruta)
                                                        .session(session("CLIENT")))

                                        .andExpect(status().isForbidden())

                                        .andExpect(
                                                        forwardedUrl("/error/403"));
                }
        }

        /*
         * PRUEBA 3
         *
         * VALIDAR ACCESO DE USUARIOS
         * INVITADOS Y ANONIMOS.
         */
        @Test
        void guestYAnonimoNoEntran()
                        throws Exception {

                mvc.perform(

                                get("/cliente/inicio")
                                                .session(session("GUEST")))

                                .andExpect(status().isForbidden());

                mvc.perform(

                                get("/cliente/inicio"))

                                .andExpect(status().is3xxRedirection());
        }

        /*
         * PRUEBA 4
         *
         * VALIDAR RUTAS INTERNAS DEL
         * REGISTRO MEDIANTE GITHUB.
         */
        @Test
        void registroGithubPendientePuedeUsarSusRutasInternas()
                        throws Exception {

                var pendiente = List.of(

                                new SimpleGrantedAuthority(
                                                "ROLE_GITHUB_PENDING"));

                var github = new DefaultOAuth2User(

                                pendiente,

                                Map.of(
                                                "localUsername", "github-1",
                                                "login", "ana",
                                                "id", 1),

                                "localUsername");

                MockHttpSession s = new MockHttpSession();

                s.setAttribute(

                                "SPRING_SECURITY_CONTEXT",

                                new SecurityContextImpl(

                                                new OAuth2AuthenticationToken(
                                                                github,
                                                                pendiente,
                                                                "github")));

                var login = mvc.perform(

                                get("/login")
                                                .session(s))

                                .andReturn();

                CsrfToken csrf = (CsrfToken) login
                                .getRequest()
                                .getAttribute(CsrfToken.class.getName());

                for (String ruta : List.of(

                                "/registro/github/enviar-codigo",
                                "/registro/github/verificar")) {

                        mvc.perform(

                                        post(ruta)

                                                        .session(s)

                                                        .param(
                                                                        csrf.getParameterName(),
                                                                        csrf.getToken())

                                                        .param(
                                                                        "correo",
                                                                        "no-es-correo")

                                                        .param(
                                                                        "codigo",
                                                                        "000000"))

                                        .andExpect(r -> assertNotEquals(

                                                        403,

                                                        r.getResponse().getStatus(),

                                                        ruta + " no debe negar el acceso "
                                                                        + "durante el registro con GitHub"));
                }

                mvc.perform(

                                get("/dashboard")
                                                .session(s))

                                .andExpect(status().isForbidden());
        }

        /*
         * PRUEBA 5
         *
         * VALIDAR CUENTAS DE GITHUB
         * SIN CONTRASENA LOCAL.
         */
        @Test
        void cuentaDeGithubSinContrasenaNoMuestraElCambioDeContrasena()
                        throws Exception {

                Usuario github = new Usuario();

                github.setId(9L);
                github.setUsername("ana");

                when(usuarios.getUsuarioPorUsername("ana"))
                                .thenReturn(Optional.of(github));

                var s = session("CLIENT");

                s.setAttribute(
                                "inicialesUsuario",
                                "");

                s.setAttribute(
                                "nombreUsuario",
                                "");

                String cuenta = mvc.perform(

                                get("/cliente/cuenta")
                                                .session(s))

                                .andExpect(status().isOk())

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                assertTrue(
                                cuenta.contains(
                                                "inicia sesión con GitHub"));

                assertTrue(
                                cuenta.contains(
                                                "action=\"/cliente/password/crear\""),

                                "Ofrece crear contraseña");

                assertFalse(
                                cuenta.contains(
                                                "action=\"/cliente/password\""),

                                "No pide la contraseña actual");

                assertTrue(
                                cuenta.contains("bi-person-fill"),

                                "Sin iniciales se muestra el ícono de persona");
        }

        /*
         * PRUEBA 6
         *
         * VALIDAR QUE SOLAMENTE UNA SESION
         * DE GITHUB PUEDA CREAR CONTRASENA.
         */
        @Test
        void soloUnaSesionDeGithubPuedeCrearContrasena()
                        throws Exception {

                var s = session("CLIENT");

                var inicio = mvc.perform(

                                get("/cliente/inicio")
                                                .session(s))

                                .andReturn();

                CsrfToken csrf = (CsrfToken) inicio
                                .getRequest()
                                .getAttribute(CsrfToken.class.getName());

                mvc.perform(

                                post("/cliente/password/crear")

                                                .session(s)

                                                .param(
                                                                csrf.getParameterName(),
                                                                csrf.getToken())

                                                .param(
                                                                "nueva",
                                                                "clave-segura-1")

                                                .param(
                                                                "confirmacion",
                                                                "clave-segura-1"))

                                .andExpect(status().isForbidden());

                verify(
                                usuarios,
                                never())

                                .crearPasswordGithub(
                                                any(),
                                                any(),
                                                any());
        }

        /*
         * PRUEBA 7
         *
         * VALIDAR MENU DE ROLES
         * DEL ADMINISTRADOR.
         */
        @Test
        void adminConservaMenuDeRoles()
                        throws Exception {

                mvc.perform(

                                get("/usuarios/roles")
                                                .session(session("ADMIN")))

                                .andExpect(status().isOk());
        }

        /*
         * PRUEBA 8
         *
         * VALIDAR PAGINA DE ERROR Y
         * RESTRICCION DE INCIDENTES AJENOS.
         */
        @Test
        void errorAmigableYDetalleAjenoDevuelven403()
                        throws Exception {

                var s = session("CLIENT");

                String html = mvc.perform(

                                get("/error/403")
                                                .session(s))

                                .andExpect(status().isForbidden())

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                assertTrue(
                                html.contains("Volver a mi portal"));

                assertFalse(
                                html.contains("Whitelabel"));

                Incidente ajeno = new Incidente();

                ajeno.setIdUsuario(99L);

                when(incidentes.buscar(123L))
                                .thenReturn(Optional.of(ajeno));

                mvc.perform(

                                get("/cliente/incidentes/123")
                                                .session(s))

                                .andExpect(status().isForbidden());
        }

        /*
         * PRUEBA 9
         *
         * VALIDAR RESTRICCION DE OPERACIONES
         * ADMINISTRATIVAS MEDIANTE POST.
         */
        @Test
        void postAdministrativoRechazadoRenderiza403SinError405()
                        throws Exception {

                var s = session("CLIENT");

                var inicio = mvc.perform(

                                get("/cliente/inicio")
                                                .session(s))

                                .andReturn();

                CsrfToken csrf = (CsrfToken) inicio
                                .getRequest()
                                .getAttribute(CsrfToken.class.getName());

                mvc.perform(

                                post("/vehiculos/guardar")

                                                .session(s)

                                                .param(
                                                                csrf.getParameterName(),
                                                                csrf.getToken()))

                                .andExpect(status().isForbidden())

                                .andExpect(
                                                forwardedUrl("/error/403"));

                /*
                 * MOCKMVC NO EJECUTA AUTOMATICAMENTE
                 * LOS FORWARDS DEL CONTENEDOR.
                 */
                String html = mvc.perform(

                                post("/error/403")

                                                .session(s)

                                                .with(request -> {

                                                        request.setDispatcherType(
                                                                        jakarta.servlet.DispatcherType.FORWARD);

                                                        return request;
                                                })

                                                .requestAttr(

                                                                jakarta.servlet.RequestDispatcher.FORWARD_REQUEST_URI,

                                                                "/vehiculos/guardar")

                                                .param(
                                                                csrf.getParameterName(),
                                                                csrf.getToken()))

                                .andExpect(status().isForbidden())

                                .andExpect(
                                                view().name("error/403"))

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                assertTrue(
                                html.contains("Volver a mi portal"));

                assertFalse(
                                html.contains("Whitelabel"));

                verify(
                                vehiculos,
                                never())

                                .guardar(any());
        }

        /*
         * PRUEBA 10
         *
         * VALIDAR PROTECCION CSRF Y
         * PROPIETARIO DE LOS DATOS.
         */
        @Test
        void noAceptaPostSinCsrfYPropietarioSiempreEsSesion()
                        throws Exception {

                var s = session("CLIENT");

                mvc.perform(

                                post("/cliente/datos/telefono")

                                                .session(s)

                                                .param(
                                                                "valor",
                                                                "88888888"))

                                .andExpect(status().isForbidden());

                var result = mvc.perform(

                                get("/cliente/inicio")
                                                .session(s))

                                .andExpect(status().isOk())

                                .andReturn();

                CsrfToken token = (CsrfToken) result
                                .getRequest()
                                .getAttribute(CsrfToken.class.getName());

                mvc.perform(

                                post("/cliente/datos/telefono")

                                                .session(s)

                                                .param(
                                                                token.getParameterName(),
                                                                token.getToken())

                                                .param(
                                                                "valor",
                                                                "88888888")

                                                .param(
                                                                "idUsuario",
                                                                "99")

                                                .param(
                                                                "idEstado",
                                                                "2"))

                                .andExpect(status().is3xxRedirection())

                                .andExpect(
                                                redirectedUrl("/cliente/inicio"));

                var captor = ArgumentCaptor.forClass(
                                DatoContacto.class);

                verify(datos).guardar(

                                eq("telefono"),

                                captor.capture(),

                                eq(false));

                assertEquals(

                                8L,

                                captor.getValue().getIdUsuario());

                assertNull(

                                captor.getValue().getIdEstado());
        }

        /*
         * PRUEBA 11
         *
         * VALIDAR VISUALIZACION DE
         * INCIDENTES PROPIOS.
         */
        @Test
        void detallePropioRenderizaElMenuYLectorDeEstado()
                        throws Exception {

                Incidente propio = new Incidente();

                propio.setId(3L);
                propio.setIdUsuario(8L);
                propio.setDetalles("Falla propia");
                propio.setEstadoEtiqueta("REPORTADO");

                when(incidentes.buscar(3L))
                                .thenReturn(Optional.of(propio));

                when(incidentes.listarPorCliente(8L))
                                .thenReturn(List.of(propio));

                String html = mvc.perform(

                                get("/cliente/incidentes/3")
                                                .session(session("CLIENT")))

                                .andExpect(status().isOk())

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                assertTrue(
                                html.contains("Falla propia"));

                assertTrue(
                                html.contains("REPORTADO"));

                assertTrue(
                                html.contains("sidebar"));
        }

        /*
         * PRUEBA 12
         *
         * VALIDAR ACCESO A INCIDENTES
         * PROPIOS Y RESTRICCION DE AJENOS.
         */
        @Test
        void adminYClientePuedenAbrirPortalYDetallePropioSinAccederAlAjeno()
                        throws Exception {

                Incidente propio = new Incidente();

                propio.setId(3L);
                propio.setIdUsuario(8L);

                propio.setDetalles("Reporte propio");
                propio.setEstadoEtiqueta("REPORTADO");

                propio.setFechaReporte(
                                LocalDate.of(2026, 11, 16));

                propio.setHoraReporte("08:30:00");

                Incidente ajeno = new Incidente();

                ajeno.setId(4L);
                ajeno.setIdUsuario(99L);

                when(incidentes.buscar(3L))
                                .thenReturn(Optional.of(propio));

                when(incidentes.buscar(4L))
                                .thenReturn(Optional.of(ajeno));

                when(incidentes.listarPorCliente(8L))
                                .thenReturn(List.of(propio));

                for (String rol : List.of(
                                "ADMIN",
                                "CLIENT")) {

                        var s = session(rol);

                        mvc.perform(

                                        get("/cliente/inicio")
                                                        .session(s))

                                        .andExpect(status().isOk());

                        String html = mvc.perform(

                                        get("/cliente/incidentes/3")
                                                        .session(s))

                                        .andExpect(status().isOk())

                                        .andExpect(
                                                        view().name("cliente/incidente"))

                                        .andReturn()
                                        .getResponse()
                                        .getContentAsString(StandardCharsets.UTF_8);

                        assertTrue(
                                        html.contains("Reporte propio"));

                        mvc.perform(

                                        get("/cliente/incidentes/4")
                                                        .session(s))

                                        .andExpect(status().isForbidden());
                }
        }

        /*
         * PRUEBA 13
         *
         * VALIDAR FORMULARIO DE VEHICULOS
         * SIN SELECTOR DE PROPIETARIO.
         */
        @Test
        void formularioCompartidoPermiteAgregarSinSelectorDePropietario()
                        throws Exception {

                String html = mvc.perform(

                                get("/cliente/vehiculos/nuevo")
                                                .session(session("CLIENT")))

                                .andExpect(status().isOk())

                                .andExpect(
                                                view().name("vehiculos/formulario"))

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                assertTrue(
                                html.contains(
                                                "/cliente/vehiculos/guardar"));

                assertTrue(
                                html.contains(
                                                "data-plate-check-url=\"/cliente/vehiculos/validar-placa\""));

                assertTrue(
                                html.contains(
                                                "El veh&iacute;culo quedar&aacute; asociado a tu cuenta.")

                                                || html.contains(
                                                                "El vehículo quedará asociado a tu cuenta."));

                assertTrue(
                                html.contains("idMarca"));

                assertTrue(
                                html.contains("/js/vehiculos.js"));

                assertTrue(
                                html.contains("_csrf"));

                assertFalse(
                                html.contains("seleccionar-cliente"));

                assertFalse(
                                html.contains("name=\"idUsuario\""));

                assertFalse(
                                html.contains("/js/cliente-propietario.js"));
        }

        /*
         * PRUEBA 14
         *
         * VALIDAR CONSULTA DE PLACAS
         * REGISTRADAS.
         */
        @Test
        void clientePuedeConsultarSiLaPlacaYaEstaRegistrada()
                        throws Exception {

                when(vehiculos.placaRegistrada(
                                "ABC123",
                                null))

                                .thenReturn(true);

                mvc.perform(

                                get("/cliente/vehiculos/validar-placa")

                                                .session(session("CLIENT"))

                                                .param(
                                                                "placa",
                                                                "ABC123"))

                                .andExpect(status().isOk())

                                .andExpect(
                                                content().json(
                                                                "{\"duplicada\":true}"));

                verify(vehiculos).placaRegistrada(

                                "ABC123",

                                null);
        }

        /*
         * PRUEBA 15
         *
         * VALIDAR QUE NO SE PUEDA MANIPULAR
         * EL PROPIETARIO, ESTADO O ID
         * DE UN VEHICULO.
         */
        @Test
        void altaVehiculoIgnoraPropietarioEstadoEIdManipulados()
                        throws Exception {

                var s = session("CLIENT");

                var resultado = mvc.perform(

                                get("/cliente/vehiculos/nuevo")
                                                .session(s))

                                .andReturn();

                CsrfToken csrf = (CsrfToken) resultado
                                .getRequest()
                                .getAttribute(CsrfToken.class.getName());

                mvc.perform(

                                post("/cliente/vehiculos/guardar")

                                                .session(s)

                                                .param(
                                                                csrf.getParameterName(),
                                                                csrf.getToken())

                                                .param("placa", "ABC123")
                                                .param("idMarca", "1")
                                                .param("idModelo", "2")
                                                .param("idAnio", "3")

                                                .param("idUsuario", "99")
                                                .param("id", "42")
                                                .param("idEstado", "2"))

                                .andExpect(status().is3xxRedirection())

                                .andExpect(
                                                redirectedUrl(
                                                                "/cliente/inicio#mis-vehiculos"));

                var captor = ArgumentCaptor.forClass(
                                Vehiculo.class);

                verify(vehiculos).guardar(
                                captor.capture());

                assertEquals(

                                8L,

                                captor.getValue().getIdUsuario());

                assertNull(
                                captor.getValue().getId());

                assertNull(
                                captor.getValue().getIdEstado());
        }

        /*
         * PRUEBA 16
         *
         * VALIDAR QUE UN VEHICULO CON
         * DATOS INCOMPLETOS NO SE GUARDE.
         */
        @Test
        void altaVehiculoInvalidaConservaFormularioYNoGuarda()
                        throws Exception {

                var s = session("CLIENT");

                var resultado = mvc.perform(

                                get("/cliente/vehiculos/nuevo")
                                                .session(s))

                                .andReturn();

                CsrfToken csrf = (CsrfToken) resultado
                                .getRequest()
                                .getAttribute(CsrfToken.class.getName());

                mvc.perform(

                                post("/cliente/vehiculos/guardar")

                                                .session(s)

                                                .param(
                                                                csrf.getParameterName(),
                                                                csrf.getToken())

                                                .param(
                                                                "placa",
                                                                "ABC123"))

                                .andExpect(status().isOk())

                                .andExpect(
                                                view().name("vehiculos/formulario"))

                                .andExpect(

                                                model().attributeHasFieldErrors(

                                                                "vehiculoForm",

                                                                "idMarca",

                                                                "idModelo",

                                                                "idAnio"));

                verify(
                                vehiculos,
                                never())

                                .guardar(any());
        }

        /*
         * PRUEBA 17
         *
         * VALIDAR QUE EL ADMINISTRADOR
         * CONSERVE EL SELECTOR DE CLIENTE.
         */
        @Test
        void formularioAdminConservaPropietarioYAccionOriginal()
                        throws Exception {

                String html = mvc.perform(

                                get("/vehiculos/nuevo")
                                                .session(session("ADMIN")))

                                .andExpect(status().isOk())

                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8);

                assertTrue(
                                html.contains("/vehiculos/guardar"));

                assertTrue(
                                html.contains("seleccionar-cliente"));

                assertTrue(
                                html.contains("/js/cliente-propietario.js"));
        }

        /*
         * PRUEBA 18
         *
         * VALIDAR REGISTRO DE INCIDENTES
         * DESDE EL PORTAL DEL CLIENTE.
         *
         * EL USUARIO DEBE OBTENERSE DE
         * LA SESION AUTENTICADA Y NO
         * DE LOS PARAMETROS DEL FORMULARIO.
         */
        @Test
        void enviarReporteUsaLaAccionRenderizadaYRegistraAlClienteAutenticado()
                        throws Exception {

                var s = session("CLIENT");

                /*
                 * CONFIGURAR VEHICULO PROPIO
                 */
                Vehiculo v = new Vehiculo();

                v.setId(4L);
                v.setIdUsuario(8L);
                v.setIdEstado(1L);
                v.setPlaca("ABC123");

                when(vehiculos.listarPorCliente(8L))
                                .thenReturn(List.of(v));

                when(vehiculos.buscar(4L))
                                .thenReturn(Optional.of(v));

                when(vehiculos.estadoActivo())
                                .thenReturn(1L);

                /*
                 * CONFIGURAR TIPO DE INCIDENTE
                 */
                OpcionIncidente tipo = new OpcionIncidente();

                tipo.setId(2L);
                tipo.setEtiqueta("Falla mecánica");

                when(incidentes.tipos())
                                .thenReturn(List.of(tipo));

                /*
                 * CONFIGURAR PRIORIDAD
                 */
                OpcionIncidente prioridad = new OpcionIncidente();

                prioridad.setId(3L);
                prioridad.setEtiqueta("MEDIA");

                when(incidentes.prioridades())
                                .thenReturn(List.of(prioridad));

                /*
                 * CONFIGURAR ESTADO REPORTADO
                 */
                Estado estado = new Estado();

                estado.setId(4L);
                estado.setNombreEstado("REPORTADO");

                when(estados.listar())
                                .thenReturn(List.of(estado));

                /*
                 * CONFIGURAR PROVINCIA
                 */
                OpcionUbicacion p = new OpcionUbicacion();

                p.setId(1L);
                p.setNombre("San José");

                /*
                 * CONFIGURAR CANTON
                 */
                OpcionUbicacion c = new OpcionUbicacion();

                c.setId(2L);
                c.setIdPadre(1L);
                c.setNombre("Central");

                /*
                 * CONFIGURAR DISTRITO
                 */
                OpcionUbicacion d = new OpcionUbicacion();

                d.setId(3L);
                d.setIdPadre(2L);
                d.setNombre("Carmen");

                when(datos.provincias())
                                .thenReturn(List.of(p));

                when(datos.cantones())
                                .thenReturn(List.of(c));

                when(datos.distritos())
                                .thenReturn(List.of(d));

                /*
                 * CONSULTAR PORTAL DEL CLIENTE
                 */
                var inicio = mvc.perform(

                                get("/cliente/inicio")
                                                .session(s))

                                .andExpect(status().isOk())

                                .andReturn();

                String html = inicio

                                .getResponse()

                                .getContentAsString(
                                                StandardCharsets.UTF_8);

                /*
                 * IDENTIFICAR FORMULARIO DE INCIDENTES
                 */
                var forms = Pattern.compile(

                                "<form\\b([^>]*)>(.*?)</form>",

                                Pattern.DOTALL)

                                .matcher(html);

                String attributes = null;

                while (forms.find()) {

                        if (forms.group(2).contains(
                                        "Enviar reporte")) {

                                attributes = forms.group(1);

                                break;
                        }
                }

                assertNotNull(

                                attributes,

                                "El botón debe pertenecer a un formulario");

                /*
                 * VALIDAR ACCION DEL FORMULARIO
                 */
                var action = Pattern.compile(

                                "action=\"([^\"]+)\"")

                                .matcher(attributes);

                assertTrue(

                                action.find(),

                                "El formulario debe tener una acción explícita");

                assertEquals(

                                "/cliente/incidentes",

                                action.group(1));

                assertTrue(

                                attributes.contains(
                                                "method=\"post\""));

                /*
                 * RECUPERAR TOKEN CSRF
                 */
                CsrfToken csrf = (CsrfToken) inicio

                                .getRequest()

                                .getAttribute(
                                                CsrfToken.class.getName());

                /*
                 * ENVIAR FORMULARIO DE INCIDENTE
                 *
                 * SE UTILIZA EL MODO PROPIO
                 * DEL NUEVO FORMULARIO.
                 */
                mvc.perform(

                                post(action.group(1))

                                                .session(s)

                                                .param(
                                                                csrf.getParameterName(),
                                                                csrf.getToken())

                                                .param(
                                                                "modoVehiculo",
                                                                "PROPIO")

                                                .param(
                                                                "idVehiculo",
                                                                "4")

                                                .param(
                                                                "idTipoIncidente",
                                                                "2")

                                                .param(
                                                                "idProvincia",
                                                                "1")

                                                .param(
                                                                "idCanton",
                                                                "2")

                                                .param(
                                                                "idDistrito",
                                                                "3")

                                                .param(
                                                                "detalles",
                                                                "Falla mecánica")

                                                .param(
                                                                "otrasSenas",
                                                                "Frente al parque")

                                                .param(
                                                                "nombreContacto",
                                                                "Pedro")

                                                .param(
                                                                "primerApellidoContacto",
                                                                "Soto")

                                                .param(
                                                                "segundoApellidoContacto",
                                                                "Mora")

                                                .param(
                                                                "telefono",
                                                                "88888888")

                                                .param(
                                                                "correo",
                                                                "")

                                                .param(
                                                                "idUsuario",
                                                                "99"))

                                .andExpect(status().is3xxRedirection())

                                .andExpect(
                                                redirectedUrl("/cliente/inicio"))

                                .andExpect(

                                                flash().attributeExists(
                                                                "mensajeExito"))

                                .andExpect(result -> {

                                        Object mensaje = result

                                                        .getFlashMap()

                                                        .get("mensajeExito");

                                        assertNotNull(mensaje);

                                        assertFalse(
                                                        mensaje.toString().isBlank());
                                });

                /*
                 * RECUPERAR INCIDENTE REGISTRADO
                 */
                var captor = ArgumentCaptor.forClass(
                                Incidente.class);

                verify(incidentes).guardar(
                                captor.capture());

                /*
                 * VALIDAR QUE EL INCIDENTE
                 * PERTENEZCA AL CLIENTE AUTENTICADO.
                 */
                assertEquals(

                                8L,

                                captor.getValue().getIdCliente());

                assertEquals(

                                "Pedro",

                                captor.getValue().getNombreReportante());
        }
}