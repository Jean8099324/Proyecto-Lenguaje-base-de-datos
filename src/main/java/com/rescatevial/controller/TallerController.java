package com.rescatevial.controller;

import com.rescatevial.domain.Taller;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.IncidenteService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/talleres")
public class TallerController {
    private final TallerService talleres;
    private final IncidenteService catalogos;
    public TallerController(TallerService talleres, IncidenteService catalogos) {
        this.talleres = talleres;
        this.catalogos = catalogos;
    }
    @GetMapping({"", "/listado"})
    public String listado(Model model) {
        var lista = talleres.listar();
        model.addAttribute("talleres", lista);
        model.addAttribute("activos", lista.stream().filter(taller -> taller.isActivo()).count());
        return "talleres/listado";
    }
    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        model.addAttribute("taller", new Taller());
        return formulario(model);
    }
    @GetMapping("/modificar/{id}")
    public String modificar(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        var taller = talleres.buscar(id);
        if (taller.isEmpty()) {
            redirect.addFlashAttribute("mensajeError", "No se encontró el taller.");
            return "redirect:/talleres";
        }
        model.addAttribute("taller", taller.get());
        return formulario(model);
    }
    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("taller") Taller taller, BindingResult result,
            Model model, RedirectAttributes redirect) {
        if (result.hasErrors()) return formulario(model);
        try {
            talleres.guardar(taller);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("mensajeError", ex.getMessage());
            return formulario(model);
        } catch (org.springframework.dao.DataAccessException ex) {
            model.addAttribute("mensajeError", "No se pudo guardar el taller. Intente nuevamente.");
            return formulario(model);
        }
        redirect.addFlashAttribute("mensajeExito", "Taller guardado correctamente.");
        return "redirect:/talleres";
    }
    @PostMapping("/desactivar/{id}")
    public String desactivar(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            talleres.desactivar(id);
            redirect.addFlashAttribute("mensajeExito", "Taller desactivado. Sus incidentes conservan la asignación.");
        } catch (IllegalArgumentException | org.springframework.dao.DataAccessException ex) {
            redirect.addFlashAttribute("mensajeError", "No se pudo desactivar el taller.");
        }
        return "redirect:/talleres";
    }
    private String formulario(Model model) {
        model.addAttribute("provincias", catalogos.provincias());
        model.addAttribute("cantones", catalogos.cantones());
        model.addAttribute("distritos", catalogos.distritos());
        return "talleres/formulario";
    }
}
