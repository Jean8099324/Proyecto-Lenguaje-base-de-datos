package com.rescatevial.controller;

import com.rescatevial.domain.Unidad;
import com.rescatevial.service.PersonalTaller;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.UnidadService;
import jakarta.validation.Valid;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller @RequestMapping("/unidades")
public class UnidadController {
    private final UnidadService service;
    private final PersonalTaller personalTaller;
    private final TallerService talleres;
    public UnidadController(UnidadService service, PersonalTaller personalTaller, TallerService talleres){this.service=service;this.personalTaller=personalTaller;this.talleres=talleres;}
    @GetMapping public String listar(Model model){var unidades=service.listar();model.addAttribute("unidades",unidades);model.addAttribute("totalUnidades",unidades.size());model.addAttribute("tipos",service.tipos());model.addAttribute("estados",estadosUnidad());model.addAttribute("tallerDeUnidad",nombresTaller());return "unidades/listado";}
    @GetMapping("/nuevo") public String nuevo(Model model){model.addAttribute("unidadForm",new Unidad());opciones(model);return "unidades/formulario";}
    @GetMapping("/editar/{id}") public String editar(@PathVariable Long id,Model model,RedirectAttributes r){var u=service.buscar(id);if(u.isEmpty()){r.addFlashAttribute("mensajeError","Unidad no encontrada.");return "redirect:/unidades";}u.get().setIdTaller(personalTaller.tallerDeUnidad(id).orElse(null));model.addAttribute("unidadForm",u.get());opciones(model);return "unidades/formulario";}
    @PostMapping("/guardar") public String guardar(@Valid @ModelAttribute("unidadForm") Unidad u,BindingResult errors,Model model,RedirectAttributes r){if(errors.hasErrors()){model.addAttribute("mensajeError","Complete los campos obligatorios.");opciones(model);return "unidades/formulario";}boolean nueva=u.getId()==null;service.guardar(u);personalTaller.asignarUnidad(nueva?idNueva(u):u.getId(),u.getIdTaller());r.addFlashAttribute("mensajeExito",nueva?"Unidad registrada correctamente.":"Unidad actualizada correctamente.");return "redirect:/unidades";}
    @PostMapping("/{id}/desactivar") public String desactivar(@PathVariable Long id,RedirectAttributes r){service.desactivar(id);r.addFlashAttribute("mensajeExito","Unidad desactivada correctamente.");return "redirect:/unidades";}
    @GetMapping("/{id}/historial") public String historial(@PathVariable Long id,Model model,RedirectAttributes r){var u=service.buscar(id);if(u.isEmpty()){r.addFlashAttribute("mensajeError","Unidad no encontrada.");return "redirect:/unidades";}model.addAttribute("unidad",u.get());model.addAttribute("historial",service.historial(id));return "unidades/historial";}
    private void opciones(Model m){m.addAttribute("tipos",service.tipos());m.addAttribute("estados",estadosUnidad());Object f=m.getAttribute("unidadForm");m.addAttribute("talleres",talleres.disponibles(f instanceof Unidad u?u.getIdTaller():null));}
    /* El SP de inserción no devuelve el id: se toma la unidad más reciente con el mismo nombre. */
    private Long idNueva(Unidad u){return service.listar().stream().filter(x->x.getNombre()!=null&&x.getNombre().equalsIgnoreCase(u.getNombre())).map(item -> item.getId()).filter(java.util.Objects::nonNull).max((a, b) -> Long.compare(a, b)).orElse(null);}
    private java.util.Map<Long,String> nombresTaller(){var nombres=new java.util.HashMap<Long,String>();talleres.listar().forEach(t->nombres.put(t.getId(),t.getNombreTaller()));var r=new java.util.HashMap<Long,String>();personalTaller.unidades().forEach((unidad,taller)->r.put(unidad,nombres.get(taller)));return r;}
    private java.util.List<com.rescatevial.domain.Estado> estadosUnidad(){return new java.util.ArrayList<>(service.estados().stream().filter(e->{String n=e.getNombreEstado();return !"ACTIVO".equalsIgnoreCase(n)&&!"ASIGNADO".equalsIgnoreCase(n)&&!"EN ATENCION".equalsIgnoreCase(n)&&!"REPORTADO".equalsIgnoreCase(n)&&!"TRASLADO".equalsIgnoreCase(n)&&!"FINALIZADO".equalsIgnoreCase(n);}).collect(java.util.stream.Collectors.toMap(e->e.getNombreEstado().trim().toUpperCase(java.util.Locale.ROOT),e->e,(a,b)->a,java.util.LinkedHashMap::new)).values());}
}
