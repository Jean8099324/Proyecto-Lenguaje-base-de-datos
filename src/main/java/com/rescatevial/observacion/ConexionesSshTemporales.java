package com.rescatevial.observacion;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.scheduling.annotation.Scheduled;

@Component
public class ConexionesSshTemporales {

    private static final Logger LOGGER = LoggerFactory.getLogger(ConexionesSshTemporales.class);

    private static final Path INSTANTANEA = Path.of("/run/rescatevial-ssh-observacion/activas");
    private static final Duration MAXIMA_ANTIGUEDAD = Duration.ofSeconds(15);

    private final Map<String, Instant> ultimaDeteccion = new HashMap<>();
    private Set<String> activas = Set.of();
    private boolean disponible;

    private final EventosConexiones eventos;

    ConexionesSshTemporales(EventosConexiones eventos) {
        this.eventos = eventos;
    }

    // Revisión de respaldo: el aviso normal llega al instante por vigilarArchivo().
    @Scheduled(fixedDelay = 5_000)
    void muestrear() {
        Cambio cambio = actualizar(leerConexiones(), Instant.now());
        if (cambio != null) {
            eventos.publicar(cambio.entradas(), cambio.salidas());
        }
    }

    /** Devuelve las IP que acaban de entrar y de salir si la lista de activas cambió; null si no cambió. */
    synchronized Cambio actualizar(Optional<List<String>> muestra, Instant ahora) {
        Set<String> anteriores = activas;
        disponible = muestra.isPresent();
        activas = muestra.map(Set::copyOf).orElseGet(Set::of);
        activas.forEach(direccion -> ultimaDeteccion.put(direccion, ahora));
        // El contador de 30 s y 1 min empieza en el instante en que la conexión deja de estar activa.
        if (disponible) {
            anteriores.stream().filter(direccion -> !activas.contains(direccion))
                    .forEach(direccion -> ultimaDeteccion.put(direccion, ahora));
        }
        ultimaDeteccion.values().removeIf(ultima -> VigenciaActividad.desdeSsh(ultima, ahora) == VigenciaActividad.VENCIDA);
        if (activas.equals(anteriores)) {
            return null;
        }
        Set<String> entradas = new HashSet<>(activas);
        entradas.removeAll(anteriores);
        Set<String> salidas = new HashSet<>(anteriores);
        salidas.removeAll(activas);
        return new Cambio(entradas, salidas);
    }

    // SSH actualiza el archivo en el instante en que alguien inicia sesión; aquí se lee apenas cambia.
    @EventListener(ApplicationReadyEvent.class)
    void vigilarArchivo() {
        Path directorio = INSTANTANEA.getParent();
        if (!Files.isDirectory(directorio)) {
            LOGGER.info("No existe {}; las conexiones SSH se revisan cada 5 s", directorio);
            return;
        }
        Thread hilo = new Thread(() -> {
            try (WatchService vigilante = directorio.getFileSystem().newWatchService()) {
                directorio.register(vigilante, StandardWatchEventKinds.ENTRY_CREATE, StandardWatchEventKinds.ENTRY_MODIFY);
                while (true) {
                    WatchKey clave = vigilante.take();
                    boolean cambio = clave.pollEvents().stream()
                            .anyMatch(evento -> INSTANTANEA.getFileName().equals(evento.context()));
                    if (cambio) {
                        muestrear();
                    }
                    if (!clave.reset()) {
                        LOGGER.warn("Se dejó de vigilar {}; las conexiones SSH se revisan cada 5 s", directorio);
                        return;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("No se pudo vigilar {}; las conexiones SSH se revisan cada 5 s", directorio, e);
            }
        }, "vigilante-conexiones-ssh");
        hilo.setDaemon(true);
        hilo.start();
    }

    Estado consultar() {
        return consultar(Instant.now());
    }

    synchronized Estado consultar(Instant ahora) {
        var conexiones = ultimaDeteccion.entrySet().stream()
                .filter(entrada -> VigenciaActividad.desdeSsh(entrada.getValue(), ahora) != VigenciaActividad.VENCIDA)
                .map(entrada -> {
                    String direccion = entrada.getKey();
                    boolean activa = activas.contains(direccion);
                    boolean atenuada = !activa && VigenciaActividad.desdeSsh(entrada.getValue(), ahora) == VigenciaActividad.ATENUADA;
                    String origen = "159.54.145.117".equals(direccion) ? "Origen de antonio-instancia1" : null;
                    return new ConexionVisible(direccion, origen, activa, atenuada);
                })
                .sorted(Comparator.comparing(ConexionVisible::activa).reversed()
                        .thenComparing(ConexionVisible::atenuada)
                        .thenComparing(ConexionVisible::direccion))
                .toList();
        return new Estado(disponible, conexiones);
    }

    private Optional<List<String>> leerConexiones() {
        try {
            Instant actualizada = Files.getLastModifiedTime(INSTANTANEA).toInstant();
            if (actualizada.isBefore(Instant.now().minus(MAXIMA_ANTIGUEDAD))) {
                return Optional.empty();
            }
            return Optional.of(Files.readAllLines(INSTANTANEA));
        } catch (IOException e) {
            LOGGER.debug("No se pudo leer la lista de IP autenticadas por SSH", e);
            return Optional.empty();
        }
    }

    record Cambio(Set<String> entradas, Set<String> salidas) {}
    record ConexionVisible(String direccion, String origen, boolean activa, boolean atenuada) {}
    record Estado(boolean disponible, List<ConexionVisible> conexiones) {}
}
