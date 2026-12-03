package com.rescatevial.controller;

import com.rescatevial.domain.Incidente;
import com.rescatevial.repository.InspeccionRealRepository;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.UsuarioService;
import java.math.BigDecimal;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Pantallas reales: desactivadas hasta instalar y validar el paquete Oracle en un entorno seguro. */
@Controller
@RequestMapping("/inspecciones")
@ConditionalOnProperty(prefix = "inspecciones.real", name = "enabled", havingValue = "true")
public class InspeccionRealController {
    private static final Set<Long> ESTADOS_PERMITIDOS = Set.of(5L, 6L, 13L, 15L, 16L, 17L, 19L);
    private final IncidenteService incidentes;
    private final InspeccionRealRepository inspecciones;
    private final UsuarioService usuarios;

    public InspeccionRealController(IncidenteService incidentes, InspeccionRealRepository inspecciones,
                                   UsuarioService usuarios) {
        this.incidentes = incidentes;
        this.inspecciones = inspecciones;
        this.usuarios = usuarios;
    }

    @GetMapping
    public String listado(@RequestParam(defaultValue = "1") int pagina, Model model) {
        var resultado = incidentes.listarPagina(Math.max(1, pagina), 10);
        model.addAttribute("incidentes", resultado.incidentes());
        model.addAttribute("paginaActual", resultado.pagina());
        model.addAttribute("totalPaginas", resultado.totalPaginas());
        return "inspecciones/real-listado";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        Incidente incidente = incidentes.buscarDetalle(id).orElse(null);
        if (incidente == null) {
            redirect.addFlashAttribute("mensajeError", "No se encontro el incidente.");
            return "redirect:/inspecciones";
        }
        model.addAttribute("incidente", incidente);
        model.addAttribute("servicios", inspecciones.servicios(id));
        model.addAttribute("inventario", inspecciones.inventario());
        return "inspecciones/real-detalle";
    }

    @PostMapping("/{id}/estado")
    public String cambiarEstado(@PathVariable Long id, @RequestParam Long estado,
                                RedirectAttributes redirect) {
        try {
            if (!ESTADOS_PERMITIDOS.contains(estado)) throw new IllegalArgumentException("Estado no permitido desde esta pantalla.");
            inspecciones.cambiarEstado(id, estado);
            redirect.addFlashAttribute("mensajeExito", "Estado actualizado en Oracle.");
        } catch (Exception ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "redirect:/inspecciones/" + id;
    }

    @PostMapping("/{id}/anticipo")
    public String prepararAnticipo(@PathVariable Long id, @RequestParam Long tipoUnidad,
                                  RedirectAttributes redirect) {
        try {
            long proforma = inspecciones.prepararAnticipo(id, tipoUnidad);
            redirect.addFlashAttribute("mensajeExito", "Proforma #" + proforma + " pendiente de autorizacion del cliente. No se ha cobrado.");
        } catch (Exception ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "redirect:/inspecciones/" + id;
    }

    @PostMapping("/{id}/kilometraje")
    public String kilometraje(@PathVariable Long id, @RequestParam Long servicio,
                              @RequestParam String decision, @RequestParam(required = false) BigDecimal cantidad,
                              @RequestParam(required = false) String observaciones,
                              Authentication authentication, RedirectAttributes redirect) {
        try {
            if (!Set.of("APROBADO", "AJUSTADO", "EXONERADO").contains(decision)) {
                throw new IllegalArgumentException("Decision de kilometraje invalida.");
            }
            long usuario = usuarios.getUsuarioPorUsername(authentication.getName())
                    .orElseThrow(() -> new IllegalStateException("Usuario no encontrado."))
                    .getId();
            // Evitar aprobar cargos de otros incidentes desde una URL manipulada.
            boolean pertenece = inspecciones.servicios(id).stream().anyMatch(fila -> {
                Object identificador = fila.get("ID_SERVICIO_INCIDENTE");
                return identificador instanceof Number n && n.longValue() == servicio.longValue();
            });
            if (!pertenece) throw new IllegalArgumentException("El servicio no pertenece al incidente.");
            inspecciones.decidirKilometraje(servicio, usuario, decision, cantidad, observaciones);
            redirect.addFlashAttribute("mensajeExito", "Kilometraje procesado en Oracle.");
        } catch (Exception ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "redirect:/inspecciones/" + id;
    }

    @PostMapping("/{id}/inventario")
    public String salidaInventario(@PathVariable Long id, @RequestParam Long repuesto,
                                   @RequestParam Long cantidad, @RequestParam(required = false) String observaciones,
                                   RedirectAttributes redirect) {
        try {
            if (cantidad <= 0) throw new IllegalArgumentException("La cantidad debe ser positiva.");
            inspecciones.registrarSalidaInventario(id, repuesto, cantidad, observaciones);
            redirect.addFlashAttribute("mensajeExito", "Salida de inventario registrada.");
        } catch (Exception ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "redirect:/inspecciones/" + id;
    }

    @PostMapping("/{id}/cancelar")
    public String cancelar(@PathVariable Long id, @RequestParam String motivo,
                           RedirectAttributes redirect) {
        try {
            if (motivo == null || motivo.isBlank()) throw new IllegalArgumentException("Indique el motivo.");
            boolean requiere = inspecciones.cancelar(id, motivo.trim());
            redirect.addFlashAttribute("mensajeExito", requiere
                    ? "Incidente cancelado. Reembolso pendiente de revision; no se ha devuelto dinero."
                    : "Incidente cancelado. No se identifico un anticipo para revisar.");
        } catch (Exception ex) {
            redirect.addFlashAttribute("mensajeError", ex.getMessage());
        }
        return "redirect:/inspecciones/" + id;
    }
}
