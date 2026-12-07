package com.rescatevial.controller;

import com.rescatevial.domain.Usuario;
import com.rescatevial.service.PersonalService;
import com.rescatevial.service.PersonalTaller;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.UsuarioService;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/personal")
public class PersonalController {
    private final PersonalService personalService;
    private final PersonalTaller personalTaller;
    private final TallerService talleres;
    private final UsuarioService usuarios;

    public PersonalController(PersonalService personalService, PersonalTaller personalTaller,
                              TallerService talleres, UsuarioService usuarios) {
        this.personalService = personalService;
        this.personalTaller = personalTaller;
        this.talleres = talleres;
        this.usuarios = usuarios;
    }

    @GetMapping
    public String listado(Model model) {
        // Por taller (Zona Norte primero; sin taller al final) y luego por nombre.
        var tallerDe = personalTaller.usuarios();
        var personas = personalService.listar().stream()
                .sorted(java.util.Comparator
                        .comparing((Usuario p) -> tallerDe.get(p.getId()),
                                java.util.Comparator.nullsLast(java.util.Comparator.<Long>naturalOrder()))
                        .thenComparing(PersonalController::nombreCompleto, String.CASE_INSENSITIVE_ORDER))
                .toList();
        model.addAttribute("personas", personas);
        model.addAttribute("tallerDePersona", nombresTaller());
        model.addAttribute("totalPersonal", personas.size());
        return "personal/listado";
    }

    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        Usuario formulario = new Usuario();
        formulario.setEstado(personalService.estadoActivoId());
        model.addAttribute("personalForm", formulario);
        model.addAttribute("esNuevo", true);
        model.addAttribute("tiposPersonal", personalService.tiposDePersonal());
        model.addAttribute("talleres", talleres.disponibles(null));
        return "personal/formulario";
    }

    @GetMapping("/editar/{id}")
    public String editar(@PathVariable Long id, Model model, RedirectAttributes mensajes) {
        var persona = personalService.buscar(id);
        if (persona.isEmpty()) {
            mensajes.addFlashAttribute("mensajeError", "No se encontró la persona indicada.");
            return "redirect:/personal";
        }
        Usuario formulario = persona.get();
        formulario.setPassword(null); // Nunca enviar el hash al navegador.
        formulario.setIdTaller(personalTaller.tallerDeUsuario(id).orElse(null));
        model.addAttribute("personalForm", formulario);
        model.addAttribute("esNuevo", false);
        model.addAttribute("tiposPersonal", personalService.tiposDePersonal());
        model.addAttribute("talleres", talleres.disponibles(formulario.getIdTaller()));
        return "personal/formulario";
    }

    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("personalForm") Usuario persona,
                          BindingResult errores, Model model, RedirectAttributes mensajes) {
        boolean nuevo = persona.getId() == null;
        if (nuevo && (persona.getPassword() == null || persona.getPassword().isBlank())) {
            errores.rejectValue("password", "obligatoria", "La contraseña es obligatoria.");
        }
        if (errores.hasErrors()) {
            return mostrarErrores(persona, nuevo, model, "Revisa los campos del formulario.");
        }
        try {
            personalService.guardar(persona);
            Long id = nuevo ? usuarios.getUsuarioPorUsername(persona.getUsername()).map(item -> item.getId()).orElse(null)
                    : persona.getId();
            personalTaller.asignarUsuario(id, persona.getIdTaller());
            mensajes.addFlashAttribute("mensajeExito", nuevo
                    ? "Personal registrado correctamente." : "Datos del personal actualizados.");
            return "redirect:/personal";
        } catch (Exception e) {
            return mostrarErrores(persona, nuevo, model,
                    "No se pudo guardar. Revisa el username, tipo de personal y demás datos.");
        }
    }

    private String mostrarErrores(Usuario persona, boolean nuevo, Model model, String mensaje) {
        persona.setPassword(null);
        model.addAttribute("esNuevo", nuevo);
        model.addAttribute("tiposPersonal", personalService.tiposDePersonal());
        model.addAttribute("talleres", talleres.disponibles(persona.getIdTaller()));
        model.addAttribute("mensajeError", mensaje);
        return "personal/formulario";
    }

    @PostMapping("/{id}/desactivar")
    public String desactivar(@PathVariable Long id, Authentication autenticacion,
                             RedirectAttributes mensajes) {
        try {
            personalService.desactivar(id, autenticacion.getName());
            mensajes.addFlashAttribute("mensajeExito", "Personal desactivado correctamente.");
        } catch (Exception e) {
            mensajes.addFlashAttribute("mensajeError", "No se pudo desactivar. Comprueba que no sea tu propia cuenta.");
        }
        return "redirect:/personal";
    }

    @PostMapping("/{id}/reactivar")
    public String reactivar(@PathVariable Long id, RedirectAttributes mensajes) {
        try {
            personalService.reactivar(id);
            mensajes.addFlashAttribute("mensajeExito", "Personal reactivado correctamente.");
        } catch (Exception e) {
            mensajes.addFlashAttribute("mensajeError", "No se pudo reactivar la persona.");
        }
        return "redirect:/personal";
    }

    /* id de la persona → nombre de su taller, para la columna Taller del listado. */
    private static String nombreCompleto(Usuario p) {
        return String.join(" ", java.util.stream.Stream.of(p.getNombre(), p.getPrimerApellido(), p.getSegundoApellido())
                .filter(java.util.Objects::nonNull).toList());
    }

    private java.util.Map<Long, String> nombresTaller() {
        var nombres = new java.util.HashMap<Long, String>();
        talleres.listar().forEach(t -> nombres.put(t.getId(), t.getNombreTaller()));
        var resultado = new java.util.HashMap<Long, String>();
        personalTaller.usuarios().forEach((usuario, taller) -> resultado.put(usuario, nombres.get(taller)));
        return resultado;
    }
}
