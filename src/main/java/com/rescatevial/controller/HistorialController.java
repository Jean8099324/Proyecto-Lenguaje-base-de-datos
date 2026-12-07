package com.rescatevial.controller;

import com.rescatevial.repository.HistorialConsultaRepository;
import java.time.LocalDate;
import java.util.List;
import org.springframework.dao.DataAccessException;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

/** Consulta de la trazabilidad de incidentes. No registra ni altera datos. */
@Controller
@RequestMapping("/historial")
public class HistorialController {
    private final HistorialConsultaRepository repositorio;

    public HistorialController(HistorialConsultaRepository repositorio) {
        this.repositorio = repositorio;
    }

    @GetMapping
    public String listado(@RequestParam(required = false) String buscar,
                          @RequestParam(required = false) String estado,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
                          @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta,
                          @RequestParam(defaultValue = "1") int pagina,
                          Model model) {
        model.addAttribute("buscar", buscar == null ? "" : buscar);
        model.addAttribute("estado", estado == null ? "" : estado);
        model.addAttribute("desde", desde);
        model.addAttribute("hasta", hasta);
        if (desde != null && hasta != null && desde.isAfter(hasta)) {
            model.addAttribute("mensajeError", "La fecha inicial no puede ser posterior a la final.");
            model.addAttribute("incidentes", List.of());
            model.addAttribute("total", 0);
            model.addAttribute("paginaActual", 1);
            model.addAttribute("totalPaginas", 1);
            return "historial/listado";
        }
        try {
            var resultado = repositorio.buscar(buscar, estado, desde, hasta, Math.max(1, pagina));
            if (resultado.actual() > resultado.paginas()) {
                resultado = repositorio.buscar(buscar, estado, desde, hasta, resultado.paginas());
            }
            model.addAttribute("incidentes", resultado.incidentes());
            model.addAttribute("total", resultado.total());
            model.addAttribute("paginaActual", resultado.actual());
            model.addAttribute("totalPaginas", resultado.paginas());
        } catch (DataAccessException ex) {
            model.addAttribute("mensajeError", "No se pudo consultar Historial en Oracle. Verifique la instalación del paquete FIDE_PROYECTO_FINAL_RESCATE_VIAL_CR_PCK.");
            model.addAttribute("incidentes", List.of());
            model.addAttribute("total", 0);
            model.addAttribute("paginaActual", 1);
            model.addAttribute("totalPaginas", 1);
        }
        return "historial/listado";
    }

    @GetMapping("/{id}")
    public String detalle(@PathVariable Long id, Model model, RedirectAttributes redirect) {
        if (id == null || id <= 0) {
            redirect.addFlashAttribute("mensajeError", "Número de incidente inválido.");
            return "redirect:/historial";
        }
        try {
            var incidente = repositorio.detalle(id);
            if (incidente == null) {
                redirect.addFlashAttribute("mensajeError", "El incidente no existe.");
                return "redirect:/historial";
            }
            model.addAttribute("incidente", incidente);
            model.addAttribute("eventos", repositorio.eventos(id));
            model.addAttribute("recursos", repositorio.recursos(id));
            model.addAttribute("servicios", repositorio.servicios(id));
            model.addAttribute("reparaciones", repositorio.reparaciones(id));
            model.addAttribute("repuestos", repositorio.repuestos(id));
            model.addAttribute("movimientos", repositorio.movimientos(id));
            model.addAttribute("evidencias", repositorio.evidencias(id));
            model.addAttribute("proformas", repositorio.proformas(id));
            model.addAttribute("facturas", repositorio.facturas(id));
            model.addAttribute("pagos", repositorio.pagos(id));
            model.addAttribute("transacciones", repositorio.transacciones(id));
            return "historial/detalle";
        } catch (DataAccessException ex) {
            redirect.addFlashAttribute("mensajeError", "No se pudo cargar el historial desde Oracle. Verifique que FIDE_PROYECTO_FINAL_RESCATE_VIAL_CR_PCK esté instalado y compilado.");
            return "redirect:/historial";
        }
    }
}
