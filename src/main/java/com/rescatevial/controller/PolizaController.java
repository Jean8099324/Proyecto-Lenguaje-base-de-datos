package com.rescatevial.controller;

import com.rescatevial.domain.Poliza;
import com.rescatevial.service.AseguradoraService;
import com.rescatevial.service.PolizaService;
import jakarta.validation.Valid;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/polizas")
public class PolizaController {
    private final PolizaService servicio;
    private final AseguradoraService aseguradoras;

    public PolizaController(PolizaService servicio, AseguradoraService aseguradoras) {
        this.servicio = servicio;
        this.aseguradoras = aseguradoras;
    }

    @GetMapping({"", "/listado"})
    public String listado(Model model) {
        var polizas = servicio.listar();
        model.addAttribute("polizas", polizas);
        model.addAttribute("activas", polizas.stream().filter(poliza -> poliza.isActiva()).count());
        return "polizas/listado";
    }

    @GetMapping("/nuevo")
    public String nuevo(Model model) {
        model.addAttribute("poliza", new Poliza());
        return formulario(model);
    }

    @GetMapping("/modificar/{id}")
    public String modificar(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        var encontrado = servicio.buscar(id);
        if (encontrado.isEmpty()) {
            redirect.addFlashAttribute("mensajeError", "No se encontró la póliza.");
            return "redirect:/polizas";
        }
        model.addAttribute("poliza", encontrado.get());
        return formulario(model);
    }

    @PostMapping("/guardar")
    public String guardar(@Valid @ModelAttribute("poliza") Poliza poliza,
            BindingResult resultado, Model model, RedirectAttributes redirect) {
        if (resultado.hasErrors()) return formulario(model);
        try {
            servicio.guardar(poliza);
        } catch (IllegalArgumentException ex) {
            model.addAttribute("mensajeError", ex.getMessage());
            return formulario(model);
        } catch (DataAccessException ex) {
            model.addAttribute("mensajeError", "No se pudo guardar la póliza. Revise el número, las fechas y los datos relacionados.");
            return formulario(model);
        }
        redirect.addFlashAttribute("mensajeExito", "Póliza guardada correctamente.");
        return "redirect:/polizas";
    }

    @PostMapping("/desactivar/{id}")
    public String desactivar(@PathVariable Long id, RedirectAttributes redirect) {
        try {
            servicio.desactivar(id);
            redirect.addFlashAttribute("mensajeExito", "Póliza desactivada correctamente.");
        } catch (IllegalArgumentException | DataAccessException ex) {
            redirect.addFlashAttribute("mensajeError", "No se pudo desactivar la póliza.");
        }
        return "redirect:/polizas";
    }

    private String formulario(Model model) {
        model.addAttribute("aseguradoras", aseguradoras.listar());
        model.addAttribute("vehiculos", servicio.vehiculos());
        return "polizas/formulario";
    }
}
