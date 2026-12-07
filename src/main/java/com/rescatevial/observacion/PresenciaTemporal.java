package com.rescatevial.observacion;

import jakarta.annotation.PostConstruct;
import jakarta.servlet.http.HttpSessionEvent;
import jakarta.servlet.http.HttpSessionListener;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.Set;
import java.util.TreeSet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Presencia de los usuarios de la app. Cada pestaña abierta envía un latido cada 5 s con los segundos
 * que lleva sin mouse, teclado, toques ni desplazamiento.
 * <ul>
 *   <li>Entrada: primer latido después de iniciar sesión (o de volver tras salir).</li>
 *   <li>Salida: cierre de sesión, cierre de la última pestaña o latidos que dejan de llegar
 *       (navegador cerrado de golpe o internet caído).</li>
 * </ul>
 */
@Component
@EnableScheduling
class PresenciaTemporal implements HttpSessionListener {

    private static final Logger LOGGER = LoggerFactory.getLogger(PresenciaTemporal.class);
    private static final Duration RETENCION = Duration.ofHours(24);
    /** Sin latidos durante este tiempo, la pestaña se da por cerrada. */
    static final Duration SILENCIO = Duration.ofSeconds(15);
    /** Al cerrarse una pestaña se espera este margen por si es una recarga o un cambio de página. */
    static final Duration MARGEN_CIERRE = Duration.ofSeconds(3);
    /** Después de salir, el usuario se ve traslúcido este tiempo y luego pasa a desconectados. */
    static final Duration SALIENDO = Duration.ofSeconds(30);
    /** Sin actividad durante este tiempo, el usuario pasa a ausente. */
    static final Duration AUSENCIA = Duration.ofMinutes(2);
    private static final int MAXIMO_PESTANAS = 20;

    enum Estado { CONECTADO, AUSENTE, SALIENDO, DESCONECTADO }

    private final Map<String, Registro> registros = new HashMap<>();
    private final Path archivo;
    private final EventosConexiones eventos;
    private boolean cambios;

    PresenciaTemporal(@Value("${observacion.temporal.archivo:}") String ruta, EventosConexiones eventos) {
        archivo = ruta.isBlank() ? null : Path.of(ruta);
        this.eventos = eventos;
    }

    @PostConstruct
    void cargar() {
        if (archivo == null || !Files.isRegularFile(archivo)) {
            return;
        }
        Properties datos = new Properties();
        try (var entrada = Files.newInputStream(archivo)) {
            datos.load(entrada);
            for (String cuenta : datos.stringPropertyNames()) {
                String[] campos = datos.getProperty(cuenta).split("\t", 2);
                Registro registro = new Registro();
                registro.nombre = campos[1];
                registro.visto = Instant.ofEpochMilli(Long.parseLong(campos[0]));
                registros.put(cuenta, registro);
            }
        } catch (IOException | IllegalArgumentException | IndexOutOfBoundsException e) {
            LOGGER.warn("No se pudo leer el historial temporal de presencia", e);
        }
        limpiar();
    }

    void registrar(String cuenta, String nombre, String iniciales, boolean administrador,
            String pestana, String sesion, long inactivo) {
        registrar(cuenta, nombre, iniciales, administrador, pestana, sesion, inactivo, Instant.now());
    }

    /** Latido de una pestaña: la mantiene viva y anota cuándo hubo actividad por última vez. */
    void registrar(String cuenta, String nombre, String iniciales, boolean administrador,
            String pestana, String sesion, long inactivo, Instant ahora) {
        boolean entra;
        boolean cambio;
        synchronized (this) {
            Registro registro = registros.computeIfAbsent(cuenta, clave -> new Registro());
            entra = registro.pestanas.isEmpty();
            Instant actividad = ahora.minusSeconds(Math.max(0, inactivo));
            if (entra || registro.ultimaActividad == null || actividad.isAfter(registro.ultimaActividad)) {
                registro.ultimaActividad = actividad;
            }
            registro.nombre = nombre;
            registro.iniciales = iniciales;
            registro.administrador = administrador;
            registro.visto = ahora;
            registro.salida = null;
            if (!registro.pestanas.containsKey(pestana) && registro.pestanas.size() >= MAXIMO_PESTANAS) {
                registro.pestanas.entrySet().stream()
                        .min(Map.Entry.comparingByValue(Comparator.comparing(item -> item.ultimoLatido())))
                        .ifPresent(antigua -> registro.pestanas.remove(antigua.getKey()));
            }
            registro.pestanas.put(pestana, new Pestana(sesion, ahora, null));
            cambio = actualizarEstado(registro, ahora);
            cambios = true;
        }
        if (entra) {
            eventos.publicarUsuarios(Set.of(cuenta), Set.of());
        } else if (cambio) {
            eventos.publicarUsuarios(Set.of(), Set.of());
        }
    }

    /** La pestaña se cerró o cambió de página; si no llega otro latido en unos segundos, el usuario salió. */
    synchronized void salirPestana(String cuenta, String pestana, Instant ahora) {
        Registro registro = registros.get(cuenta);
        Pestana actual = registro == null ? null : registro.pestanas.get(pestana);
        if (registro != null && actual != null) {
            registro.pestanas.put(pestana, new Pestana(actual.sesion(), actual.ultimoLatido(), ahora.plus(MARGEN_CIERRE)));
        }
    }

    /** Se cerró la sesión (botón de salir o expiración): sus pestañas se quitan de inmediato. */
    void cerrarSesion(String sesion, Instant ahora) {
        Set<String> salidas = new TreeSet<>();
        synchronized (this) {
            registros.forEach((cuenta, registro) -> {
                if (registro.pestanas.isEmpty()) return;
                registro.pestanas.values().removeIf(pestana -> pestana.sesion().equals(sesion));
                if (registro.pestanas.isEmpty()) {
                    registro.salida = ahora;
                    actualizarEstado(registro, ahora);
                    salidas.add(cuenta);
                }
            });
        }
        if (!salidas.isEmpty()) {
            eventos.publicarUsuarios(Set.of(), salidas);
        }
    }

    @Override
    public void sessionDestroyed(HttpSessionEvent evento) {
        cerrarSesion(evento.getSession().getId(), Instant.now());
    }

    @Scheduled(fixedRate = 1_000)
    void revisar() {
        revisar(Instant.now());
    }

    /** Detecta las pestañas que dejaron de latir y los cambios de estado (ausente, desconectado). */
    void revisar(Instant ahora) {
        Set<String> salidas = new TreeSet<>();
        boolean cambio = false;
        synchronized (this) {
            for (var entrada : registros.entrySet()) {
                Registro registro = entrada.getValue();
                if (!registro.pestanas.isEmpty()) {
                    registro.pestanas.values().removeIf(pestana -> !pestana.ultimoLatido().plus(SILENCIO).isAfter(ahora)
                            || (pestana.cierre() != null && !pestana.cierre().isAfter(ahora)));
                    if (registro.pestanas.isEmpty()) {
                        registro.salida = ahora;
                        salidas.add(entrada.getKey());
                    }
                }
                cambio |= actualizarEstado(registro, ahora);
            }
        }
        if (!salidas.isEmpty() || cambio) {
            eventos.publicarUsuarios(Set.of(), salidas);
        }
    }

    List<Persona> consultar() {
        return consultar(Instant.now());
    }

    synchronized List<Persona> consultar(Instant ahora) {
        Instant expiracion = ahora.minus(RETENCION);
        return registros.entrySet().stream()
                .filter(entrada -> entrada.getValue().visto.isAfter(expiracion))
                .map(entrada -> {
                    Registro registro = entrada.getValue();
                    Estado estado = estado(registro, ahora);
                    return new Persona(entrada.getKey(), registro.nombre, registro.iniciales,
                            estado != Estado.DESCONECTADO, estado);
                })
                .sorted(Comparator.comparing((Persona item) -> item.conectado()).reversed()
                        .thenComparing(item -> item.nombre(), String.CASE_INSENSITIVE_ORDER)
                        .thenComparing(item -> item.cuenta()))
                .toList();
    }

    List<Administrador> administradoresConectados() {
        return administradoresConectados(Instant.now());
    }

    synchronized List<Administrador> administradoresConectados(Instant ahora) {
        return registros.values().stream()
                .filter(registro -> registro.administrador && estado(registro, ahora) != Estado.DESCONECTADO)
                .sorted(Comparator.comparing((Registro registro) -> registro.nombre, String.CASE_INSENSITIVE_ORDER))
                .map(registro -> new Administrador(registro.iniciales, estado(registro, ahora)))
                .toList();
    }

    private static Estado estado(Registro registro, Instant ahora) {
        if (!registro.pestanas.isEmpty()) {
            return Duration.between(registro.ultimaActividad, ahora).compareTo(AUSENCIA) >= 0
                    ? Estado.AUSENTE : Estado.CONECTADO;
        }
        if (registro.salida != null && ahora.isBefore(registro.salida.plus(SALIENDO))) {
            return Estado.SALIENDO;
        }
        return Estado.DESCONECTADO;
    }

    private static boolean actualizarEstado(Registro registro, Instant ahora) {
        Estado nuevo = estado(registro, ahora);
        if (nuevo == registro.estado) {
            return false;
        }
        registro.estado = nuevo;
        return true;
    }

    @Scheduled(fixedDelay = 60_000)
    synchronized void limpiar() {
        Instant limite = Instant.now().minus(RETENCION);
        cambios |= registros.values().removeIf(registro -> registro.pestanas.isEmpty() && !registro.visto.isAfter(limite));
        if (!cambios || archivo == null) {
            return;
        }
        Properties datos = new Properties();
        registros.forEach((cuenta, registro) ->
                datos.setProperty(cuenta, registro.visto.toEpochMilli() + "\t" + registro.nombre));
        Path temporal = archivo.resolveSibling(archivo.getFileName() + ".tmp");
        try {
            try (var salida = Files.newOutputStream(temporal)) {
                datos.store(salida, null);
            }
            Files.move(temporal, archivo, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            cambios = false;
        } catch (IOException e) {
            LOGGER.warn("No se pudo guardar el historial temporal de presencia", e);
        }
    }

    @jakarta.annotation.PreDestroy
    void guardarAlCerrar() {
        limpiar();
    }

    private static final class Registro {
        private String nombre = "";
        private String iniciales = "";
        private boolean administrador;
        /** Último latido; sirve para conservar el historial de desconectados por 24 h. */
        private Instant visto;
        /** Último mouse, tecla, toque o desplazamiento informado por el navegador. */
        private Instant ultimaActividad;
        /** Momento en que se detectó que salió; empieza el contador de 30 s. */
        private Instant salida;
        private Estado estado = Estado.DESCONECTADO;
        private final Map<String, Pestana> pestanas = new HashMap<>();
    }

    /** cierre: momento en que se quita si no vuelve a latir (null mientras siga abierta). */
    private record Pestana(String sesion, Instant ultimoLatido, Instant cierre) {}

    record Persona(String cuenta, String nombre, String iniciales, boolean conectado, Estado estado) {}
    record Administrador(String iniciales, Estado estado) {}
}
