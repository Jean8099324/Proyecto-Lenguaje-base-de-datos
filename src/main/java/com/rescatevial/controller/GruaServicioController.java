package com.rescatevial.controller;

import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.UnidadDisponibleDespacho;
import com.rescatevial.domain.Usuario;
import com.rescatevial.service.DespachoService;
import com.rescatevial.service.HistorialIncidente;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.PersonalTaller;
import com.rescatevial.service.ServicioGrua;
import com.rescatevial.service.ServicioGrua.Servicio;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.TecnicoAtencion;
import com.rescatevial.service.UsuarioService;
import java.util.List;
import java.util.Set;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * Portal del operador de grúa: marcar entrada con su grúa, tomar el primer
 * servicio de la bolsa
 * y luego Salir → Llegué → Vehículo cargado → Entrega en taller.
 */
@Controller
@RequestMapping("/grua/servicios")
public class GruaServicioController {
    private final ServicioGrua servicios;
    private final UsuarioService usuarios;
    private final IncidenteService incidentes;
    private final TecnicoAtencion atencion;
    private final TallerService talleres;
    private final DespachoService despacho;
    private final HistorialIncidente historial;
    private final PersonalTaller personalTaller;

    public GruaServicioController(ServicioGrua servicios, UsuarioService usuarios, IncidenteService incidentes,
            TecnicoAtencion atencion, TallerService talleres, DespachoService despacho, HistorialIncidente historial,
            PersonalTaller personalTaller) {
        this.personalTaller = personalTaller;
        this.servicios = servicios;
        this.usuarios = usuarios;
        this.incidentes = incidentes;
        this.atencion = atencion;
        this.talleres = talleres;
        this.despacho = despacho;
        this.historial = historial;
    }

    /**
     * Un servicio con los datos del incidente y el taller de destino para las
     * listas.
     */
    public record Fila(Servicio servicio, Incidente incidente, String taller) {
    }

    @GetMapping({ "", "/" })
    public String listar(Model model, Authentication authentication) {
        Long operador = operador(authentication).getId();
        var turno = servicios.turno(operador).orElse(null);
        Long taller = tallerDe(operador);
        model.addAttribute("turno", turno);
        model.addAttribute("conTurnos", servicios.conTurnos());
        model.addAttribute("sinTaller", taller == null);
        model.addAttribute("miTaller", taller == null ? null
                : talleres.buscar(taller).map(t -> t.getNombreTaller()).orElse("Taller #" + taller));
        if (turno == null && servicios.conTurnos()) {
            model.addAttribute("gruas", gruasLibres(taller));
        }
        model.addAttribute("enCurso", servicios.enCurso(operador).map(this::fila).orElse(null));
        model.addAttribute("disponible", servicios.disponible(operador));
        model.addAttribute("bolsa", servicios.bolsaDe(operador, taller).stream().map(this::fila).toList());
        model.addAttribute("entregados", servicios.entregadosDe(operador).stream().map(this::fila).toList());
        return "grua/servicios/listado";
    }

    @PostMapping("/entrada")
    public String marcarEntrada(@RequestParam(required = false) Long idGrua, Authentication authentication,
            RedirectAttributes redirect) {
        Long operador = operador(authentication).getId();
        if (idGrua == null) {
            redirect.addFlashAttribute("mensajeError", "Selecciona la grúa con la que trabajarás hoy.");
            return "redirect:/grua/servicios";
        }
        accion(redirect, "Entrada marcada. Estás disponible para tomar servicios.",
                () -> servicios.marcarEntrada(operador, idGrua));
        return "redirect:/grua/servicios";
    }

    @PostMapping("/salida-turno")
    public String marcarSalida(Authentication authentication, RedirectAttributes redirect) {
        Long operador = operador(authentication).getId();
        accion(redirect, "Salida marcada. La grúa queda disponible.", () -> servicios.marcarSalida(operador));
        return "redirect:/grua/servicios";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Model model, Authentication authentication) {
        Long operador = operador(authentication).getId();
        Servicio servicio = servicios.servicio(id)
                .filter(s -> (s.porTomar() && enMiTaller(s, operador)) || operador.equals(s.operador()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "El servicio no está en la bolsa de tu taller ni asignado a tu usuario."));
        model.addAttribute("servicio", servicio);
        model.addAttribute("conTurnos", servicios.conTurnos());
        model.addAttribute("incidente", incidentes.buscarDetalle(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND)));
        model.addAttribute("inspeccion", atencion.finalizacion(id).orElse(null));
        model.addAttribute("taller", taller(id));
        model.addAttribute("eventos", historial.eventos(id));
        if (servicio.porTomar()) {
            String bloqueo = bloqueo(id, operador);
            model.addAttribute("bloqueo", bloqueo);
            // Sin turnos: el operador escoge la grúa al tomar; se propone la última que usó
            // (aceptar o cambiar).
            if (bloqueo == null && !servicios.conTurnos()) {
                var gruas = servicios.gruasParaTomar(operador);
                model.addAttribute("gruas", gruas);
                Long ultima = servicios.ultimaGrua(operador).orElse(null);
                model.addAttribute("gruaPropuesta",
                        gruas.stream().anyMatch(g -> g.id().equals(ultima)) ? ultima : null);
            }
        }
        return "grua/servicios/detalle";
    }

    @PostMapping("/{id}/tomar")
    public String tomar(@PathVariable Long id, @RequestParam(required = false) Long idGrua,
            Authentication authentication, RedirectAttributes redirect) {
        Long operador = operador(authentication).getId();
        String bloqueo = bloqueo(id, operador);
        if (bloqueo != null) {
            redirect.addFlashAttribute("mensajeError", bloqueo);
            return volver(id);
        }
        accion(redirect, "Servicio tomado. Pulsa Salir cuando vayas hacia el incidente.",
                () -> servicios.tomar(id, operador, idGrua));
        return volver(id);
    }

    @PostMapping("/{id}/salir")
    public String salir(@PathVariable Long id, @RequestParam(required = false) Long kilometrajeInicial,
            Authentication authentication, RedirectAttributes redirect) {
        Long operador = operador(authentication).getId();
        accion(redirect, "Salida registrada. La grúa va en camino.",
                () -> servicios.salir(id, operador, kilometrajeInicial));
        return volver(id);
    }

    @PostMapping("/{id}/llegar")
    public String llegar(@PathVariable Long id, Authentication authentication, RedirectAttributes redirect) {
        Long operador = operador(authentication).getId();
        accion(redirect, "Llegada registrada. Carga el vehículo.", () -> servicios.llegar(id, operador));
        return volver(id);
    }

    @PostMapping("/{id}/cargar")
    public String cargar(@PathVariable Long id, @RequestParam(required = false) Long kilometrajeInicial,
            Authentication authentication, RedirectAttributes redirect) {
        Long operador = operador(authentication).getId();
        accion(redirect, "Vehículo cargado. Traslado al taller.",
                () -> servicios.cargar(id, operador, kilometrajeInicial));
        return volver(id);
    }

    @PostMapping("/{id}/entregar")
    public String entregar(@PathVariable Long id, @RequestParam(required = false) Long kilometrajeFinal,
            @RequestParam(required = false) String observaciones,
            Authentication authentication, RedirectAttributes redirect) {
        Long operador = operador(authentication).getId();
        accion(redirect, "Vehículo entregado en el taller. Quedas disponible para el siguiente servicio.",
                () -> servicios.entregar(id, operador, kilometrajeFinal, observaciones));
        return volver(id);
    }

    /*
     * Motivo por el que el operador no puede tomar este servicio, o null si puede.
     */
    private String bloqueo(Long id, Long operador) {
        if (servicios.conTurnos() && servicios.turno(operador).isEmpty()) {
            return "Marca entrada con tu grúa para poder tomar servicios.";
        }
        var enCurso = servicios.enCurso(operador);
        if (enCurso.isPresent()) {
            return "Entrega primero el servicio #" + String.format("%06d", enCurso.get().incidente()) + ".";
        }
        var bolsa = servicios.bolsaDe(operador, tallerDe(operador));
        if (!bolsa.isEmpty() && !bolsa.get(0).incidente().equals(id)) {
            return "Toma primero el servicio #" + String.format("%06d", bolsa.get(0).incidente())
                    + ", que va de primero en la bolsa.";
        }
        return null;
    }

    private void accion(RedirectAttributes redirect, String exito, Runnable paso) {
        try {
            paso.run();
            redirect.addFlashAttribute("mensajeExito", exito);
        } catch (IllegalArgumentException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo registrar: " + error.getMessage());
        } catch (DataAccessException error) {
            redirect.addFlashAttribute("mensajeError", "No se pudo registrar: " + mensajeOracle(error));
        }
    }

    private Fila fila(Servicio servicio) {
        return new Fila(servicio, incidentes.buscar(servicio.incidente()).orElse(null), taller(servicio.incidente()));
    }

    private String taller(Long incidente) {
        return atencion.finalizacion(incidente)
                .map(item -> item.taller())
                .flatMap(t -> talleres.buscar(t).map(x -> x.getNombreTaller()))
                .orElse(null);
    }

    /*
     * Servicio por tomar visible para el operador: de su taller, o sin taller (lo
     * puede tomar cualquiera).
     */
    private boolean enMiTaller(Servicio servicio, Long operador) {
        Long taller = tallerDe(operador);
        return servicio.taller() == null ? !servicios.conTurnos() : servicio.taller().equals(taller);
    }

    /* Taller del operador: solo ve la bolsa y las grúas de ese taller. */
    private Long tallerDe(Long operador) {
        return personalTaller.tallerDeUsuario(operador).orElse(null);
    }

    /*
     * Grúas disponibles en Oracle del taller del operador, menos las tomadas por
     * turnos simulados.
     */
    private List<UnidadDisponibleDespacho> gruasLibres(Long taller) {
        Set<Long> enUso = servicios.gruasEnUso();
        return despacho.unidadesDisponibles().stream()
                .filter(u -> !enUso.contains(u.getId()))
                .filter(u -> personalTaller.unidadEnTaller(u.getId(), taller))
                .filter(u -> u.getTipo() != null && u.getTipo().toUpperCase().contains("GRUA"))
                .toList();
    }

    private static String volver(Long id) {
        return "redirect:/grua/servicios/" + id;
    }

    private static String mensajeOracle(DataAccessException error) {
        String texto = String.valueOf(error.getMostSpecificCause().getMessage());
        var oracle = java.util.regex.Pattern.compile("ORA-2\\d{4}: ([^\\n]+)").matcher(texto);
        return oracle.find() ? oracle.group(1).trim() : "Oracle rechazó la operación.";
    }

    private Usuario operador(Authentication authentication) {
        return usuarios.getUsuarioPorUsername(authentication.getName())
                .orElseThrow(() -> new IllegalStateException("No fue posible identificar al operador autenticado."));
    }
}
