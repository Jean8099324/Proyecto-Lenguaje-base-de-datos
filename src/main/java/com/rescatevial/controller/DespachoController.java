package com.rescatevial.controller;

import com.rescatevial.service.AsignacionTecnico;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Usuario;
import com.rescatevial.service.DespachoService;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.PersonalTaller;
import com.rescatevial.service.ServicioGrua;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.TecnicoAtencion;
import com.rescatevial.service.UsuarioService;
import java.util.List;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/despacho")
public class DespachoController {
    private final DespachoService despachoService;
    private final UsuarioService usuarioService;
    private final AsignacionTecnico asignacionTecnico;
    private final IncidenteService incidenteService;
    private final TecnicoAtencion atencion;
    private final TallerService talleres;
    private final ServicioGrua servicioGrua;
    private final PersonalTaller personalTaller;

    public DespachoController(DespachoService despachoService, UsuarioService usuarioService,
            AsignacionTecnico asignacionTecnico, IncidenteService incidenteService,
            TecnicoAtencion atencion, TallerService talleres, ServicioGrua servicioGrua,
            PersonalTaller personalTaller) {
        this.personalTaller = personalTaller;
        this.servicioGrua = servicioGrua;
        this.atencion = atencion;
        this.talleres = talleres;
        this.despachoService = despachoService;
        this.usuarioService = usuarioService;
        this.asignacionTecnico = asignacionTecnico;
        this.incidenteService = incidenteService;
    }

    /**
     * Orden de atención de un técnico, solo de consulta: primero que llega, primero
     * que sale.
     */
    public record ColaTecnico(Usuario tecnico, List<Long> enAtencion, List<FilaCola> pendientes) {
        public String nombre() {
            return tecnico.getNombre() + " " + tecnico.getPrimerApellido();
        }
    }

    /**
     * Un pendiente en la cola: posición 1 = el siguiente que atenderá el técnico.
     */
    public record FilaCola(int posicion, Long incidente, String placa,
            String observaciones, String asignado) {
    }

    @GetMapping
    public String pantalla(@RequestParam(defaultValue = "1") int pagina, Model model) {
        int tamanioPagina = 10;
        int paginaSolicitada = Math.max(1, pagina);
        var resultado = despachoService.pendientes(paginaSolicitada, tamanioPagina);
        long totalPendientes = resultado.total();
        int totalPaginas = (int) Math.max(1, (totalPendientes + tamanioPagina - 1) / tamanioPagina);
        int paginaActual = Math.min(paginaSolicitada, totalPaginas);
        if (paginaActual != paginaSolicitada) {
            resultado = despachoService.pendientes(paginaActual, tamanioPagina);
        }
        var unidades = despachoService.unidadesDisponibles();
        // ACCIÓN SIMULADA: Oracle aún los ve como REPORTADO; se ocultan los ya
        // asignados en memoria.
        var pendientes = resultado.incidentes().stream()
                .filter(incidente -> asignacionTecnico.asignacion(incidente.getId()).isEmpty())
                .toList();
        totalPendientes -= resultado.incidentes().size() - pendientes.size();
        model.addAttribute("incidentesPendientes", pendientes);
        // Sin inspección: Despacho puede pedir la grúa directo (incidente en estado 3).
        model.addAttribute("pedirGrua", !servicioGrua.conTurnos());
        model.addAttribute("gruaSolicitada", pendientes.stream()
                .map(incidente -> incidente.getId())
                .filter(id -> servicioGrua.servicio(id).isPresent())
                .collect(java.util.stream.Collectors.toSet()));
        model.addAttribute("unidadesDisponibles", unidades);
        model.addAttribute("tecnicos", usuarioService.tecnicosActivos());
        // Despacho elige el taller de cada incidente y solo ve los inspectores de ese
        // taller.
        model.addAttribute("talleresDespacho", talleres.disponibles(null));
        model.addAttribute("tallerDeTecnico", personalTaller.usuarios());
        model.addAttribute("totalPendientes", totalPendientes);
        model.addAttribute("paginaActual", paginaActual);
        model.addAttribute("totalPaginas", totalPaginas);
        model.addAttribute("inicioRegistro", totalPendientes == 0 ? 0 : (paginaActual - 1) * tamanioPagina + 1);
        model.addAttribute("finRegistro", Math.min((long) paginaActual * tamanioPagina, totalPendientes));
        model.addAttribute("totalUnidades", unidades.size());
        model.addAttribute("colas", colas());
        model.addAttribute("bolsaGrua", bolsaGrua());
        var turnos = servicioGrua.turnos();
        model.addAttribute("turnosGrua", turnos.stream()
                .map(t -> new TurnoOperador(t.operadorNombre(), t.gruaEtiqueta(), nombreTaller(t.taller()),
                        servicioGrua.enCurso(t.operador()).map(item -> item.incidente()).orElse(null)))
                .toList());
        // Alerta por taller: hay casos esperando y ningún operador en turno de ese
        // taller está libre.
        // Sin turnos (Oracle) no se sabe quién está trabajando: no se muestra la
        // alerta.
        model.addAttribute("talleresSinOperador",
                !servicioGrua.conTurnos() ? List.of()
                        : servicioGrua.porTomar().stream()
                                .map(item -> item.taller())
                                .distinct()
                                .filter(taller -> turnos.stream().noneMatch(t -> Objects.equals(t.taller(), taller)
                                        && servicioGrua.disponible(t.operador())))
                                .map(this::nombreTaller)
                                .toList());
        return "despacho/listado";
    }

    /*
     * Pide la grúa sin inspección: el caso queda en la bolsa del taller del
     * incidente.
     */
    @PostMapping("/pedir-grua")
    public String pedirGrua(@RequestParam Long idIncidente, RedirectAttributes redirect) {
        try {
            if (servicioGrua.conTurnos()) {
                throw new IllegalStateException(
                        "La modalidad con turnos no admite esta solicitud directa desde despacho.");
            }
            servicioGrua.solicitar(idIncidente, null);
            redirect.addFlashAttribute("mensajeExito", "Grúa solicitada para el incidente #"
                    + String.format("%06d", idIncidente) + ".");
        } catch (Exception ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "redirect:/despacho";
    }

    @PostMapping("/asignar")
    public String asignar(@RequestParam Long idIncidente,
            @RequestParam(required = false) Long idTaller,
            @RequestParam Long idResponsable,
            @RequestParam(required = false) String observaciones,
            Authentication authentication,
            RedirectAttributes redirect) {
        try {
            boolean tecnicoActivo = usuarioService.tecnicosActivos().stream()
                    .anyMatch(tecnico -> Objects.equals(tecnico.getId(), idResponsable));
            if (!tecnicoActivo) {
                throw new IllegalArgumentException(
                        "Seleccione un técnico activo válido para el incidente.");
            }
            if (idTaller == null || talleres.disponibles(null).stream()
                    .noneMatch(t -> Objects.equals(t.getId(), idTaller))) {
                throw new IllegalArgumentException("Seleccione un taller activo para el incidente.");
            }
            if (!personalTaller.usuarioEnTaller(idResponsable, idTaller)) {
                throw new IllegalArgumentException("El técnico seleccionado no pertenece a ese taller.");
            }

            // El incidente se asigna a una persona; el técnico elige la unidad al iniciar.
            asignacionTecnico.asignar(idIncidente, idResponsable, idTaller, observaciones,
                    authentication == null ? null : authentication.getName());
            redirect.addFlashAttribute("mensajeExito", "Técnico asignado al incidente #"
                    + String.format("%06d", idIncidente) + ".");
        } catch (Exception ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "redirect:/despacho";
    }

    /**
     * Caso D en la bolsa de grúa, tal como lo ve Despacho (solo consulta: lo toma
     * el operador).
     */
    public record CasoBolsa(int posicion, Long incidente, String placa, String taller, String hallazgos, String desde) {
    }

    /**
     * Operador en turno: con qué grúa y qué servicio atiende (null = disponible).
     */
    public record TurnoOperador(String operador, String grua, String taller, Long atendiendo) {
    }

    private String nombreTaller(Long taller) {
        return taller == null ? "Sin taller"
                : talleres.buscar(taller).map(t -> t.getNombreTaller()).orElse("Taller #" + taller);
    }

    private List<CasoBolsa> bolsaGrua() {
        var formato = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm");
        var bolsa = servicioGrua.porTomar();
        List<CasoBolsa> casos = new java.util.ArrayList<>();
        // Cada taller tiene su propia bolsa: la posición se cuenta dentro del taller de
        // destino.
        var posiciones = new java.util.HashMap<Long, Integer>();
        for (var s : bolsa) {
            int posicion = posiciones.merge(s.taller() == null ? -1L : s.taller(), 1, (a, b) -> a + b);
            var inspeccion = atencion.finalizacion(s.incidente()).orElse(null);
            casos.add(new CasoBolsa(posicion, s.incidente(),
                    incidenteService.buscar(s.incidente()).map(item -> item.getPlacaVehiculo()).orElse(null),
                    nombreTaller(s.taller()),
                    inspeccion == null ? null : inspeccion.hallazgos(),
                    s.solicitud().format(formato)));
        }
        return casos;
    }

    /*
     * Colas de los técnicos activos que tienen algo asignado. En modo real:
     * FIDE_OBTENER_COLA_INSPECTOR_SP.
     */
    private List<ColaTecnico> colas() {
        var formato = java.time.format.DateTimeFormatter.ofPattern("dd/MM HH:mm");
        return usuarioService.tecnicosActivos().stream()
                .map(tecnico -> {
                    var todas = asignacionTecnico.asignacionesDe(tecnico.getId());
                    List<Long> enAtencion = todas.stream()
                            .filter(item -> item.enAtencion())
                            .map(item -> item.incidente())
                            .toList();
                    var pendientes = asignacionTecnico.pendientesDe(tecnico.getId());
                    List<FilaCola> filas = new java.util.ArrayList<>();
                    for (int i = 0; i < pendientes.size(); i++) {
                        var a = pendientes.get(i);
                        Incidente incidente = incidenteService.buscar(a.incidente()).orElse(null);
                        filas.add(new FilaCola(i + 1, a.incidente(),
                                incidente == null ? null : incidente.getPlacaVehiculo(),
                                a.observaciones(), a.fechaAsignacion().format(formato)));
                    }
                    return new ColaTecnico(tecnico, enAtencion, filas);
                })
                .filter(c -> !c.enAtencion().isEmpty() || !c.pendientes().isEmpty())
                .toList();
    }
}
