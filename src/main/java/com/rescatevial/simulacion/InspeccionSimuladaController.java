package com.rescatevial.simulacion;

import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Repuesto;
import com.rescatevial.domain.Taller;
import com.rescatevial.domain.Unidad;
import com.rescatevial.domain.Usuario;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.PersonalService;
import com.rescatevial.service.RepuestoService;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.UnidadService;
import com.rescatevial.simulacion.CasoSimulado.DecisionKm;
import com.rescatevial.simulacion.CasoSimulado.Resultado;
import java.math.BigDecimal;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import org.springframework.security.core.Authentication;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/**
 * SIMULACIÓN DEL MÓDULO DE INSPECCIONES.
 * Lee incidentes, unidades, personal, talleres y repuestos reales con los servicios existentes,
 * pero el avance del flujo vive solo en memoria (SimulacionInspeccionService).
 * Eliminar este paquete, las plantillas "inspecciones/" y el enlace del menú cuando
 * el módulo se implemente con los procedimientos del paquete Oracle.
 */
@Controller
@ConditionalOnProperty(prefix = "inspecciones.real", name = "enabled", havingValue = "false", matchIfMissing = true)
@RequestMapping("/inspecciones")
public class InspeccionSimuladaController {
    private static final int TAMANIO_PAGINA = 10;

    private final SimulacionInspeccionService simulacion;
    private final IncidenteService incidentes;
    private final UnidadService unidades;
    private final PersonalService personal;
    private final TallerService talleres;
    private final RepuestoService repuestos;

    public InspeccionSimuladaController(SimulacionInspeccionService simulacion, IncidenteService incidentes,
                                        UnidadService unidades, PersonalService personal,
                                        TallerService talleres, RepuestoService repuestos) {
        this.simulacion = simulacion;
        this.incidentes = incidentes;
        this.unidades = unidades;
        this.personal = personal;
        this.talleres = talleres;
        this.repuestos = repuestos;
    }

    /** Fila del listado: el incidente real y, si existe, su avance simulado. */
    public record FilaIncidente(Incidente incidente, CasoSimulado caso) {}

    /** Unidad real con su disponibilidad dentro de la simulación. */
    public record UnidadVista(Long id, String nombre, String tipo, String estadoReal, boolean grua, boolean disponible) {
        public String etiqueta() {
            return nombre + (tipo == null ? "" : " · " + tipo);
        }
    }

    /** Kilometraje adicional que Despacho debe aprobar, ajustar o exonerar. */
    public record KmPorDecidir(String cual, CasoSimulado.Kilometraje km) {}

    @GetMapping
    public String listado(@RequestParam(defaultValue = "1") int pagina, Model model) {
        var resultado = incidentes.listarPagina(pagina, TAMANIO_PAGINA);
        model.addAttribute("filas", resultado.incidentes().stream()
                .map(i -> new FilaIncidente(i, simulacion.caso(i.getId()).orElse(null))).toList());
        model.addAttribute("paginaActual", resultado.pagina());
        model.addAttribute("totalPaginas", resultado.totalPaginas());
        model.addAttribute("kmPorAprobar", simulacion.casos().stream().filter(c -> c.isKmPendiente()).toList());
        model.addAttribute("urgentesPorGrua", simulacion.casos().stream().filter(c -> c.isUrgentePorGrua()).toList());
        model.addAttribute("casosSimulados", simulacion.casos().size());
        model.addAttribute("unidades", unidadesVista());
        return "inspecciones/listado";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        Incidente incidente = incidentes.buscarDetalle(id).orElse(null);
        if (incidente == null) {
            redirect.addFlashAttribute("mensajeError", "No se encontró el incidente #" + id + ".");
            return "redirect:/inspecciones";
        }
        CasoSimulado caso = simulacion.caso(id).orElse(null);
        List<UnidadVista> listaUnidades = unidadesVista();
        model.addAttribute("incidente", incidente);
        model.addAttribute("caso", caso);
        model.addAttribute("etapas", EtapaIncidente.values());
        model.addAttribute("resultados", Resultado.values());
        model.addAttribute("unidadesTecnicas", listaUnidades.stream().filter(u -> !u.grua() && u.disponible()).toList());
        model.addAttribute("gruas", listaUnidades.stream().filter(u -> u.grua() && u.disponible()).toList());
        model.addAttribute("tecnicos", tecnicos());
        model.addAttribute("talleres", talleres.listar().stream().filter(t -> t.isActivo()).toList());
        model.addAttribute("repuestos", repuestosActivos());
        if (caso != null) {
            model.addAttribute("cargos", simulacion.cargos(caso));
            model.addAttribute("siguientes", caso.getEtapa().siguientes());
            model.addAttribute("puedeCancelar", caso.getEtapa().puedePasarA(EtapaIncidente.INCIDENTE_CANCELADO));
            List<KmPorDecidir> km = new java.util.ArrayList<>();
            if (caso.getKmVisita() != null && caso.getKmVisita().isPendiente()) km.add(new KmPorDecidir("visita", caso.getKmVisita()));
            if (caso.getKmGrua() != null && caso.getKmGrua().isPendiente()) km.add(new KmPorDecidir("grua", caso.getKmGrua()));
            model.addAttribute("kmPorDecidir", km);
        }
        return "inspecciones/detalle";
    }

    @PostMapping("/reiniciar")
    public String reiniciarTodo(RedirectAttributes redirect) {
        simulacion.reiniciarTodo();
        redirect.addFlashAttribute("mensajeExito", "Se borraron todas las simulaciones.");
        return "redirect:/inspecciones";
    }

    @PostMapping("/{id}/{accion}")
    public String accion(@PathVariable Long id, @PathVariable String accion, @RequestParam Map<String, String> p,
                         Authentication auth, RedirectAttributes redirect) {
        String usuario = auth == null ? "simulación" : auth.getName();
        try {
            switch (accion) {
                case "iniciar" -> simulacion.iniciar(id, usuario);
                case "reiniciar" -> simulacion.reiniciar(id);
                case "asignar-unidad" -> {
                    UnidadVista unidad = unidad(numero(p.get("idUnidad")));
                    simulacion.asignarUnidadTecnica(id, unidad.id(), unidad.etiqueta(), persona(p.get("idPersona")), usuario);
                }
                case "salir" -> simulacion.salir(id, entero(p.get("odometro")), usuario);
                case "llegar" -> simulacion.llegar(id, entero(p.get("odometro")), usuario);
                case "agregar-repuesto" -> {
                    Repuesto repuesto = repuestosActivos().stream()
                            .filter(r -> Objects.equals(r.getIdRepuesto(), numero(p.get("idRepuesto")))).findFirst()
                            .orElseThrow(() -> new IllegalArgumentException("Seleccione un repuesto."));
                    simulacion.agregarRepuesto(id, repuesto.getIdRepuesto(), repuesto.getNombreRepuesto(),
                            repuesto.getPrecioUnitario(), entero(p.get("cantidad")), usuario);
                }
                case "quitar-repuesto" -> simulacion.quitarRepuesto(id, entero(p.get("indice")), usuario);
                case "finalizar-inspeccion" -> {
                    Long idTaller = numero(p.get("idTaller"));
                    String taller = idTaller == null ? null : talleres.buscar(idTaller).map(t -> t.getNombreTaller()).orElse(null);
                    simulacion.finalizarInspeccion(id, p.get("diagnostico"), resultado(p.get("resultado")),
                            taller == null ? null : idTaller, taller, usuario);
                }
                case "asignar-grua" -> {
                    UnidadVista grua = unidad(numero(p.get("idUnidad")));
                    simulacion.asignarGrua(id, grua.id(), grua.etiqueta(), persona(p.get("idPersona")), usuario);
                }
                case "sin-grua" -> simulacion.sinGruaDisponible(id, usuario);
                case "grua-salir" -> simulacion.gruaSalir(id, usuario);
                case "grua-llegar" -> simulacion.gruaLlegar(id, usuario);
                case "grua-cargado" -> simulacion.gruaCargado(id, entero(p.get("odometro")), usuario);
                case "recibir" -> simulacion.recibirVehiculo(id, entero(p.get("odometro")), usuario);
                case "revisar" -> simulacion.revisar(id, usuario);
                case "cotizar" -> simulacion.cotizar(id, decimal(p.get("monto")), usuario);
                case "aprobar-cotizacion" -> simulacion.decidirCotizacion(id, true, usuario);
                case "rechazar-cotizacion" -> simulacion.decidirCotizacion(id, false, usuario);
                case "terminar-reparacion" -> simulacion.terminarReparacion(id, usuario);
                case "decidir-km" -> simulacion.decidirKilometraje(id, p.get("cual"), decision(p.get("decision")),
                        entero(p.get("km")), p.get("motivo"), usuario);
                case "emitir-factura" -> simulacion.emitirFactura(id, usuario);
                case "entregar" -> simulacion.entregarVehiculo(id, entero(p.get("dias")), usuario);
                case "cancelar" -> simulacion.cancelar(id, p.get("motivo"), usuario);
                case "aceptar-reclamo" -> simulacion.aceptarReclamo(id, p.get("motivo"), usuario);
                default -> throw new IllegalArgumentException("Acción desconocida.");
            }
            if (!"reiniciar".equals(accion)) redirect.addFlashAttribute("mensajeExito", "Simulación actualizada.");
        } catch (IllegalArgumentException | IllegalStateException ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "reiniciar".equals(accion) ? "redirect:/inspecciones" : "redirect:/inspecciones/" + id;
    }

    // ----- Lecturas reales (solo procedimientos de consulta existentes) -----

    private List<UnidadVista> unidadesVista() {
        return unidades.listar().stream().map(u -> vista(u)).toList();
    }

    private UnidadVista vista(Unidad u) {
        String tipo = u.getTipoNombre();
        boolean grua = tipo != null && tipo.toUpperCase(Locale.ROOT).contains("GRUA");
        boolean disponibleReal = u.getEstadoNombre() != null && u.getEstadoNombre().trim().equalsIgnoreCase("DISPONIBLE");
        return new UnidadVista(u.getId(), u.getNombre(), tipo, u.getEstadoNombre(), grua,
                disponibleReal && !simulacion.unidadOcupada(u.getId()));
    }

    private UnidadVista unidad(Long id) {
        return unidadesVista().stream().filter(u -> Objects.equals(u.id(), id) && u.disponible()).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Seleccione una unidad disponible."));
    }

    /** Técnicos viales; si no hay ninguno registrado se ofrece todo el personal. */
    private List<Usuario> tecnicos() {
        List<Usuario> todos = personal.listar();
        List<Usuario> tecnicos = todos.stream().filter(u -> u.getTipoUsuarioNombre() != null
                && u.getTipoUsuarioNombre().toUpperCase(Locale.ROOT).contains("TECNICO")).toList();
        return tecnicos.isEmpty() ? todos : tecnicos;
    }

    private String persona(String idPersona) {
        Long id = numero(idPersona);
        return tecnicos().stream().filter(u -> Objects.equals(u.getId(), id)).findFirst()
                .map(u -> String.join(" ", java.util.stream.Stream.of(u.getNombre(), u.getPrimerApellido())
                        .filter(v -> v != null).toList()).trim())
                .filter(nombre -> !nombre.isBlank())
                .orElseThrow(() -> new IllegalArgumentException("Seleccione la persona responsable."));
    }

    private List<Repuesto> repuestosActivos() {
        try {
            return repuestos.listar().stream()
                    .filter(r -> r.getIdEstado() == null || r.getIdEstado() == 1L)
                    .filter(r -> r.getPrecioUnitario() != null).toList();
        } catch (java.sql.SQLException ex) {
            return List.of();
        }
    }

    // ----- Conversión de parámetros -----

    private static Long numero(String valor) {
        try {
            return valor == null || valor.isBlank() ? null : Long.valueOf(valor.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Valor numérico no válido.");
        }
    }

    private static Integer entero(String valor) {
        Long numero = numero(valor);
        return numero == null ? null : Math.toIntExact(numero);
    }

    private static BigDecimal decimal(String valor) {
        try {
            return valor == null || valor.isBlank() ? null : new BigDecimal(valor.trim());
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException("Monto no válido.");
        }
    }

    private static Resultado resultado(String valor) {
        try {
            return valor == null ? null : Resultado.valueOf(valor);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Resultado no válido.");
        }
    }

    private static DecisionKm decision(String valor) {
        try {
            return DecisionKm.valueOf(valor);
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Decisión no válida.");
        }
    }
}
