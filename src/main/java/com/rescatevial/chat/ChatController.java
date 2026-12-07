package com.rescatevial.chat;

import com.rescatevial.chat.ChatRepository.Contacto;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import com.rescatevial.service.CorreoService;
import com.rescatevial.service.DatoContactoService;
import com.rescatevial.service.LimiteSolicitudes;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.context.request.async.DeferredResult;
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
    private final LimiteSolicitudes respaldos = new LimiteSolicitudes(5, Duration.ofMinutes(10));
    private static final DateTimeFormatter HORA_RESPALDO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Costa_Rica"));
    private static final java.util.regex.Pattern CORREO_VALIDO =
            java.util.regex.Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private final CorreoService correos;
    private final DatoContactoService datos;
    private volatile List<Candidato> candidatos;

    ChatController(UsuarioRepository usuarios, ChatRepository chat, CorreoService correos, DatoContactoService datos) {
        this.usuarios = usuarios;
        this.chat = chat;
        this.correos = correos;
        this.datos = datos;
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
                .map(candidato -> new ContactoListado(candidato.id(), candidato.nombre(), candidato.equipo(), candidato.cuenta()))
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
                    .map(item -> item.join())
                    .sorted(Comparator.comparing(item -> item.nombre(), String.CASE_INSENSITIVE_ORDER))
                    .toList();
        }
    }

    // Los chats duran 24 horas desde el último mensaje: antes de borrarlos se envían al correo registrado.
    static final Duration DURACION_CHAT = Duration.ofHours(24);

    @Scheduled(initialDelay = 60_000, fixedDelay = 600_000)
    void borrarVencidas() {
        for (ChatRepository.Vencida vencida : chat.vencidas(Instant.now().minus(DURACION_CHAT))) {
            try {
                List<ChatRepository.Linea> lineas = chat.conversacion(vencida.usuario(), vencida.contacto());
                String correo = correoRegistrado(vencida.usuario());
                if (!lineas.isEmpty() && correo != null) {
                    ChatRepository.Linea primera = lineas.getFirst();
                    correos.enviarRespaldoChat(correo, primera.propio() ? primera.remitente() : primera.destinatario(),
                            primera.propio() ? primera.destinatario() : primera.remitente(), textoRespaldo(lineas));
                }
                chat.borrar(vencida.usuario(), vencida.contacto());
            } catch (RuntimeException e) {
                // Si el correo falla, la conversación se conserva y se reintenta en la próxima revisión.
                LOGGER.warn("No se pudo respaldar el chat vencido del usuario {}", vencida.usuario(), e);
            }
        }
    }

    String correoRegistrado(long usuario) {
        return datos.correos(usuario).stream()
                .filter(dato -> dato.getIdEstado() != null && dato.getIdEstado() == 1L)
                .map(dato -> dato.getValor())
                .filter(valor -> valor != null && CORREO_VALIDO.matcher(valor.strip()).matches())
                .map(item -> item.strip())
                .findFirst()
                .orElse(null);
    }

    static String textoRespaldo(List<ChatRepository.Linea> lineas) {
        StringBuilder texto = new StringBuilder();
        for (ChatRepository.Linea linea : lineas) {
            texto.append('[').append(HORA_RESPALDO.format(Instant.parse(linea.enviado()))).append("] ")
                    .append(linea.propio() ? "Yo" : linea.remitente()).append(": ")
                    .append(linea.zumbido() ? "(zumbido)" : linea.texto()).append('\n');
        }
        return texto.toString();
    }

    @GetMapping("/api/chat/mensajes/{contacto}")
    @ResponseBody
    List<ChatRepository.Mensaje> mensajes(@PathVariable long contacto,
            @RequestParam(defaultValue = "9223372036854775807") long antes,
            @RequestParam(defaultValue = "false") boolean leer,
            Authentication auth, HttpSession sesion) {
        long yo = actual(auth, sesion).id();
        List<ChatRepository.Mensaje> lista = chat.mensajes(yo, contacto, antes);
        // leer: la conversación está a la vista; lo recibido hasta aquí deja de contar como no leído.
        if (leer && !lista.isEmpty()) chat.marcarLeido(yo, contacto, lista.getLast().id());
        return lista;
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
        Contacto destino = destino(contacto, yo, auth);
        if (esZumbido) {
            limitar(zumbidos, yo);
        }
        try {
            chat.enviar(yo, destino, texto.strip(), envio.solicitud(), esZumbido);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    // Mensaje de voz: el cuerpo es la grabación tal cual (audio/webm, audio/ogg o audio/mp4), hasta 2 MB.
    @PostMapping("/api/chat/audios/{contacto}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void enviarAudio(@PathVariable long contacto, @RequestParam UUID solicitud,
            @RequestHeader(value = "Content-Type", required = false) String tipo, @RequestBody byte[] datos,
            Authentication auth, HttpSession sesion) {
        Contacto yo = actual(auth, sesion);
        limitar(envios, yo);
        String base = tipo == null ? "" : tipo.split(";", 2)[0].strip().toLowerCase(Locale.ROOT);
        if (!TIPOS_AUDIO.contains(base) || datos.length == 0 || datos.length > MAXIMO_AUDIO) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Contacto destino = destino(contacto, yo, auth);
        try {
            chat.enviar(yo, destino, TEXTO_AUDIO, solicitud, false, base, datos);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT);
        }
    }

    @GetMapping("/api/chat/audios/{id}")
    ResponseEntity<byte[]> audio(@PathVariable long id, Authentication auth, HttpSession sesion) {
        ChatRepository.Audio audio = chat.audio(actual(auth, sesion).id(), id);
        if (audio == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(audio.tipo()))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(24)).cachePrivate())
                .body(audio.datos());
    }

    private static final Set<String> TIPOS_AUDIO = Set.of("audio/webm", "audio/ogg", "audio/mp4");
    private static final int MAXIMO_AUDIO = 2 * 1024 * 1024;
    // Texto del mensaje de voz: se ve en la bandeja y en el respaldo por correo.
    static final String TEXTO_AUDIO = "🎤 Mensaje de voz";

    private Contacto destino(long contacto, Contacto yo, Authentication auth) {
        return usuarios.findById(contacto)
                .flatMap(usuario -> usuarios.findByUsernameAndActivoTrue(usuario.getUsername()))
                .filter(usuario -> Objects.equals(usuario.getId(), contacto))
                .filter(usuario -> permitido(usuario, yo, admin(auth)))
                .map(ChatController::contacto)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    // Llamadas de voz (WebRTC): el servidor solo pasa las señales entre los dos navegadores; el audio va directo.
    // Cada señal queda también en el buzón de quien la envía, para que sus otras pestañas sepan que ya se atendió.
    private static final Set<String> TIPOS_SENAL = Set.of("oferta", "respuesta", "colgar", "rechazar", "ocupado");
    private static final long VIDA_SENAL = 60_000;
    private final LimiteSolicitudes senales = new LimiteSolicitudes(30, Duration.ofMinutes(1));
    private final Map<Long, List<Senal>> buzones = new ConcurrentHashMap<>();
    private final AtomicLong numeroSenal = new AtomicLong();
    private final Map<Long, List<Espera>> esperas = new ConcurrentHashMap<>();

    @PostMapping("/api/chat/llamadas/{contacto}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void senal(@PathVariable long contacto, @RequestBody SenalEnviada senal, Authentication auth, HttpSession sesion) {
        Contacto yo = actual(auth, sesion);
        limitar(senales, yo);
        if (senal.llamada() == null || !TIPOS_SENAL.contains(senal.tipo())
                || (senal.datos() != null && senal.datos().length() > 20_000)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        Contacto destino = destino(contacto, yo, auth);
        long ahora = System.currentTimeMillis();
        String llamada = senal.llamada().toString();
        guardarSenal(destino.id(), new Senal(numeroSenal.incrementAndGet(), llamada, yo.id(), yo.nombre(), false,
                senal.tipo(), senal.datos(), ahora));
        guardarSenal(yo.id(), new Senal(numeroSenal.incrementAndGet(), llamada, destino.id(), destino.nombre(), true,
                senal.tipo(), null, ahora));
    }

    // Espera larga: si no hay señales nuevas, la respuesta queda abierta hasta 25 s y sale en cuanto llega una.
    // Así la llamada entra al instante aunque la pestaña esté en segundo plano (el navegador frena los temporizadores).
    @GetMapping("/api/chat/llamadas")
    @ResponseBody
    DeferredResult<Senales> senales(@RequestParam(defaultValue = "0") long desde,
            @RequestParam(defaultValue = "false") boolean esperar, Authentication auth, HttpSession sesion) {
        long usuario = actual(auth, sesion).id();
        DeferredResult<Senales> resultado = new DeferredResult<>(25_000L);
        Senales actuales = senalesDesde(usuario, desde);
        if (!esperar || !actuales.senales().isEmpty()) {
            resultado.setResult(actuales);
            return resultado;
        }
        Espera espera = new Espera(desde, resultado);
        esperas.computeIfAbsent(usuario, id -> new CopyOnWriteArrayList<>()).add(espera);
        Runnable quitar = () -> esperas.computeIfPresent(usuario, (id, lista) -> {
            lista.remove(espera);
            return lista.isEmpty() ? null : lista;
        });
        resultado.onTimeout(() -> resultado.setResult(senalesDesde(usuario, desde)));
        resultado.onCompletion(quitar);
        resultado.onError(error -> quitar.run());
        // Por si llegó una señal entre la consulta y el registro de la espera.
        Senales otraVez = senalesDesde(usuario, desde);
        if (!otraVez.senales().isEmpty()) resultado.setResult(otraVez);
        return resultado;
    }

    private Senales senalesDesde(long usuario, long desde) {
        long limite = System.currentTimeMillis() - VIDA_SENAL;
        List<Senal> lista = buzones.getOrDefault(usuario, List.of());
        List<Senal> nuevas = lista.stream().filter(item -> item.numero() > desde && item.enviada() > limite).toList();
        return new Senales(numeroSenal.get(), nuevas);
    }

    private void guardarSenal(long usuario, Senal senal) {
        long limite = senal.enviada() - VIDA_SENAL;
        buzones.compute(usuario, (id, lista) -> {
            List<Senal> nueva = new ArrayList<>();
            if (lista != null) {
                lista.stream().filter(item -> item.enviada() > limite).forEach(nueva::add);
            }
            if (nueva.size() >= 50) {
                nueva.removeFirst();
            }
            nueva.add(senal);
            return List.copyOf(nueva);
        });
        for (Espera espera : esperas.getOrDefault(usuario, List.of())) {
            espera.resultado().setResult(senalesDesde(usuario, espera.desde()));
        }
    }

    @Scheduled(initialDelay = 300_000, fixedDelay = 300_000)
    void limpiarSenales() {
        long limite = System.currentTimeMillis() - VIDA_SENAL;
        buzones.entrySet().removeIf(entrada -> entrada.getValue().stream().allMatch(item -> item.enviada() <= limite));
    }

    // Al salir del chat se ofrece respaldar la conversación: se precarga el texto (para Compartir en el
    // teléfono) y el correo registrado del usuario, que puede cambiar o escribir si no tiene.
    @GetMapping("/api/chat/conversaciones/{contacto}/respaldo")
    @ResponseBody
    Respaldo respaldo(@PathVariable long contacto, Authentication auth, HttpSession sesion) {
        Contacto yo = actual(auth, sesion);
        List<ChatRepository.Linea> lineas = chat.conversacion(yo.id(), contacto);
        if (lineas.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }
        String correo = correoRegistrado(yo.id());
        ChatRepository.Linea primera = lineas.getFirst();
        String otro = primera.propio() ? primera.destinatario() : primera.remitente();
        return new Respaldo(otro, correo, textoRespaldo(lineas));
    }

    // "Sí": envía la conversación al correo indicado antes de borrarla.
    @PostMapping("/api/chat/conversaciones/{contacto}/respaldo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void respaldar(@PathVariable long contacto, @RequestBody DestinoRespaldo destino,
            Authentication auth, HttpSession sesion) {
        String correo = destino.correo() == null ? "" : destino.correo().strip();
        if (correo.length() > 254 || !CORREO_VALIDO.matcher(correo).matches()) {
            throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
        }
        Contacto yo = actual(auth, sesion);
        limitar(respaldos, yo);
        Respaldo respaldo = respaldo(contacto, auth, sesion);
        try {
            correos.enviarRespaldoChat(correo, yo.nombre(), respaldo.contacto(), respaldo.texto());
        } catch (RuntimeException e) {
            LOGGER.warn("No se pudo enviar el respaldo del chat del usuario {}", yo.id(), e);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
        }
    }

    // Al salir del chat (después del respaldo, o con "No"): la conversación se borra de la bandeja del usuario.
    @DeleteMapping("/api/chat/conversaciones/{contacto}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void borrar(@PathVariable long contacto, Authentication auth, HttpSession sesion) {
        chat.borrar(actual(auth, sesion).id(), contacto);
    }

    // Al cerrar sesión: si tiene conversaciones se pregunta si se envían al correo, se eliminan o se cancela.
    @GetMapping("/api/chat/salida")
    @ResponseBody
    Salida salida(Authentication auth, HttpSession sesion) {
        long yo = actual(auth, sesion).id();
        List<ChatRepository.Conversacion> lista = chat.bandeja(yo);
        return new Salida(lista.size(), correoRegistrado(yo), lista.isEmpty() ? "" : textoCompleto(yo, lista));
    }

    // Todas las conversaciones en un texto: para el correo de respaldo y para "Compartir".
    private String textoCompleto(long yo, List<ChatRepository.Conversacion> lista) {
        StringBuilder texto = new StringBuilder();
        for (ChatRepository.Conversacion conversacion : lista) {
            texto.append("===== ").append(conversacion.nombre()).append(" =====\n")
                    .append(textoRespaldo(chat.conversacion(yo, conversacion.contacto()))).append('\n');
        }
        return texto.toString();
    }

    // "Enviar al correo": todas sus conversaciones van en un solo correo y luego se borran. "Eliminar": solo se borran.
    @PostMapping("/api/chat/salida")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void salir(@RequestBody DestinoSalida destino, Authentication auth, HttpSession sesion) {
        Contacto yo = actual(auth, sesion);
        List<ChatRepository.Conversacion> lista = chat.bandeja(yo.id());
        if (destino.respaldar() && !lista.isEmpty()) {
            String correo = destino.correo() == null ? "" : destino.correo().strip();
            if (correo.length() > 254 || !CORREO_VALIDO.matcher(correo).matches()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_CONTENT);
            }
            limitar(respaldos, yo);
            try {
                correos.enviarRespaldoChat(correo, yo.nombre(), lista.size() == 1 ? lista.getFirst().nombre() : "tus contactos",
                        textoCompleto(yo.id(), lista));
            } catch (RuntimeException e) {
                LOGGER.warn("No se pudo enviar el respaldo del chat del usuario {}", yo.id(), e);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            }
        }
        for (ChatRepository.Conversacion conversacion : lista) {
            chat.borrar(yo.id(), conversacion.contacto());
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
        // Chat interno: solo entre el equipo. A los clientes se les atiende desde el chat de soporte (sección Clientes).
        return candidato.id() != yo.id() && candidato.equipo();
    }

    private static Candidato candidato(Usuario usuario) {
        boolean cliente = "CLIENTE".equalsIgnoreCase(usuario.getTipoUsuarioNombre());
        // Equipo: administración y despacho (servicio al cliente).
        boolean equipo = !cliente && usuario.getRoles().stream()
                .anyMatch(rol -> "ADMIN".equalsIgnoreCase(rol.getNombre().trim())
                        || "SERVICIO_CLIENTE".equalsIgnoreCase(rol.getNombre().trim()));
        boolean clienteChat = cliente || usuario.getRoles().stream()
                .anyMatch(rol -> "CLIENT".equalsIgnoreCase(rol.getNombre().trim()));
        return new Candidato(usuario.getId(), contacto(usuario).nombre(), equipo, clienteChat, usuario.getUsername());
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
    record SenalEnviada(UUID llamada, String tipo, String datos) {}
    // propia: la envió este mismo usuario (desde otra pestaña); contacto es siempre la otra persona.
    record Senal(long numero, String llamada, long contacto, String nombre, boolean propia, String tipo, String datos,
                 long enviada) {}
    record Senales(long ultimo, List<Senal> senales) {}
    private record Espera(long desde, DeferredResult<Senales> resultado) {}
    record Respaldo(String contacto, String correo, String texto) {}
    record DestinoRespaldo(String correo) {}
    record Salida(int conversaciones, String correo, String texto) {}
    record DestinoSalida(boolean respaldar, String correo) {}
    // cuenta: para unir el contacto con su presencia (conectado o desconectado).
    record ContactoListado(long id, String nombre, boolean equipo, String cuenta) {}
    private record Candidato(long id, String nombre, boolean equipo, boolean cliente, String cuenta) {}
    private record Cuenta(String username, Contacto contacto) implements Serializable {}
}
