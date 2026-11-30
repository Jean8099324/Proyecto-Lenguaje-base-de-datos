package com.rescatevial.service;

import java.time.Clock;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limita cuántas veces se permite una acción por clave (por ejemplo, un correo) dentro
 * de una ventana de tiempo. Vive en memoria: basta para una sola instancia del servidor.
 */
public class LimiteSolicitudes {
    private final int maximo;
    private final long ventanaMillis;
    private final Clock reloj;
    private final Map<String, Deque<Long>> registros = new ConcurrentHashMap<>();

    public LimiteSolicitudes(int maximo, Duration ventana) {
        this(maximo, ventana, Clock.systemUTC());
    }

    LimiteSolicitudes(int maximo, Duration ventana, Clock reloj) {
        this.maximo = maximo;
        this.ventanaMillis = ventana.toMillis();
        this.reloj = reloj;
    }

    /** Registra el intento y devuelve {@code true} si todavía está dentro del límite. */
    public boolean permitir(String clave) {
        long ahora = reloj.millis();
        boolean[] permitido = {false};
        registros.compute(clave, (k, intentos) -> {
            Deque<Long> lista = intentos == null ? new ArrayDeque<>() : intentos;
            while (!lista.isEmpty() && ahora - lista.peekFirst() >= ventanaMillis) lista.pollFirst();
            if (lista.size() < maximo) {
                lista.addLast(ahora);
                permitido[0] = true;
            }
            return lista;
        });
        // Evita que el mapa crezca sin límite con claves antiguas.
        if (registros.size() > 10_000) {
            registros.entrySet().removeIf(e -> e.getValue().isEmpty()
                    || ahora - e.getValue().peekLast() >= ventanaMillis);
        }
        return permitido[0];
    }
}
