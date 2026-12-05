package com.rescatevial.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

/**
 * ACCIÓN SIMULADA: guarda el historial de eventos en la memoria de la aplicación, sin escribir en Oracle.
 * Equivale a FIDE_EVENTOS_INCIDENTES_TB + FIDE_REGISTRAR_EVENTO_INCIDENTE_SP (SCRIPTS SQL/IA).
 * El usuario sale de la sesión, como haría CLIENT_IDENTIFIER en Oracle. Se pierde al reiniciar la aplicación.
 */
@Service
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "true", matchIfMissing = true)
public class HistorialIncidenteSimulado implements HistorialIncidente {
    private static final ZoneId COSTA_RICA = ZoneId.of("America/Costa_Rica");

    private final Map<Long, List<Evento>> eventos = new ConcurrentHashMap<>();

    @Override
    public void registrar(Long incidente, String tipo, String detalle) {
        var sesion = SecurityContextHolder.getContext().getAuthentication();
        String usuario = sesion == null ? "sistema" : sesion.getName();
        eventos.computeIfAbsent(incidente, id -> java.util.Collections.synchronizedList(new ArrayList<>()))
                .add(new Evento(LocalDateTime.now(COSTA_RICA), tipo, detalle, usuario, true));
    }

    @Override
    public List<Evento> eventos(Long incidente) {
        List<Evento> lista = eventos.getOrDefault(incidente, List.of());
        synchronized (lista) {
            return new ArrayList<>(lista).reversed();
        }
    }
}
