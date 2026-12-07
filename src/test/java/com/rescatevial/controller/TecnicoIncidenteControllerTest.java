package com.rescatevial.controller;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.InspeccionRealRepository;
import com.rescatevial.service.AsignacionTecnico;
import com.rescatevial.service.DespachoService;
import com.rescatevial.service.UnidadService;
import com.rescatevial.service.TecnicoAtencion;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.UsuarioService;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.Authentication;
import org.springframework.http.HttpStatus;
import org.springframework.ui.ExtendedModelMap;
import org.springframework.web.servlet.mvc.support.RedirectAttributesModelMap;
import org.springframework.web.server.ResponseStatusException;

class TecnicoIncidenteControllerTest {

        @Test
        void listaAsignacionesDelUsuarioAutenticado() {
                IncidenteService incidentes = mock(IncidenteService.class);
                UsuarioService usuarios = mock(UsuarioService.class);
                TecnicoAtencion atencion = mock(TecnicoAtencion.class);
                TecnicoIncidenteController controller = new TecnicoIncidenteController(incidentes, usuarios, atencion,
                                mock(AsignacionTecnico.class),
                                mock(DespachoService.class), mock(UnidadService.class),
                                mock(com.rescatevial.service.HistorialIncidente.class),
                                mock(com.rescatevial.service.TallerService.class),
                                mock(com.rescatevial.service.ServicioGrua.class),
                                new com.rescatevial.service.PersonalTallerSimulado(),
                                mock(InspeccionRealRepository.class),
                                mock(com.rescatevial.service.FacturacionIncidenteService.class));
                Authentication authentication = mock(Authentication.class);
                when(authentication.getName()).thenReturn("tecnico_prueba");
                Usuario tecnico = new Usuario();
                tecnico.setId(17L);
                when(usuarios.getUsuarioPorUsername("tecnico_prueba")).thenReturn(Optional.of(tecnico));

                assertEquals(
                                "tecnico/incidentes/listado",
                                controller.listar(new ExtendedModelMap(), authentication));

                verify(incidentes).listarAsignadosA(17L);
        }

        @Test
        void muestraDetalleSoloSiEstaAsignado() {
                IncidenteService incidentes = mock(IncidenteService.class);
                UsuarioService usuarios = mock(UsuarioService.class);
                TecnicoAtencion atencion = mock(TecnicoAtencion.class);
                TecnicoIncidenteController controller = new TecnicoIncidenteController(incidentes, usuarios, atencion,
                                mock(AsignacionTecnico.class),
                                mock(DespachoService.class), mock(UnidadService.class),
                                mock(com.rescatevial.service.HistorialIncidente.class),
                                mock(com.rescatevial.service.TallerService.class),
                                mock(com.rescatevial.service.ServicioGrua.class),
                                new com.rescatevial.service.PersonalTallerSimulado(),
                                mock(InspeccionRealRepository.class),
                                mock(com.rescatevial.service.FacturacionIncidenteService.class));
                Authentication authentication = mock(Authentication.class);
                when(authentication.getName()).thenReturn("tecnico_prueba");
                Usuario tecnico = new Usuario();
                tecnico.setId(17L);
                when(usuarios.getUsuarioPorUsername("tecnico_prueba")).thenReturn(Optional.of(tecnico));
                Incidente asignado = new Incidente();
                asignado.setId(5L);
                when(incidentes.listarAsignadosA(17L)).thenReturn(List.of(asignado));
                when(incidentes.buscarDetalle(5L)).thenReturn(Optional.of(asignado));
                when(incidentes.vehiculoDetalle(5L)).thenReturn(Optional.empty());

                ExtendedModelMap model = new ExtendedModelMap();
                assertEquals("tecnico/incidentes/detalle", controller.detalle(5L, model, authentication));
                assertEquals(asignado, model.get("incidente"));

                ResponseStatusException error = assertThrows(
                                ResponseStatusException.class,
                                () -> controller.detalle(6L, new ExtendedModelMap(), authentication));
                assertEquals(HttpStatus.FORBIDDEN, error.getStatusCode());
        }

        @Test
        void iniciaSoloElPrimeroDelOrdenConUnidad() {
                IncidenteService incidentes = mock(IncidenteService.class);
                UsuarioService usuarios = mock(UsuarioService.class);
                TecnicoAtencion atencion = mock(TecnicoAtencion.class);
                // Unidad 3 del taller 7 (la del técnico) y unidad 4 de otro taller.
                DespachoService despacho = mock(DespachoService.class);
                var unidad3 = new com.rescatevial.domain.UnidadDisponibleDespacho();
                unidad3.setId(3L);
                var unidad4 = new com.rescatevial.domain.UnidadDisponibleDespacho();
                unidad4.setId(4L);
                when(despacho.unidadesDisponibles()).thenReturn(List.of(unidad3, unidad4));
                var personal = new com.rescatevial.service.PersonalTallerSimulado();
                personal.asignarUsuario(17L, 7L);
                personal.asignarUnidad(3L, 7L);
                personal.asignarUnidad(4L, 8L);
                TecnicoIncidenteController controller = new TecnicoIncidenteController(incidentes, usuarios, atencion,
                                mock(AsignacionTecnico.class),
                                despacho, mock(UnidadService.class),
                                mock(com.rescatevial.service.HistorialIncidente.class),
                                mock(com.rescatevial.service.TallerService.class),
                                mock(com.rescatevial.service.ServicioGrua.class),
                                personal, mock(InspeccionRealRepository.class),
                                mock(com.rescatevial.service.FacturacionIncidenteService.class));
                Authentication authentication = mock(Authentication.class);
                when(authentication.getName()).thenReturn("tecnico_prueba");
                Usuario tecnico = new Usuario();
                tecnico.setId(17L);
                when(usuarios.getUsuarioPorUsername("tecnico_prueba")).thenReturn(Optional.of(tecnico));
                Incidente primero = incidente(5L, 4L);
                Incidente segundo = incidente(6L, 4L);
                when(incidentes.listarAsignadosA(17L)).thenReturn(List.of(segundo, primero));

                // El segundo del orden queda bloqueado.
                controller.salir(6L, 3L, 100L, authentication, new RedirectAttributesModelMap());
                verify(atencion, never()).registrarSalida(eq(6L), any(), any(), any());

                // Sin unidad, con una unidad de otro taller o con odómetro inválido no se
                // inicia.
                controller.salir(5L, null, 100L, authentication, new RedirectAttributesModelMap());
                controller.salir(5L, 4L, 100L, authentication, new RedirectAttributesModelMap());
                controller.salir(5L, 3L, -1L, authentication, new RedirectAttributesModelMap());
                verify(atencion, never()).registrarSalida(eq(5L), any(), any(), any());

                assertEquals("redirect:/tecnico/incidentes/5",
                                controller.salir(5L, 3L, 12345L, authentication, new RedirectAttributesModelMap()));
                verify(atencion).registrarSalida(5L, 17L, 3L, 12345L);

                assertThrows(ResponseStatusException.class,
                                () -> controller.salir(9L, 3L, 100L, authentication, new RedirectAttributesModelMap()));
        }

        @Test
        void noIniciaSiTieneOtroEnAtencion() {
                IncidenteService incidentes = mock(IncidenteService.class);
                UsuarioService usuarios = mock(UsuarioService.class);
                TecnicoAtencion atencion = mock(TecnicoAtencion.class);
                TecnicoIncidenteController controller = new TecnicoIncidenteController(incidentes, usuarios, atencion,
                                mock(AsignacionTecnico.class),
                                mock(DespachoService.class), mock(UnidadService.class),
                                mock(com.rescatevial.service.HistorialIncidente.class),
                                mock(com.rescatevial.service.TallerService.class),
                                mock(com.rescatevial.service.ServicioGrua.class),
                                new com.rescatevial.service.PersonalTallerSimulado(),
                                mock(InspeccionRealRepository.class),
                                mock(com.rescatevial.service.FacturacionIncidenteService.class));
                Authentication authentication = mock(Authentication.class);
                when(authentication.getName()).thenReturn("tecnico_prueba");
                Usuario tecnico = new Usuario();
                tecnico.setId(17L);
                when(usuarios.getUsuarioPorUsername("tecnico_prueba")).thenReturn(Optional.of(tecnico));
                when(incidentes.listarAsignadosA(17L)).thenReturn(List.of(incidente(5L, 4L), incidente(7L, 6L)));

                var redirect = new RedirectAttributesModelMap();
                controller.salir(5L, 3L, 100L, authentication, redirect);
                verify(atencion, never()).registrarSalida(any(), any(), any(), any());
                assertEquals("Termina primero el incidente #7, que está en atención.",
                                redirect.getFlashAttributes().get("mensajeError"));
        }

        private static Incidente incidente(Long id, Long estado) {
                Incidente incidente = new Incidente();
                incidente.setId(id);
                incidente.setIdEstado(estado);
                return incidente;
        }

        @Test
        void registraLlegadaSoloDelTecnicoAsignado() {
                IncidenteService incidentes = mock(IncidenteService.class);
                UsuarioService usuarios = mock(UsuarioService.class);
                TecnicoAtencion atencion = mock(TecnicoAtencion.class);
                TecnicoIncidenteController controller = new TecnicoIncidenteController(incidentes, usuarios, atencion,
                                mock(AsignacionTecnico.class),
                                mock(DespachoService.class), mock(UnidadService.class),
                                mock(com.rescatevial.service.HistorialIncidente.class),
                                mock(com.rescatevial.service.TallerService.class),
                                mock(com.rescatevial.service.ServicioGrua.class),
                                new com.rescatevial.service.PersonalTallerSimulado(),
                                mock(InspeccionRealRepository.class),
                                mock(com.rescatevial.service.FacturacionIncidenteService.class));
                Authentication authentication = mock(Authentication.class);
                when(authentication.getName()).thenReturn("tecnico_prueba");
                Usuario tecnico = new Usuario();
                tecnico.setId(17L);
                when(usuarios.getUsuarioPorUsername("tecnico_prueba")).thenReturn(Optional.of(tecnico));
                Incidente asignado = new Incidente();
                asignado.setId(5L);
                when(incidentes.listarAsignadosA(17L)).thenReturn(List.of(asignado));

                assertEquals("redirect:/tecnico/incidentes/5",
                                controller.llegar(5L, 12360L, authentication, new RedirectAttributesModelMap()));
                verify(atencion).registrarLlegada(5L, 17L, 12360L);
                assertThrows(ResponseStatusException.class,
                                () -> controller.llegar(6L, 100L, authentication, new RedirectAttributesModelMap()));
        }
}
