package com.rescatevial.chat;

import com.rescatevial.chat.SoporteRepository.Autor;
import com.rescatevial.chat.SoporteRepository.Enlace;
import com.rescatevial.chat.SoporteRepository.Estado;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import com.rescatevial.service.CorreoService;
import com.rescatevial.service.DatoContactoService;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.LimiteSolicitudes;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.Serializable;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

/**
 * Chat de clientes. El cliente conversa primero con un bot de opciones sencillas; la última opción lo comunica
 * con un asesor. Cualquier administrador o persona de despacho puede responder y marcar el caso como atendido.
 * Los chats duran 24 horas desde el último mensaje: antes de borrarlos se envían al correo registrado del cliente.
 */
@Controller
class SoporteController {

    private static final Logger LOGGER = LoggerFactory.getLogger(SoporteController.class);
    private static final String SESION = SoporteController.class.getName() + ".persona";
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
            .withZone(ZoneId.of("America/Costa_Rica"));
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final java.util.regex.Pattern CORREO_VALIDO =
            java.util.regex.Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    static final String BOT = "Asistente RescateVial";

    private static final List<String> MENU = BotSoporte.MENU;
    static final String BOT_IA = "Asistente RescateVial · IA";

    private final SoporteRepository soporte;
    private final UsuarioRepository usuarios;
    private final IncidenteService incidentes;
    private final BotSoporte cerebro;
    // Clientes con una respuesta de la IA en camino: la vista muestra "escribiendo…".
    private final java.util.Set<Long> escribiendo = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final java.util.concurrent.ExecutorService hilosIA = java.util.concurrent.Executors.newFixedThreadPool(4);
    private final CorreoService correos;
    private final DatoContactoService datos;
    private final LimiteSolicitudes envios = new LimiteSolicitudes(40, Duration.ofMinutes(1));

    SoporteController(SoporteRepository soporte, UsuarioRepository usuarios, IncidenteService incidentes,
            CorreoService correos, DatoContactoService datos, BotSoporte cerebro) {
        this.cerebro = cerebro;
        this.soporte = soporte;
        this.usuarios = usuarios;
        this.incidentes = incidentes;
        this.correos = correos;
        this.datos = datos;
    }

    // ---------- Páginas (se abren dentro de la ventana flotante) ----------

    @GetMapping("/soporte")
    String paginaCliente(Model model, HttpServletRequest solicitud) {
        model.addAttribute("modoSoporte", "cliente");
        model.addAttribute("apiSoporte", solicitud.getContextPath() + "/api/soporte");
        return "chat/soporte";
    }

    @GetMapping("/soporte/clientes/{cliente}")
    String paginaAsesor(@PathVariable long cliente, Model model, HttpServletRequest solicitud) {
        model.addAttribute("modoSoporte", "asesor");
        model.addAttribute("apiSoporte", solicitud.getContextPath() + "/api/soporte/clientes/" + cliente);
        return "chat/soporte";
    }

    // ---------- Cliente ----------

    @GetMapping("/api/soporte")
    @ResponseBody
    Vista vistaCliente(@RequestParam(defaultValue = "false") boolean leer, Authentication auth, HttpSession sesion,
            HttpServletRequest solicitud) {
        Persona yo = persona(auth, sesion);
        // Primera vez (o tras borrarse a las 24 horas): el bot saluda con el menú.
        if (soporte.conversacion(yo.id()) == null) {
            soporte.guardar(yo.id(), yo.nombre(), Estado.BOT, null, null);
            bot(yo.id(), "¡Hola, " + primerNombre(yo.nombre()) + "! Soy el asistente de RescateVial. ¿En qué te ayudo?",
                    MENU, null);
        }
        if (leer) soporte.marcarLeido("c", yo.id());
        return vista(yo.id());
    }

    @GetMapping("/api/soporte/resumen")
    @ResponseBody
    ResumenCliente resumenCliente(Authentication auth, HttpSession sesion) {
        long yo = persona(auth, sesion).id();
        return new ResumenCliente(soporte.ultimoId(yo), soporte.sinLeerCliente(yo));
    }

    @PostMapping("/api/soporte/mensajes")
    @ResponseBody
    Vista escribirCliente(@RequestBody Envio envio, Authentication auth, HttpSession sesion,
            HttpServletRequest solicitud) {
        Persona yo = persona(auth, sesion);
        limitar(yo);
        String texto = validar(envio);
        var actual = soporte.conversacion(yo.id());
        if (actual == null) {
            soporte.guardar(yo.id(), yo.nombre(), Estado.BOT, null, null);
            actual = soporte.conversacion(yo.id());
        }
        if (!soporte.agregar(yo.id(), Autor.CLIENTE, yo.nombre(), texto, null, null, envio.solicitud())) {
            return vista(yo.id());
        }
        switch (actual.estado()) {
            case BOT -> responderBot(yo, texto, solicitud.getContextPath());
            // Atendido y vuelve a escribir: empieza otra consulta con el bot.
            case ATENDIDO -> {
                soporte.guardar(yo.id(), yo.nombre(), Estado.BOT, null, null);
                responderBot(yo, texto, solicitud.getContextPath());
            }
            default -> { } // En espera o con asesor: el mensaje queda para los asesores.
        }
        soporte.marcarLeido("c", yo.id());
        return vista(yo.id());
    }

    /** Botón de una opción del menú: se registra como si el cliente la hubiera escrito. */
    @PostMapping("/api/soporte/opcion")
    @ResponseBody
    Vista opcion(@RequestBody Opcion opcion, Authentication auth, HttpSession sesion, HttpServletRequest solicitud) {
        // Las opciones son las del último mensaje del bot (menú principal, comerciales, etc.).
        long yo = persona(auth, sesion).id();
        List<String> opciones = soporte.mensajes(yo).stream().filter(m -> m.autor() == Autor.BOT)
                .reduce((primero, segundo) -> segundo).map(SoporteRepository.Mensaje::opciones)
                .filter(lista -> !lista.isEmpty()).orElse(MENU);
        if (opcion.numero() < 1 || opcion.numero() > opciones.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return escribirCliente(new Envio(opciones.get(opcion.numero() - 1), opcion.solicitud()), auth, sesion, solicitud);
    }

    // ---------- Asesores (administradores y despacho) ----------

    @GetMapping("/api/soporte/clientes")
    @ResponseBody
    List<SoporteRepository.Resumen> clientes(Authentication auth, HttpSession sesion) {
        return soporte.paraAsesores(persona(auth, sesion).id());
    }

    @GetMapping("/api/soporte/clientes/{cliente}")
    @ResponseBody
    Vista vistaAsesor(@PathVariable long cliente, @RequestParam(defaultValue = "false") boolean leer,
            Authentication auth, HttpSession sesion) {
        Persona yo = persona(auth, sesion);
        if (soporte.conversacion(cliente) == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (leer) soporte.marcarLeido(Long.toString(yo.id()), cliente);
        return vista(cliente);
    }

    @PostMapping("/api/soporte/clientes/{cliente}/mensajes")
    @ResponseBody
    Vista responder(@PathVariable long cliente, @RequestBody Envio envio, Authentication auth, HttpSession sesion) {
        Persona yo = persona(auth, sesion);
        limitar(yo);
        String texto = validar(envio);
        var actual = soporte.conversacion(cliente);
        if (actual == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (soporte.agregar(cliente, Autor.ASESOR, yo.nombre(), texto, null, null, envio.solicitud())) {
            soporte.guardar(cliente, actual.nombre(), Estado.ASESOR, yo.id(), yo.nombre());
        }
        soporte.marcarLeido(Long.toString(yo.id()), cliente);
        return vista(cliente);
    }

    /** Caso resuelto: queda en «Atendidos» (gris, con ✓) hasta que el chat se borra a las 24 horas. */
    @PostMapping("/api/soporte/clientes/{cliente}/atendido")
    @ResponseBody
    Vista atendido(@PathVariable long cliente, Authentication auth, HttpSession sesion) {
        Persona yo = persona(auth, sesion);
        var actual = soporte.conversacion(cliente);
        if (actual == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        if (actual.estado() != Estado.ATENDIDO) {
            soporte.guardar(cliente, actual.nombre(), Estado.ATENDIDO, yo.id(), yo.nombre());
            bot(cliente, "Tu consulta fue marcada como atendida. ¡Gracias por escribirnos! Si necesitas algo más, "
                    + "elige una opción.", MENU, null);
            soporte.marcarLeido(Long.toString(yo.id()), cliente);
        }
        return vista(cliente);
    }

    // ---------- Bot ----------

    // Reglas primero (al instante); lo que no entienden pasa a la IA en segundo plano (la vista muestra
    // "escribiendo…"). Sin IA, o si falla, se ofrece el menú.
    private void responderBot(Persona yo, String texto, String contexto) {
        String nombre = primerNombre(yo.nombre());
        var reglas = cerebro.porReglas(yo.id(), nombre, texto, contexto);
        if (reglas.isPresent()) {
            soporte.contarRespuestaReglas();
            publicar(yo, reglas.get());
            return;
        }
        if (!cerebro.iaDisponible() || !escribiendo.add(yo.id())) {
            publicar(yo, cerebro.noEntendi());
            return;
        }
        List<SoporteRepository.Mensaje> anteriores = soporte.mensajes(yo.id());
        hilosIA.execute(() -> {
            try {
                publicar(yo, cerebro.porIA(yo.id(), nombre, texto, anteriores, contexto).orElseGet(cerebro::noEntendi));
            } catch (RuntimeException e) {
                LOGGER.warn("Falló la respuesta de la IA para el cliente {}", yo.id(), e);
                publicar(yo, cerebro.noEntendi());
            } finally {
                escribiendo.remove(yo.id());
            }
        });
    }

    private void publicar(Persona yo, BotSoporte.Respuesta respuesta) {
        // Si mientras tanto ya lo atiende un asesor, la respuesta automática no se publica.
        var actual = soporte.conversacion(yo.id());
        if (actual == null || (actual.estado() != Estado.BOT && actual.estado() != Estado.ATENDIDO)) return;
        if (respuesta.asesor()) soporte.guardar(yo.id(), yo.nombre(), Estado.ESPERA, null, null);
        soporte.agregar(yo.id(), Autor.BOT, respuesta.ia() ? BOT_IA : BOT, respuesta.texto(), respuesta.opciones(),
                respuesta.enlace(), null);
    }

    @jakarta.annotation.PreDestroy
    void cerrarHilos() {
        hilosIA.shutdownNow();
    }

    private void bot(long cliente, String texto, List<String> opciones, Enlace enlace) {
        soporte.agregar(cliente, Autor.BOT, BOT, texto, opciones, enlace, null);
    }

    // ---------- 24 horas: respaldo al correo y borrado ----------

    @Scheduled(initialDelay = 90_000, fixedDelay = 600_000)
    void borrarVencidas() {
        for (long cliente : soporte.vencidas(Instant.now().minus(ChatController.DURACION_CHAT))) {
            try {
                List<SoporteRepository.Mensaje> lista = soporte.mensajes(cliente);
                String correo = correo(cliente);
                if (correo != null && conversado(lista)) {
                    correos.enviarRespaldoChat(correo, soporte.conversacion(cliente).nombre(), "Soporte RescateVial",
                            textoRespaldo(lista));
                }
                soporte.borrar(cliente);
            } catch (RuntimeException e) {
                // Si el correo falla, el chat se conserva y se reintenta en la próxima revisión.
                LOGGER.warn("No se pudo respaldar el chat de soporte vencido del cliente {}", cliente, e);
            }
        }
    }

    // Al cerrar sesión el cliente decide: enviar el chat a su correo, eliminarlo o cancelar.
    @GetMapping("/api/soporte/salida")
    @ResponseBody
    ChatController.Salida salida(Authentication auth, HttpSession sesion) {
        long yo = persona(auth, sesion).id();
        List<SoporteRepository.Mensaje> lista = soporte.mensajes(yo);
        boolean hay = conversado(lista);
        return new ChatController.Salida(hay ? 1 : 0, correo(yo), hay ? textoRespaldo(lista) : "");
    }

    @PostMapping("/api/soporte/salida")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void salir(@RequestBody ChatController.DestinoSalida destino, Authentication auth, HttpSession sesion) {
        Persona yo = persona(auth, sesion);
        List<SoporteRepository.Mensaje> lista = soporte.mensajes(yo.id());
        if (destino.respaldar() && conversado(lista)) {
            String correo = destino.correo() == null ? "" : destino.correo().strip();
            if (correo.length() > 254 || !CORREO_VALIDO.matcher(correo).matches()) {
                throw new ResponseStatusException(HttpStatus.UNPROCESSABLE_ENTITY);
            }
            limitar(yo);
            try {
                correos.enviarRespaldoChat(correo, yo.nombre(), "Soporte RescateVial", textoRespaldo(lista));
            } catch (RuntimeException e) {
                LOGGER.warn("No se pudo enviar el respaldo del chat de soporte del cliente {}", yo.id(), e);
                throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE);
            }
        }
        soporte.borrar(yo.id());
    }

    // Solo hay algo que respaldar si el cliente escribió (no solo el saludo del bot).
    private static boolean conversado(List<SoporteRepository.Mensaje> lista) {
        return lista.stream().anyMatch(m -> m.autor() == Autor.CLIENTE);
    }

    private static String textoRespaldo(List<SoporteRepository.Mensaje> lista) {
        StringBuilder texto = new StringBuilder();
        for (var m : lista) {
            texto.append('[').append(HORA.format(Instant.parse(m.enviado()))).append("] ")
                    .append(m.autor() == Autor.CLIENTE ? "Yo" : m.nombre()).append(": ")
                    .append(m.texto()).append('\n');
        }
        return texto.toString();
    }

    private String correo(long usuario) {
        return datos.correos(usuario).stream()
                .filter(dato -> dato.getIdEstado() != null && dato.getIdEstado() == 1L)
                .map(dato -> dato.getValor())
                .filter(valor -> valor != null && CORREO_VALIDO.matcher(valor.strip()).matches())
                .map(String::strip)
                .findFirst()
                .orElse(null);
    }

    // ---------- Apoyo ----------

    private Vista vista(long cliente) {
        var actual = soporte.conversacion(cliente);
        if (actual == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        return new Vista(actual.nombre(), actual.estado(), actual.nombreAsesor(), soporte.mensajes(cliente),
                escribiendo.contains(cliente), cerebro.proveedorIA());
    }

    private Persona persona(Authentication auth, HttpSession sesion) {
        if (sesion.getAttribute(SESION) instanceof Persona guardada && auth.getName().equals(guardada.cuenta())) {
            return guardada;
        }
        Usuario usuario = usuarios.findByUsernameAndActivoTrue(auth.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.FORBIDDEN));
        String nombre = Stream.of(usuario.getNombre(), usuario.getPrimerApellido(), usuario.getSegundoApellido())
                .filter(parte -> parte != null && !parte.isBlank())
                .collect(Collectors.joining(" "));
        Persona persona = new Persona(auth.getName(), usuario.getId(), nombre.isBlank() ? usuario.getUsername() : nombre);
        sesion.setAttribute(SESION, persona);
        return persona;
    }

    private static String primerNombre(String nombre) {
        String primero = nombre.strip().split("\\s+")[0].toLowerCase(Locale.ROOT);
        return primero.isEmpty() ? nombre : Character.toUpperCase(primero.charAt(0)) + primero.substring(1);
    }

    private static String validar(Envio envio) {
        String texto = envio.texto() == null ? "" : envio.texto().strip();
        if (texto.isEmpty() || texto.length() > 2000 || envio.solicitud() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST);
        }
        return texto;
    }

    private void limitar(Persona persona) {
        if (!envios.permitir(Long.toString(persona.id()))) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS);
        }
    }

    record Envio(String texto, UUID solicitud) {}
    record Opcion(int numero, UUID solicitud) {}
    record Vista(String cliente, Estado estado, String asesor, List<SoporteRepository.Mensaje> mensajes,
                 boolean escribiendo, String ia) {}
    record ResumenCliente(long ultimoId, int sinLeer) {}
    private record Persona(String cuenta, long id, String nombre) implements Serializable {}
}
