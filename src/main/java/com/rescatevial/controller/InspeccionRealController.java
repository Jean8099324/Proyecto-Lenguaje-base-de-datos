
package com.rescatevial.controller;

import com.rescatevial.domain.Incidente;
import com.rescatevial.repository.InspeccionRealRepository;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.UsuarioService;
import java.math.BigDecimal;
import java.util.List;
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

/** Pantallas de inspecciones conectadas a Oracle, activas por defecto. */
@Controller
@RequestMapping("/inspecciones")
@ConditionalOnProperty(prefix = "inspecciones.real", name = "enabled", havingValue = "true", matchIfMissing = true)
public class InspeccionRealController {

    private static final Set<Long> ESTADOS_PERMITIDOS = Set.of(5L, 6L, 13L, 15L, 16L, 17L, 19L);

    private final IncidenteService incidentes;
    private final InspeccionRealRepository inspecciones;
    private final UsuarioService usuarios;

    public InspeccionRealController(
            IncidenteService incidentes,
            InspeccionRealRepository inspecciones,
            UsuarioService usuarios) {

        this.incidentes = incidentes;
        this.inspecciones = inspecciones;
        this.usuarios = usuarios;
    }

    // OBTENER EL IDENTIFICADOR DEL USUARIO AUTENTICADO

    private Long obtenerUsuarioAutenticado(
            Authentication authentication) {

        if (authentication == null
                || !authentication.isAuthenticated()) {

            throw new IllegalStateException(
                    "Debe iniciar sesion.");
        }

        return usuarios.getUsuarioPorUsername(
                authentication.getName())
                .orElseThrow(() -> new IllegalStateException(
                        "Usuario no encontrado."))
                .getId();
    }

    @GetMapping
    public String listado(
            @RequestParam(defaultValue = "1") int pagina,
            Model model) {

        var resultado = incidentes.listarPagina(Math.max(1, pagina), 10);

        model.addAttribute(
                "incidentes", resultado.incidentes());

        model.addAttribute(
                "paginaActual", resultado.pagina());

        model.addAttribute(
                "totalPaginas", resultado.totalPaginas());

        return "inspecciones/real-listado";
    }

    @GetMapping("/{id}")
    public String detalle(
            @PathVariable Long id,
            Model model,
            Authentication authentication,
            RedirectAttributes redirect) {

        Incidente incidente = incidentes.buscarDetalle(id).orElse(null);

        if (incidente == null) {

            redirect.addFlashAttribute(
                    "mensajeError", "No se encontro el incidente.");

            return "redirect:/inspecciones";
        }

        model.addAttribute("incidente", incidente);

        model.addAttribute(
                "servicios", inspecciones.servicios(id));

        // CONSULTAR UNICAMENTE EL INVENTARIO DE LA INSPECCION

        try {

            Long usuario = obtenerUsuarioAutenticado(authentication);

            Long taller = inspecciones.obtenerTallerInspeccion(id, usuario);

            if (taller != null) {

                model.addAttribute(
                        "inventario",
                        inspecciones.inventarioPorInspeccion(
                                id, usuario));

                model.addAttribute("idTallerInventario", taller);

                model.addAttribute(
                        "inventarioAutorizado", true);

            } else {

                model.addAttribute("inventario", List.of());

                model.addAttribute(
                        "inventarioAutorizado", false);
            }

        } catch (Exception ex) {

            model.addAttribute("inventario", List.of());

            model.addAttribute(
                    "inventarioAutorizado", false);

            model.addAttribute(
                    "mensajeError",
                    "No fue posible consultar el inventario "
                            + "de la inspeccion.");
        }

        return "inspecciones/real-detalle";
    }

    @PostMapping("/{id}/estado")
    public String cambiarEstado(
            @PathVariable Long id,
            @RequestParam Long estado,
            RedirectAttributes redirect) {

        try {

            if (!ESTADOS_PERMITIDOS.contains(estado)) {

                throw new IllegalArgumentException(
                        "Estado no permitido desde esta pantalla.");
            }

            inspecciones.cambiarEstado(id, estado);

            redirect.addFlashAttribute(
                    "mensajeExito",
                    "Estado actualizado en Oracle.");

        } catch (Exception ex) {

            redirect.addFlashAttribute(
                    "mensajeError", ex.getMessage());
        }

        return "redirect:/inspecciones/" + id;
    }

    @PostMapping("/{id}/anticipo")
    public String prepararAnticipo(
            @PathVariable Long id,
            @RequestParam Long tipoUnidad,
            RedirectAttributes redirect) {

        try {

            long proforma = inspecciones.prepararAnticipo(id, tipoUnidad);

            redirect.addFlashAttribute(
                    "mensajeExito",
                    "Proforma #" + proforma
                            + " pendiente de autorizacion del cliente. "
                            + "No se ha cobrado.");

        } catch (Exception ex) {

            redirect.addFlashAttribute(
                    "mensajeError", ex.getMessage());
        }

        return "redirect:/inspecciones/" + id;
    }

    @PostMapping("/{id}/kilometraje")
    public String kilometraje(
            @PathVariable Long id,
            @RequestParam Long servicio,
            @RequestParam String decision,
            @RequestParam(required = false) BigDecimal cantidad,
            @RequestParam(required = false) String observaciones,
            Authentication authentication,
            RedirectAttributes redirect) {

        try {

            if (!Set.of(
                    "APROBADO",
                    "AJUSTADO",
                    "EXONERADO").contains(decision)) {

                throw new IllegalArgumentException(
                        "Decision de kilometraje invalida.");
            }

            Long usuario = obtenerUsuarioAutenticado(authentication);

            // EVITAR APROBAR CARGOS DE OTROS INCIDENTES

            boolean pertenece = inspecciones.servicios(id).stream()
                    .anyMatch(fila -> {

                        Object identificador = fila.get("ID_SERVICIO_INCIDENTE");

                        return identificador instanceof Number n
                                && n.longValue() == servicio.longValue();
                    });

            if (!pertenece) {

                throw new IllegalArgumentException(
                        "El servicio no pertenece al incidente.");
            }

            inspecciones.decidirKilometraje(
                    servicio,
                    usuario,
                    decision,
                    cantidad,
                    observaciones);

            redirect.addFlashAttribute(
                    "mensajeExito",
                    "Kilometraje procesado en Oracle.");

        } catch (Exception ex) {

            redirect.addFlashAttribute(
                    "mensajeError", ex.getMessage());
        }

        return "redirect:/inspecciones/" + id;
    }

    // REGISTRAR SALIDA DE INVENTARIO POR TALLER

    @PostMapping("/{id}/inventario")
    public String salidaInventario(
            @PathVariable Long id,
            @RequestParam Long repuesto,
            @RequestParam Long cantidad,
            @RequestParam(required = false) String observaciones,
            Authentication authentication,
            RedirectAttributes redirect) {

        try {

            if (cantidad == null || cantidad <= 0) {

                throw new IllegalArgumentException(
                        "La cantidad debe ser positiva.");
            }

            if (repuesto == null || repuesto <= 0) {

                throw new IllegalArgumentException(
                        "Debe seleccionar un repuesto valido.");
            }

            // IDENTIFICAR AL TECNICO AUTENTICADO

            Long usuario = obtenerUsuarioAutenticado(authentication);

            // REGISTRAR SALIDA VALIDANDO LA INSPECCION

            inspecciones.registrarSalidaInventario(
                    id,
                    repuesto,
                    cantidad,
                    observaciones,
                    usuario);

            redirect.addFlashAttribute(
                    "mensajeExito",
                    "Salida de inventario registrada correctamente "
                            + "en la sucursal correspondiente.");

        } catch (IllegalArgumentException | IllegalStateException ex) {

            redirect.addFlashAttribute(
                    "mensajeError", ex.getMessage());

        } catch (Exception ex) {

            redirect.addFlashAttribute(
                    "mensajeError",
                    "No fue posible registrar la salida de inventario. "
                            + "Verifique las existencias y el estado "
                            + "de la inspeccion.");
        }

        return "redirect:/inspecciones/" + id;
    }

    @PostMapping("/{id}/cancelar")
    public String cancelar(
            @PathVariable Long id,
            @RequestParam String motivo,
            RedirectAttributes redirect) {

        try {

            if (motivo == null || motivo.isBlank()) {

                throw new IllegalArgumentException(
                        "Indique el motivo.");
            }

            boolean requiere = inspecciones.cancelar(id, motivo.trim());

            redirect.addFlashAttribute(
                    "mensajeExito",
                    requiere
                            ? "Incidente cancelado. Reembolso pendiente "
                                    + "de revision; no se ha devuelto dinero."
                            : "Incidente cancelado. No se identifico "
                                    + "un anticipo para revisar.");

        } catch (Exception ex) {

            redirect.addFlashAttribute(
                    "mensajeError", ex.getMessage());
        }

        return "redirect:/inspecciones/" + id;
    }
}
