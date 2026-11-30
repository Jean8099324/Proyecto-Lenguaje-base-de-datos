package com.rescatevial.controller;

import com.rescatevial.domain.Aseguradora;
import com.rescatevial.service.AseguradoraService;
import jakarta.validation.Valid;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/aseguradoras")
public class AseguradoraController {
    private final AseguradoraService servicio;

    public AseguradoraController(AseguradoraService servicio) {
        this.servicio = servicio;
    }

    @GetMapping({"", "/listado"})
    public String listado(Model model) {
        var aseguradoras = servicio.listar();
        model.addAttribute("aseguradoras", aseguradoras);
        model.addAttribute("activas", aseguradoras.stream().filter(aseguradora -> aseguradora.isActiva()).count());
        return "aseguradoras/listado";
    }

    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        model.addAttribute("aseguradora", new Aseguradora());
        return "aseguradoras/formulario";
    }

    @GetMapping("/modificar/{id}")
    public String modificar(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        var encontrado = servicio.buscar(id);
        if (encontrado.isEmpty()) {
            redirect.addFlashAttribute("mensajeError", "No se encontró la aseguradora.");
            return "redirect:/aseguradoras";
        }
        model.addAttribute("aseguradora", encontrado.get());
        return "aseguradoras/formulario";
    }

    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("aseguradora") Aseguradora aseguradora,
            BindingResult resultado, Model model, RedirectAttributes redirect) {
        if (resultado.hasErrors()) return "aseguradoras/formulario";
        try {
            servicio.guardar(aseguradora);
        } catch (IllegalArgumentException | DataAccessException ex) {
            model.addAttribute("mensajeError", "No se pudo guardar la aseguradora. Revise los datos.");
            return "aseguradoras/formulario";
        }
        redirect.addFlashAttribute("mensajeExito", "Aseguradora guardada correctamente.");
        return "redirect:/aseguradoras";
    }

    @PostMapping("/desactivar/{id}")
    public String desactivar(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            servicio.desactivar(id);
            redirect.addFlashAttribute("mensajeExito", "Aseguradora desactivada correctamente.");
        } catch (IllegalArgumentException | DataAccessException ex) {
            redirect.addFlashAttribute("mensajeError",
                    "No se pudo desactivar. Verifique si tiene pólizas activas.");
        }
        return "redirect:/aseguradoras";
    }
}
