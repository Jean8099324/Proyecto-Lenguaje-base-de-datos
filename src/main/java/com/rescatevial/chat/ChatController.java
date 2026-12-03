package com.rescatevial.chat;

import com.rescatevial.chat.ChatRepository.Contacto;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import com.rescatevial.service.LimiteSolicitudes;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Duration;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@Controller
class ChatController {

    private static final Logger LOGGER = LoggerFactory.getLogger(ChatController.class);
    private static final String CUENTA_CHAT = ChatController.class.getName() + ".cuenta";
    private final UsuarioRepository usuarios;
    private final ChatRepository chat;
    private final LimiteSolicitudes busquedas = new LimiteSolicitudes(25, Duration.ofMinutes(1));
    private final LimiteSolicitudes envios = new LimiteSolicitudes(40, Duration.ofMinutes(1));
    private final LimiteSolicitudes zumbidos = new LimiteSolicitudes(1, Duration.ofSeconds(10));
    private volatile List<Candidato> candidatos;

    ChatController(UsuarioRepository usuarios, ChatRepository chat) {
        this.usuarios = usuarios;
        this.chat = chat;
    }

    @GetMapping("/chat")
    String pagina() {
        return "chat/index";
    }

    @GetMapping("/api/chat/bandeja")
    @ResponseBody
    List<ChatRepository.Conversacion> bandeja(Authentication auth, HttpSession sesion) {
        return chat.bandeja(actual(auth, sesion).id());
    }

    @GetMapping("/api/chat/contacto")
    @ResponseBody
    Contacto contacto(@RequestParam String cuenta, Authentication auth, HttpSession sesion) {
        Contacto yo = actual(auth, sesion);
        limitar(busquedas, yo);
        if (cuenta.isBlank() || cuenta.length() > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return usuarios.findByUsernameAndActivoTrue(cuenta.strip())
                .filter(usuario -> permitido(usuario, yo, admin(auth)))
                .map(ChatController::contacto)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    @GetMapping("/api/chat/contactos")
    @ResponseBody
    List<ContactoListado> contactos(Authentication auth, HttpSession sesion) {
        Contacto yo = actual(auth, sesion);
        limitar(busquedas, yo);
        boolean admin = admin(auth);
        return candidatos().stream()
                .filter(candidato -> permitido(candidato, yo, admin))
                .map(candidato -> new ContactoListado(candidato.id(), candidato.nombre(), candidato.equipo()))
                .toList();
    }

    // Cada usuario necesita una consulta de roles (varios segundos en total), así que la lista
    // se prepara en segundo plano y quien abre el chat recibe la última versión sin esperar.
    @Scheduled(initialDelay = 5_000, fixedDelay = 120_000)
    void refrescarCandidatos() {
        try {
            candidatos = cargarCandidatos();
        } catch (RuntimeException e) {
            LOGGER.warn("No se pudo actualizar la lista de contactos del chat", e);
        }
    }

    private List<Candidato> candidatos() {
        List<Candidato> actuales = candidatos;
        if (actuales == null) {
            synchronized (this) {
                if (candidatos == null) {
                    candidatos = cargarCandidatos();
                }
                actuales = candidatos;
            }
        }
        return actuales;
    }

    private List<Candidato> cargarCandidatos() {
        try (var hilos = Executors.newFixedThreadPool(4)) {
            var tareas = usuarios.findByActivoTrue().stream()
                    .map(usuario -> CompletableFuture.supplyAsync(() -> {
                        usuario.setRoles(new LinkedHashSet<>(usuarios.findRolesByUserId(usuario.getId())));
                        return candidato(usuario);
                    }, hilos))
                    .toList();
            return tareas.stream()
                    .map(CompletableFuture::join)
                    .sorted(Comparator.comparing(Candidato::nombre, String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
    }

    @GetMapping("/api/chat/mensajes/{contacto}")
    @ResponseBody
    List<ChatRepository.Mensaje> mensajes(@PathVariable long contacto,
            @RequestParam(defaultValue = "9223372036854775807") long antes,
            Authentication auth, HttpSession sesion) {
        return chat.mensajes(actual(auth, sesion).id(), contacto, antes);
    }

    @PostMapping("/api/chat/mensajes/{contacto}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void enviar(@PathVariable long contacto, @RequestBody Envio envio, Authentication auth, HttpSession sesion) {
        Contacto yo = actual(auth, sesion);
        limitar(envios, yo);
        boolean esZumbido = Boolean.TRUE.equals(envio.zumbido());
        String texto = esZumbido ? "Zumbido" : envio.texto();
        if (texto == null || texto.isBlank() || texto.length() > 2000 || envio.solicitud() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        var destino = usuarios.findById(contacto)
                .flatMap(usuario -> usuarios.findByUsernameAndActivoTrue(usuario.getUsername()))
                .filter(usuario -> Objects.equals(usuario.getId(), contacto))
                .filter(usuario -> permitido(usuario, yo, admin(auth)))
                .map(ChatController::contacto)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        if (esZumbido) {
            limitar(zumbidos, yo);
        }
        try {
            chat.enviar(yo, destino, texto.strip(), envio.solicitud(), esZumbido);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    private Contacto actual(Authentication auth, HttpSession sesion) {
        if (sesion.getAttribute(CUENTA_CHAT) instanceof Cuenta cuenta && auth.getName().equals(cuenta.username())) {
            return cuenta.contacto();
        }
        Contacto contacto = usuarios.findByUsernameAndActivoTrue(auth.getName())
                .map(ChatController::contacto)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        sesion.setAttribute(CUENTA_CHAT, new Cuenta(auth.getName(), contacto));
        return contacto;
    }

    private static boolean permitido(Usuario usuario, Contacto yo, boolean admin) {
        return permitido(candidato(usuario), yo, admin);
    }

    private static boolean permitido(Candidato candidato, Contacto yo, boolean admin) {
        return candidato.id() != yo.id() && (candidato.equipo() || (admin && candidato.cliente()));
    }

    private static Candidato candidato(Usuario usuario) {
        boolean cliente = "CLIENTE".equalsIgnoreCase(usuario.getTipoUsuarioNombre());
        boolean equipo = !cliente && usuario.getRoles().stream()
                .anyMatch(rol -> "ADMIN".equalsIgnoreCase(rol.getNombre().trim()));
        boolean clienteChat = cliente || usuario.getRoles().stream()
                .anyMatch(rol -> "CLIENT".equalsIgnoreCase(rol.getNombre().trim()));
        return new Candidato(usuario.getId(), contacto(usuario).nombre(), equipo, clienteChat);
    }

    private static boolean admin(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(rol -> "ROLE_ADMIN".equals(rol.getAuthority()));
    }

    private static Contacto contacto(Usuario usuario) {
        String nombre = Stream.of(usuario.getNombre(), usuario.getPrimerApellido(), usuario.getSegundoApellido())
                .filter(parte -> parte != null && !parte.isBlank())
                .collect(Collectors.joining(" "));
        return new Contacto(usuario.getId(), nombre.isBlank() ? usuario.getUsername() : nombre);
    }

    private static void limitar(LimiteSolicitudes limite, Contacto usuario) {
        if (!limite.permitir(Long.toString(usuario.id()))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
    }

    record Envio(String texto, UUID solicitud, Boolean zumbido) {}
    record ContactoListado(long id, String nombre, boolean equipo) {}
    private record Candidato(long id, String nombre, boolean equipo, boolean cliente) {}
    private record Cuenta(String username, Contacto contacto) implements Serializable {}
}
