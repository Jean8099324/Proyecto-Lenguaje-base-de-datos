package com.rescatevial.observacion;

import java.io.IOException;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Supplier;
import org.springframework.context.event.ContextClosedEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/** Avisa al instante a las páginas abiertas de los administradores cuando cambia la presencia de los usuarios. */
@Component
class EventosConexiones {

    private static final long DURACION = Duration.ofMinutes(30).toMillis();

    private final List<SseEmitter> suscritos = new CopyOnWriteArrayList<>();

    /** Libera las peticiones de eventos antes de que Tomcat espere su cierre. */
    @EventListener(ContextClosedEvent.class)
    void cerrarConexiones() {
        for (SseEmitter emisor : suscritos) {
            emisor.complete();
        }
        suscritos.clear();
    }

    SseEmitter suscribir() {
        SseEmitter emisor = new SseEmitter(DURACION);
        suscritos.add(emisor);
        Runnable quitar = () -> suscritos.remove(emisor);
        emisor.onCompletion(quitar);
        emisor.onTimeout(quitar);
        emisor.onError(error -> quitar.run());
        enviar(emisor, () -> SseEmitter.event().comment("conectado"));
        return emisor;
    }

    /** Usuarios de la app que iniciaron o cerraron sesión; con ambas listas vacías, solo cambió algún estado. */
    void publicarUsuarios(Set<String> entradas, Set<String> salidas) {
        difundir("usuarios", entradas, salidas);
    }

    @org.springframework.transaction.event.TransactionalEventListener(fallbackExecution = true)
    void servicioActualizado(ServicioActualizado evento) {
        for (SseEmitter emisor : suscritos) {
            enviar(emisor, () -> SseEmitter.event().name("servicios").data(Map.of("actualizar", true)));
        }
    }

    private void difundir(String nombre, Set<String> entradas, Set<String> salidas) {
        Map<String, List<String>> datos = Map.of("entradas", List.copyOf(entradas), "salidas", List.copyOf(salidas));
        for (SseEmitter emisor : suscritos) {
            enviar(emisor, () -> SseEmitter.event().name(nombre).data(datos));
        }
    }

    // nginx cierra las conexiones sin datos a los 120 s; una señal periódica las mantiene abiertas.
    @Scheduled(fixedRate = 25_000)
    void mantenerAbiertas() {
        for (SseEmitter emisor : suscritos) {
            enviar(emisor, () -> SseEmitter.event().comment("sigo"));
        }
    }

    private void enviar(SseEmitter emisor, Supplier<SseEmitter.SseEventBuilder> evento) {
        try {
            emisor.send(evento.get());
        } catch (IOException | IllegalStateException error) {
            suscritos.remove(emisor);
        }
    }
}
