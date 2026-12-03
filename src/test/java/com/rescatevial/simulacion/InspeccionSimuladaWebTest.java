package com.rescatevial.simulacion;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.rescatevial.domain.*;
import com.rescatevial.service.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/** Recorre el flujo completo por HTTP y renderiza cada pantalla para detectar errores de plantilla. */
@SpringBootTest(properties = {"logging.level.root=ERROR", "logging.level.org.springframework=ERROR",
        "inspecciones.real.enabled=false"})
class InspeccionSimuladaWebTest {
    @Autowired WebApplicationContext context;
    @Autowired FilterChainProxy security;
    @Autowired SimulacionInspeccionService simulacion;
    @MockitoBean IncidenteService incidentes;
    @MockitoBean UnidadService unidades;
    @MockitoBean PersonalService personal;
    @MockitoBean TallerService talleres;
    @MockitoBean RepuestoService repuestos;
    @MockitoBean UsuarioService usuarios;
    @MockitoBean EstadoService estados;
    @MockitoBean DatoContactoService datos;
    MockMvc mvc;
    MockHttpSession sesion;

    @BeforeEach void setup() throws Exception {
        simulacion.reiniciarTodo();
        mvc = MockMvcBuilders.webAppContextSetup(context).addFilters(security).build();
        sesion = new MockHttpSession();
        sesion.setAttribute("SPRING_SECURITY_CONTEXT", new SecurityContextImpl(new UsernamePasswordAuthenticationToken(
                "admin", "", List.of(new SimpleGrantedAuthority("ROLE_ADMIN")))));
        sesion.setAttribute("nombreUsuario", "Administrador");
        sesion.setAttribute("usernameUsuario", "admin");

        Incidente incidente = new Incidente();
        incidente.setId(42L);
        incidente.setPlacaVehiculo("ABC123");
        incidente.setTipoEtiqueta("AVERIA MECANICA");
        incidente.setPrioridadEtiqueta("MEDIA");
        incidente.setEstadoEtiqueta("REPORTADO");
        incidente.setUbicacionEtiqueta("San José, Montes de Oca");
        when(incidentes.listarPagina(anyInt(), anyInt()))
                .thenReturn(new IncidenteService.IncidentesPaginados(List.of(incidente), 1, 1, 1));
        when(incidentes.buscarDetalle(42L)).thenReturn(Optional.of(incidente));

        when(unidades.listar()).thenReturn(List.of(unidad(10L, "Unidad 10", "UNIDAD MOVIL DE ASISTENCIA TECNICA"),
                unidad(20L, "Grúa 20", "GRUA DE PLATAFORMA")));
        Usuario tecnico = new Usuario();
        tecnico.setId(7L);
        tecnico.setNombre("Ana");
        tecnico.setPrimerApellido("Mora");
        tecnico.setTipoUsuarioNombre("TECNICO VIAL");
        when(personal.listar()).thenReturn(List.of(tecnico));
        Taller taller = new Taller();
        taller.setId(3L);
        taller.setNombreTaller("Taller Central");
        taller.setNombreEstado("ACTIVO");
        when(talleres.listar()).thenReturn(List.of(taller));
        when(talleres.buscar(3L)).thenReturn(Optional.of(taller));
        Repuesto bateria = new Repuesto();
        bateria.setIdRepuesto(5L);
        bateria.setNombreRepuesto("Batería 12V");
        bateria.setPrecioUnitario(new BigDecimal("45000"));
        bateria.setIdEstado(1L);
        when(repuestos.listar()).thenReturn(List.of(bateria));
    }

    static Unidad unidad(long id, String nombre, String tipo) {
        Unidad u = new Unidad();
        u.setId(id);
        u.setNombre(nombre);
        u.setTipoNombre(tipo);
        u.setEstadoNombre("DISPONIBLE");
        return u;
    }

    CsrfToken token;

    String pagina(String ruta) throws Exception {
        var resultado = mvc.perform(get(ruta).session(sesion)).andExpect(status().isOk()).andReturn();
        token = (CsrfToken) resultado.getRequest().getAttribute(CsrfToken.class.getName());
        return resultado.getResponse().getContentAsString(StandardCharsets.UTF_8);
    }

    void accion(String accion, String... parametros) throws Exception {
        if (token == null) pagina("/inspecciones/42");
        var peticion = post("/inspecciones/42/" + accion).session(sesion).param(token.getParameterName(), token.getToken());
        for (int i = 0; i < parametros.length; i += 2) peticion.param(parametros[i], parametros[i + 1]);
        var flash = mvc.perform(peticion).andExpect(status().is3xxRedirection()).andReturn().getFlashMap();
        assertNull(flash.get("mensajeError"), () -> accion + ": " + flash.get("mensajeError"));
    }

    @Test void recorreElFlujoConGruaYTallerRenderizandoCadaPaso() throws Exception {
        assertTrue(pagina("/inspecciones").contains("Modo simulación"));
        assertTrue(pagina("/inspecciones/42").contains("Iniciar simulación"));

        accion("iniciar");
        assertTrue(pagina("/inspecciones/42").contains("Asignar unidad técnica e inspector"));
        accion("asignar-unidad", "idUnidad", "10", "idPersona", "7");
        accion("salir", "odometro", "1000");
        accion("llegar", "odometro", "1025");
        assertTrue(pagina("/inspecciones/42").contains("Finalizar inspección"));
        accion("agregar-repuesto", "idRepuesto", "5", "cantidad", "1");
        accion("finalizar-inspeccion", "diagnostico", "No enciende", "resultado", "REQUIERE_GRUA", "idTaller", "3");
        assertTrue(pagina("/inspecciones/42").contains("Asignar grúa"));
        accion("decidir-km", "cual", "visita", "decision", "APROBADO");
        accion("asignar-grua", "idUnidad", "20", "idPersona", "7");
        accion("grua-salir");
        accion("grua-llegar");
        accion("grua-cargado", "odometro", "500");
        accion("recibir", "odometro", "540");
        String conKmGrua = pagina("/inspecciones/42");
        assertTrue(conKmGrua.contains("Kilometraje adicional · grúa"));
        accion("decidir-km", "cual", "grua", "decision", "EXONERADO", "motivo", "Cortesía");
        accion("revisar");
        accion("cotizar", "monto", "150000");
        accion("aprobar-cotizacion");
        accion("terminar-reparacion");
        accion("entregar", "dias", "5");

        String fin = pagina("/inspecciones/42");
        assertTrue(fin.contains("INCIDENTE_FINALIZADO"));
        assertTrue(fin.contains("Almacenaje"));
        assertTrue(pagina("/inspecciones").contains("Incidente · Finalizado"));
        verifyNoMoreInteractionsConEscrituras();
    }

    /** La simulación solo consulta: nunca llama a métodos que escriban en la base de datos. */
    void verifyNoMoreInteractionsConEscrituras() throws Exception {
        verify(talleres, never()).guardar(any());
        verify(personal, never()).guardar(any());
        verify(repuestos, never()).modificar(any());
        verifyNoInteractions(estados);
    }
}
