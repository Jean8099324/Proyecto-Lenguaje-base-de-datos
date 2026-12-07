package com.rescatevial.observacion;

import com.rescatevial.service.UsuarioPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Locale;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@RestController
@RequestMapping("/api/observacion-temporal")
class ObservacionTemporalController {

    private final PresenciaTemporal presencia;
    private final EventosConexiones eventos;

    ObservacionTemporalController(PresenciaTemporal presencia, EventosConexiones eventos) {
        this.presencia = presencia;
        this.eventos = eventos;
    }

    // X-Accel-Buffering: no evita que nginx retenga los avisos.
    @GetMapping(path = "/eventos", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    ResponseEntity<SseEmitter> eventos() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("X-Accel-Buffering", "no").body(eventos.suscribir());
    }

    // Latido de cada pestaña abierta; con salida=true, la pestaña se está cerrando o cambiando de página.
    @PostMapping("/presencia")
    ResponseEntity<Void> registrar(Authentication autenticacion, HttpServletRequest solicitud,
            @RequestParam(defaultValue = "unica") String pestana,
            @RequestParam(defaultValue = "0") long inactivo,
            @RequestParam(defaultValue = "false") boolean salida) {
        if (!pestana.matches("[A-Za-z0-9-]{1,40}")) {
            return ResponseEntity.badRequest().build();
        }
        // Los clientes no participan en los avisos ni en los logos de presencia del equipo.
        if (autenticacion.getAuthorities().stream()
                .anyMatch(permiso -> "ROLE_CLIENT".equals(permiso.getAuthority()))) {
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        String cuenta = autenticacion.getName();
        if (salida) {
            presencia.salirPestana(cuenta, pestana, java.time.Instant.now());
            return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
        }
        var sesion = solicitud.getSession(false);
        Object nombre = sesion == null ? null : sesion.getAttribute("nombreUsuario");
        if (nombre == null && autenticacion.getPrincipal() instanceof UsuarioPrincipal usuario) {
            nombre = usuario.getNombreCompleto();
        }
        String visible = nombre instanceof String texto && !texto.isBlank() ? texto : cuenta;
        Object inicialesSesion = sesion == null ? null : sesion.getAttribute("inicialesUsuario");
        String iniciales = inicialesSesion instanceof String texto && texto.matches("[\\p{L}\\p{N}]{1,2}")
                ? texto.toUpperCase(Locale.ROOT) : iniciales(visible);
        boolean administrador = autenticacion.getAuthorities().stream()
                .anyMatch(permiso -> "ROLE_ADMIN".equals(permiso.getAuthority()));
        presencia.registrar(cuenta, visible, iniciales, administrador, pestana,
                sesion == null ? "" : sesion.getId(), Math.min(Math.max(inactivo, 0), 86_400));
        return ResponseEntity.noContent().cacheControl(CacheControl.noStore()).build();
    }

    @GetMapping("/administradores")
    ResponseEntity<List<PresenciaTemporal.Administrador>> administradores() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(presencia.administradoresConectados());
    }

    private static String iniciales(String visible) {
        String[] palabras = visible.strip().split("\\s+");
        String primera = primeraLetra(palabras[0]);
        String segunda = palabras.length > 1 ? primeraLetra(palabras[palabras.length - 1]) : "";
        return (primera + segunda).toUpperCase(Locale.ROOT);
    }

    private static String primeraLetra(String palabra) {
        return palabra.codePoints().filter(Character::isLetterOrDigit).findFirst()
                .stream().mapToObj(Character::toString).findFirst().orElse("?");
    }

    @GetMapping("/panel")
    ResponseEntity<Estado> consultar() {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new Estado(presencia.consultar()));
    }

    record Estado(List<PresenciaTemporal.Persona> personas) {}
}
