package com.rescatevial.controller;

import com.rescatevial.service.EvidenciaService;
import com.rescatevial.service.PortalClienteService;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/cliente/incidentes/{idIncidente}/evidencias")
public class ClienteEvidenciaController {
    private final EvidenciaService evidencias;
    private final PortalClienteService portal;

    public ClienteEvidenciaController(EvidenciaService evidencias, PortalClienteService portal) {
        this.evidencias = evidencias;
        this.portal = portal;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public String cargar(@PathVariable Long idIncidente, @RequestParam("archivo") MultipartFile archivo,
                         Authentication authentication, RedirectAttributes redirect) {
        portal.incidentePropio(authentication, idIncidente);
        try {
            evidencias.cargar(idIncidente, archivo);
            redirect.addFlashAttribute("mensajeExito", "La foto se agregó al incidente.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("mensajeError", e.getMessage());
        }
        return "redirect:/cliente/incidentes/" + idIncidente;
    }

    @GetMapping("/{idEvidencia}/archivo")
    public ResponseEntity<byte[]> archivo(@PathVariable Long idIncidente, @PathVariable Long idEvidencia,
                                          Authentication authentication) {
        portal.incidentePropio(authentication, idIncidente);
        return EvidenciaController.respuestaArchivo(evidencias.descargar(idIncidente, idEvidencia));
    }
}
