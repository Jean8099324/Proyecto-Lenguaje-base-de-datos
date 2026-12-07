package com.rescatevial.controller;

import com.rescatevial.domain.Incidente;
import com.rescatevial.repository.InspeccionRealRepository;
import org.springframework.beans.factory.annotation.Value;
import com.rescatevial.service.AsignacionTecnico;
import com.rescatevial.service.DespachoService;
import com.rescatevial.service.HistorialIncidente;
import com.rescatevial.service.ServicioGrua;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.UnidadService;
import com.rescatevial.domain.UnidadDisponibleDespacho;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.TecnicoAtencion;
import com.rescatevial.service.UsuarioService;
import com.rescatevial.domain.Usuario;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.server.ResponseStatusException;

@Controller
@RequestMapping("/tecnico/incidentes")
public class TecnicoIncidenteController {

    private final InspeccionRealRepository inventarios;

    @Value("${rescatevial.inspecciones.real:false}")
    private boolean inspeccionesReales;

    private final IncidenteService incidenteService;
    private final UsuarioService usuarioService;
    private final TecnicoAtencion atencion;
    private final AsignacionTecnico asignaciones;
    private final DespachoService despacho;
    private final UnidadService unidades;
    private final HistorialIncidente historial;
    private final TallerService talleres;
    private final ServicioGrua servicioGrua;
    private final com.rescatevial.service.PersonalTaller personalTaller;

    /*
     * Estados que cuentan como "en atención": UNIDAD EN CAMINO, EN ATENCIÓN y
     * TRASLADO.
     */
    private static final Set<Long> EN_ATENCION = Set.of(5L, 6L, 7L);
    private static final long ASIGNADO = 4L;

    public TecnicoIncidenteController(
            IncidenteService incidenteService,
            UsuarioService usuarioService,
            TecnicoAtencion atencion,
            AsignacionTecnico asignaciones,
            DespachoService despacho,
            UnidadService unidades,
            HistorialIncidente historial,
            TallerService talleres,
            ServicioGrua servicioGrua,
            com.rescatevial.service.PersonalTaller personalTaller,
            InspeccionRealRepository inventarios) {
        this.inventarios = inventarios;
        this.personalTaller = personalTaller;
        this.talleres = talleres;
        this.servicioGrua = servicioGrua;
        this.incidenteService = incidenteService;
        this.usuarioService = usuarioService;
        this.atencion = atencion;
        this.asignaciones = asignaciones;
        this.despacho = despacho;
        this.unidades = unidades;
        this.historial = historial;
    }

    /**
     * Cola del técnico: el que está atendiendo, los pendientes en orden y el resto
     * (anteriores).
     */
    public record Cola(List<Incidente> enAtencion, List<Incidente> orden, List<Incidente> anteriores) {
        boolean ocupado(Long excepto) {
            return enAtencion.stream().anyMatch(i -> !i.getId().equals(excepto));
        }
    }

    @GetMapping({ "", "/" })
    public String listar(Model model, Authentication authentication) {
        model.addAttribute("cola", cola(tecnico(authentication).getId()));
        return "tecnico/incidentes/listado";
    }

    /*
     * DETALLE DE UN INCIDENTE: SOLO SI ESTÁ ASIGNADO AL TÉCNICO AUTENTICADO
     */
    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Model model, Authentication authentication) {
        Usuario responsable = tecnico(authentication);
        validarAsignacion(id, responsable);
        Incidente incidente = incidenteService.buscarDetalle(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        conEstadoSimulado(incidente);
        model.addAttribute("incidente", incidente);
        var vehiculo = incidenteService.vehiculoDetalle(incidente.getIdVehiculo()).orElse(null);
        model.addAttribute("vehiculo", vehiculo);
        Long clienteId = vehiculo != null && vehiculo.getIdCliente() != null
                ? vehiculo.getIdCliente()
                : incidente.getIdUsuario();
        var cliente = clienteId == null ? null : usuarioService.getUsuarioPorId(clienteId).orElse(null);
        model.addAttribute("clienteDetalle", cliente);
        model.addAttribute("contactosIncidente", incidenteService.contactos(id));
        var salida = atencion.salida(id).orElse(null);
        model.addAttribute("salida", salida);
        model.addAttribute("llegada", atencion.llegada(id).orElse(null));
        model.addAttribute("eventos", historial.eventos(id));
        var finalizacion = atencion.finalizacion(id).orElse(null);
        model.addAttribute("finalizacion", finalizacion);
        model.addAttribute("servicioGrua", servicioGrua.servicio(id).orElse(null));
        if (finalizacion != null && finalizacion.taller() != null) {
            model.addAttribute("tallerFinalizacion", talleres.buscar(finalizacion.taller())
                    .map(t -> t.getNombreTaller()).orElse("Taller #" + finalizacion.taller()));
        }
        if (Long.valueOf(6L).equals(incidente.getIdEstado()) && finalizacion == null) {
            model.addAttribute("talleres", talleres.disponibles(null));
        }
        model.addAttribute("unidadSalida", salida == null ? null
                : unidades.buscar(salida.unidad()).map(u -> u.getNombre()).orElse("Unidad #" + salida.unidad()));
        if (Long.valueOf(ASIGNADO).equals(incidente.getIdEstado()) && salida == null) {
            Long tecnicoId = tecnico(authentication).getId();
            List<UnidadDisponibleDespacho> libres = unidadesLibres(tecnicoId);
            model.addAttribute("sinTaller", personalTaller.tallerDeUsuario(tecnicoId).isEmpty());
            model.addAttribute("bloqueo", bloqueo(id, cola(tecnicoId)));
            model.addAttribute("unidades", libres);
            model.addAttribute("unidadSugerida", atencion.ultimaUnidad(tecnicoId)
                    .filter(u -> libres.stream().anyMatch(l -> u.equals(l.getId())))
                    .orElse(null));
        }
        // INVENTARIO REAL: NO UTILIZAR EXISTENCIAS EN ATENCIONES SIMULADAS.
        model.addAttribute("inventarioAutorizado", false);
        model.addAttribute("inventario", List.of());
        if (inventarioRealHabilitado(id, authentication)
                && Long.valueOf(6L).equals(incidente.getIdEstado())) {
            try {
                Long taller = inventarios.obtenerTallerInspeccion(id, responsable.getId());
                if (taller != null) {
                    var existencias = inventarios.inventarioPorInspeccion(id, responsable.getId());
                    model.addAttribute("inventario", existencias);
                    model.addAttribute("idTallerInventario", taller);
                    model.addAttribute("inventarioAutorizado", true);
                }
            } catch (DataAccessException error) {
                model.addAttribute("mensajeInventario", "No se pudo consultar el inventario del taller.");
            }
        }
        return "tecnico/incidentes/detalle";
    }

    /*
     * INICIAR (= SALIR): EL TÉCNICO ELIGE LA UNIDAD Y REGISTRA FECHA, HORA Y
     * ODÓMETRO DE SALIDA.
     * SOLO EL PRIMERO DEL ORDEN DE ATENCIÓN Y SIN OTRO INCIDENTE EN ATENCIÓN.
     */
    @PostMapping("/{id}/salir")
    public String salir(
            @PathVariable Long id,
            @RequestParam(required = false) Long idUnidad,
            @RequestParam(required = false) Long kilometrajeInicial,
            Authentication authentication,
            RedirectAttributes redirect) {
        Usuario responsable = tecnico(authentication);
        validarAsignacion(id, responsable);
        String bloqueo = bloqueo(id, cola(responsable.getId()));
        if (bloqueo != null) {
            redirect.addFlashAttribute("mensajeError", bloqueo);
            return "redirect:/tecnico/incidentes/" + id;
        }
        if (idUnidad == null) {
            redirect.addFlashAttribute("mensajeError", "Selecciona la unidad con la que sales.");
            return "redirect:/tecnico/incidentes/" + id;
        }
        if (unidadesLibres(responsable.getId()).stream().noneMatch(u -> idUnidad.equals(u.getId()))) {
            redirect.addFlashAttribute("mensajeError", "Selecciona una unidad disponible de tu taller.");
            return "redirect:/tecnico/incidentes/" + id;
        }
        if (kilometrajeInicial == null || kilometrajeInicial < 0) {
            redirect.addFlashAttribute("mensajeError", "Indica el kilometraje del odómetro al salir.");
            return "redirect:/tecnico/incidentes/" + id;
        }
        try {
            atencion.registrarSalida(id, responsable.getId(), idUnidad, kilometrajeInicial);
            redirect.addFlashAttribute("mensajeExito", "Atención iniciada. El incidente está en camino.");
        } catch (IllegalArgumentException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo registrar la salida: " + error.getMessage());
        } catch (DataAccessException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo registrar la salida: " + mensajeOracle(error));
        }
        return "redirect:/tecnico/incidentes/" + id;
    }

    /*
     * LLEGUÉ AL SITIO: REGISTRA FECHA, HORA Y ODÓMETRO DE LLEGADA
     */
    @PostMapping("/{id}/llegar")
    public String llegar(
            @PathVariable Long id,
            @RequestParam(required = false) Long kilometrajeFinal,
            Authentication authentication,
            RedirectAttributes redirect) {
        Usuario responsable = tecnico(authentication);
        validarAsignacion(id, responsable);
        if (kilometrajeFinal == null || kilometrajeFinal < 0) {
            redirect.addFlashAttribute("mensajeError", "Indica el kilometraje del odómetro al llegar.");
            return "redirect:/tecnico/incidentes/" + id;
        }
        try {
            atencion.registrarLlegada(id, responsable.getId(), kilometrajeFinal);
            redirect.addFlashAttribute("mensajeExito", "Llegada registrada. El incidente está en el sitio.");
        } catch (IllegalArgumentException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo registrar la llegada: " + error.getMessage());
        } catch (DataAccessException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo registrar la llegada: " + mensajeOracle(error));
        }
        return "redirect:/tecnico/incidentes/" + id;
    }

    /*
     * INCIDENTES DEL TÉCNICO: LOS DE ORACLE MÁS LOS ASIGNADOS EN MEMORIA (ACCIÓN
     * SIMULADA)
     */
    private List<Incidente> asignadosA(Long tecnico) {
        var lista = new ArrayList<Incidente>();
        // FIDE_OBTENER_INCIDENTES_ASIGNADOS_A_RESPONSABLE_SP trae el nombre del estado
        // pero no su ID.
        incidenteService.listarAsignadosA(tecnico).forEach(i -> {
            if (i.getIdEstado() == null) {
                incidenteService.buscar(i.getId()).ifPresent(c -> i.setIdEstado(c.getIdEstado()));
            }
            lista.add(conEstadoSimulado(i));
        });
        for (var asignacion : asignaciones.asignacionesDe(tecnico)) {
            if (lista.stream().noneMatch(i -> asignacion.incidente().equals(i.getId()))) {
                incidenteService.buscarDetalle(asignacion.incidente()).ifPresent(i -> lista.add(conEstadoSimulado(i)));
            }
        }
        return lista;
    }

    /*
     * ACCIÓN SIMULADA: Oracle no conoce lo hecho en memoria; se muestra el estado
     * simulado.
     * Asignado en memoria: 3 → 4. Salida en memoria: → 5. Llegada en memoria: → 6.
     */
    private Incidente conEstadoSimulado(Incidente incidente) {
        Long estado = incidente.getIdEstado();
        var finalizada = atencion.finalizacion(incidente.getId()).filter(f -> f.simulada());
        if (finalizada.isPresent()) {
            var servicio = servicioGrua.servicio(incidente.getId()).filter(item -> item.simulado());
            incidente.setIdEstado(servicio.map(item -> item.estado()).orElse(finalizada.get().estado()));
            incidente.setEstadoEtiqueta(servicio.map(item -> item.etiquetaEstado())
                    .orElse(finalizada.get().etiquetaEstado()) + " (simulado)");
            return incidente;
        }
        if (Long.valueOf(3L).equals(estado)
                && asignaciones.asignacion(incidente.getId()).filter(a -> a.simulada()).isPresent()) {
            incidente.setIdEstado(ASIGNADO);
            incidente.setEstadoEtiqueta("ASIGNADO (simulado)");
        }
        if (Long.valueOf(ASIGNADO).equals(incidente.getIdEstado())) {
            if (atencion.llegada(incidente.getId()).filter(l -> l.simulada()).isPresent()) {
                incidente.setIdEstado(6L);
                incidente.setEstadoEtiqueta("EN ATENCIÓN (simulado)");
            } else if (atencion.salida(incidente.getId()).filter(l -> l.simulada()).isPresent()) {
                incidente.setIdEstado(5L);
                incidente.setEstadoEtiqueta("UNIDAD EN CAMINO (simulado)");
            }
        }
        return incidente;
    }

    /*
     * COLA DEL TÉCNICO. En modo real saldrá de FIDE_OBTENER_COLA_INSPECTOR_SP
     * (ROW_NUMBER por CLAVE_ORDEN).
     * Primero que llega, primero que sale: las asignaciones de Oracle del flujo
     * anterior y luego las de memoria por llegada.
     */
    private Cola cola(Long tecnico) {
        List<Incidente> todos = asignadosA(tecnico);
        List<Incidente> enAtencion = new ArrayList<>();
        List<Incidente> orden = new ArrayList<>();
        List<Incidente> anteriores = new ArrayList<>();
        for (Incidente incidente : todos) {
            Long estado = incidente.getIdEstado();
            if (estado != null && EN_ATENCION.contains(estado)) {
                enAtencion.add(incidente);
            } else if (Long.valueOf(ASIGNADO).equals(estado)) {
                orden.add(incidente);
            } else {
                anteriores.add(incidente);
            }
        }
        orden.sort(Comparator
                .comparingLong((Incidente i) -> asignaciones.asignacion(i.getId())
                        .map(item -> item.numero()).orElse(0L))
                .thenComparing(item -> item.getId()));
        return new Cola(enAtencion, orden, anteriores);
    }

    /*
     * Motivo por el que el técnico no puede iniciar este incidente, o null si
     * puede.
     */
    private static String bloqueo(Long id, Cola cola) {
        if (cola.ocupado(id)) {
            return "Termina primero el incidente #" + String.format("%06d", cola.enAtencion().get(0).getId())
                    + ", que está en atención.";
        }
        if (cola.enAtencion().stream().anyMatch(i -> i.getId().equals(id))) {
            return "Este incidente ya está en atención.";
        }
        if (!cola.orden().isEmpty() && !cola.orden().get(0).getId().equals(id)) {
            return "Atiende primero el incidente #" + String.format("%06d", cola.orden().get(0).getId())
                    + ", que va de primero en tu orden de atención.";
        }
        return cola.orden().isEmpty() ? "Este incidente no está pendiente de iniciar." : null;
    }

    /*
     * FINALIZAR LA INSPECCIÓN: HALLAZGOS, RESULTADO A/B/C/D Y TALLER (C Y D).
     * En D el caso entra a la bolsa de grúa: lo toma el primer operador disponible.
     */
    @PostMapping("/{id}/finalizar")
    public String finalizar(
            @PathVariable Long id,
            @RequestParam(required = false) String hallazgos,
            @RequestParam(required = false) String resultado,
            @RequestParam(required = false) Long idTaller,
            @RequestParam(required = false) Long kilometrajeFinal,
            Authentication authentication,
            RedirectAttributes redirect) {
        Usuario responsable = tecnico(authentication);
        validarAsignacion(id, responsable);
        try {
            atencion.finalizar(id, responsable.getId(),
                    new TecnicoAtencion.Finalizacion(hallazgos, resultado, idTaller, kilometrajeFinal));
            redirect.addFlashAttribute("mensajeExito", "D".equals(resultado)
                    ? "Inspección finalizada. El caso quedó en la bolsa de grúa para el primer operador disponible."
                    : "Inspección finalizada. Ya puedes iniciar el siguiente incidente de tu orden.");
        } catch (IllegalArgumentException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo finalizar: " + error.getMessage());
        } catch (DataAccessException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo finalizar: " + mensajeOracle(error));
        }
        return "redirect:/tecnico/incidentes/" + id;
    }

    /*
     * Unidades disponibles en Oracle menos las ocupadas por salidas simuladas.
     * Las grúas no se ofrecen: la inspección se hace en unidad móvil; la grúa la
     * lleva el operador de turno.
     * Solo unidades del taller del técnico; sin taller asignado no hay unidades.
     */
    private List<UnidadDisponibleDespacho> unidadesLibres(Long tecnico) {
        Set<Long> enUso = atencion.unidadesEnUso();
        Long taller = personalTaller.tallerDeUsuario(tecnico).orElse(null);
        return despacho.unidadesDisponibles().stream()
                .filter(u -> !enUso.contains(u.getId()))
                .filter(u -> personalTaller.unidadEnTaller(u.getId(), taller))
                .filter(u -> u.getTipo() == null || !u.getTipo().toUpperCase().contains("GRUA"))
                .toList();
    }

    // REGISTRAR REPUESTOS UTILIZADOS EN UNA INSPECCION REAL.
    @PostMapping("/{id}/inventario/salida")
    public String registrarSalidaInventario(
            @PathVariable Long id,
            @RequestParam Long idRepuesto,
            @RequestParam Long cantidad,
            @RequestParam(required = false) String observaciones,
            Authentication authentication,
            RedirectAttributes redirect) {
        Usuario responsable = tecnico(authentication);
        validarAsignacion(id, responsable);
        if (!inventarioRealHabilitado(id, authentication)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "El inventario requiere una inspeccion real autorizada.");
        }
        if (idRepuesto <= 0 || cantidad <= 0
                || (observaciones != null && observaciones.length() > 500)) {
            redirect.addFlashAttribute("mensajeError", "Los datos del repuesto son invalidos.");
            return "redirect:/tecnico/incidentes/" + id;
        }
        try {
            inventarios.registrarSalidaInventario(id, idRepuesto, cantidad,
                    observaciones, responsable.getId());
            redirect.addFlashAttribute("mensajeExito", "Salida de repuesto registrada correctamente.");
        } catch (IllegalArgumentException | IllegalStateException error) {
            redirect.addFlashAttribute("mensajeError", error.getMessage());
        } catch (DataAccessException error) {
            redirect.addFlashAttribute("mensajeError", mensajeOracle(error));
        }
        return "redirect:/tecnico/incidentes/" + id;
    }

    private boolean inventarioRealHabilitado(Long id, Authentication authentication) {
        return inspeccionesReales
                && authentication.getAuthorities().stream()
                        .anyMatch(a -> "ROLE_INSPECTOR".equals(a.getAuthority()))
                && asignaciones.asignacion(id).filter(a -> a.simulada()).isEmpty()
                && atencion.salida(id).filter(a -> a.simulada()).isEmpty()
                && atencion.llegada(id).filter(a -> a.simulada()).isEmpty()
                && atencion.finalizacion(id).isEmpty();
    }

    private void validarAsignacion(Long id, Usuario responsable) {
        boolean asignado = asignadosA(responsable.getId())
                .stream()
                .anyMatch(incidente -> id.equals(incidente.getId()));
        if (!asignado) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN, "El incidente no está asignado a tu usuario.");
        }
    }

    private static String mensajeOracle(DataAccessException error) {
        String texto = String.valueOf(error.getMostSpecificCause().getMessage());
        var oracle = java.util.regex.Pattern.compile("ORA-2\\d{4}: ([^\\n]+)").matcher(texto);
        return oracle.find() ? oracle.group(1).trim() : "Oracle rechazó la operación.";
    }

    private Usuario tecnico(Authentication authentication) {
        return usuarioService.getUsuarioPorUsername(authentication.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "No fue posible identificar al técnico autenticado."));
    }
}
