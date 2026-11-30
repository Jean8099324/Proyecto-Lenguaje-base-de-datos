package com.rescatevial.controller;

import com.rescatevial.domain.ArchivoEvidencia;
import com.rescatevial.service.EvidenciaService;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

@Controller
@RequestMapping("/incidentes/{idIncidente}/evidencias")
public class EvidenciaController {
    private final EvidenciaService evidencias;

    public EvidenciaController(EvidenciaService evidencias) {
        this.evidencias = evidencias;
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public String cargar(@PathVariable Long idIncidente, @RequestParam("archivo") MultipartFile archivo,
                         RedirectAttributes redirect) {
        try {
            evidencias.cargar(idIncidente, archivo);
            redirect.addFlashAttribute("mensajeExito", "La evidencia se guardó correctamente.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("mensajeError", mensaje(e));
        }
        return "redirect:/incidentes/detalle/" + idIncidente;
    }

    @GetMapping("/{idEvidencia}/archivo")
    public ResponseEntity<byte[]> archivo(@PathVariable Long idIncidente, @PathVariable Long idEvidencia) {
        return respuestaArchivo(evidencias.descargar(idIncidente, idEvidencia));
    }

    @PostMapping("/{idEvidencia}/eliminar")
    public String eliminar(@PathVariable Long idIncidente, @PathVariable Long idEvidencia,
                           RedirectAttributes redirect) {
        try {
            boolean archivoEliminado = evidencias.eliminar(idIncidente, idEvidencia);
            redirect.addFlashAttribute(archivoEliminado ? "mensajeExito" : "mensajeError",
                    archivoEliminado
                            ? "La evidencia se desactivó y se eliminó de Appwrite."
                            : "La evidencia quedó inactiva en Oracle, pero no se pudo eliminar de Appwrite.");
        } catch (RuntimeException e) {
            redirect.addFlashAttribute("mensajeError", mensaje(e));
        }
        return "redirect:/incidentes/detalle/" + idIncidente;
    }

    static ResponseEntity<byte[]> respuestaArchivo(ArchivoEvidencia archivo) {
        MediaType tipo = MediaType.parseMediaType(archivo.tipoMime());
        return ResponseEntity.ok().contentType(tipo)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        ContentDisposition.inline().filename(archivo.nombreArchivo()).build().toString())
                .header("X-Content-Type-Options", "nosniff")
                .body(archivo.contenido());
    }

    private static String mensaje(RuntimeException error) {
        return error.getMessage() == null ? "No se pudo completar la operación de evidencia." : error.getMessage();
    }
}
