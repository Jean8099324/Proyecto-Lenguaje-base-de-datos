package com.rescatevial.service;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * ACCIÓN SIMULADA: guarda la asignación incidente → técnico en la memoria de la aplicación, sin escribir en Oracle.
 * Equivale a FIDE_ASIGNAR_INSPECTOR_SP (SCRIPTS SQL/IA). Se pierde al reiniciar la aplicación.
 */
@Service
@ConditionalOnProperty(name = "rescatevial.inspecciones.real", havingValue = "false", matchIfMissing = true)
public class AsignacionTecnicoSimulada implements AsignacionTecnico {
    private static final ZoneId COSTA_RICA = ZoneId.of("America/Costa_Rica");
    private static final long ESTADO_REPORTADO = 3L;

    private final IncidenteService incidentes;
    private final HistorialIncidente historial;
    private final UsuarioService usuarios;
    private final Map<Long, Asignacion> asignaciones = new ConcurrentHashMap<>();
    /* Equivale a ID_INSPECCION_SEQ. */
    private final java.util.concurrent.atomic.AtomicLong consecutivo = new java.util.concurrent.atomic.AtomicLong();

    public AsignacionTecnicoSimulada(IncidenteService incidentes, HistorialIncidente historial, UsuarioService usuarios) {
        this.incidentes = incidentes;
        this.historial = historial;
        this.usuarios = usuarios;
    }

    private String nombreTecnico(Long tecnico) {
        return usuarios.getUsuarioPorId(tecnico)
                .map(u -> (u.getNombre() + " " + (u.getPrimerApellido() == null ? "" : u.getPrimerApellido())).trim())
                .orElse("técnico #" + tecnico);
    }

    @Override
    public synchronized void asignar(Long incidente, Long tecnico, Long taller, String observaciones, String asignadoPor) {
        if (incidente == null || tecnico == null) {
            throw new IllegalArgumentException("Seleccione un incidente y un técnico válidos.");
        }
        Long estado = incidentes.buscar(incidente)
                .orElseThrow(() -> new IllegalArgumentException("El incidente no existe."))
                .getIdEstado();
        if (!Long.valueOf(ESTADO_REPORTADO).equals(estado) || asignaciones.containsKey(incidente)) {
            throw new IllegalArgumentException("El incidente ya no está pendiente de asignación.");
        }
        String texto = observaciones == null || observaciones.isBlank() ? null : observaciones.trim();
        asignaciones.put(incidente, new Asignacion(consecutivo.incrementAndGet(), incidente, tecnico, taller,
                LocalDateTime.now(COSTA_RICA), null, null, texto, asignadoPor, true));
        historial.registrar(incidente, "ASIGNADO", "Asignado a " + nombreTecnico(tecnico)
                + (texto == null ? "." : ". Indicaciones: " + texto));
    }

    @Override
    public Optional<Asignacion> asignacion(Long incidente) {
        return Optional.ofNullable(asignaciones.get(incidente));
    }

    @Override
    public List<Asignacion> asignacionesDe(Long tecnico) {
        return asignaciones.values().stream()
                .filter(a -> a.tecnico().equals(tecnico))
                .sorted(Comparator.comparing((Asignacion item) -> item.fechaAsignacion()).thenComparingLong(item -> item.numero()))
                .toList();
    }

    /* ACCIÓN SIMULADA: en Oracle lo hace FIDE_REGISTRAR_SALIDA_UNIDAD_SP (FECHA_INICIO). */
    @Override
    public synchronized void marcarInicio(Long incidente) {
        asignaciones.computeIfPresent(incidente, (id, a) -> new Asignacion(a.numero(), a.incidente(), a.tecnico(), a.taller(),
                a.fechaAsignacion(), LocalDateTime.now(COSTA_RICA), null, a.observaciones(),
                a.asignadoPor(), a.simulada()));
    }

    /* ACCIÓN SIMULADA: en Oracle lo hace FIDE_FINALIZAR_INSPECCION_SP (FECHA_FIN). */
    @Override
    public synchronized void marcarFin(Long incidente) {
        asignaciones.computeIfPresent(incidente, (id, a) -> new Asignacion(a.numero(), a.incidente(), a.tecnico(), a.taller(),
                a.fechaAsignacion(), a.fechaInicio(), LocalDateTime.now(COSTA_RICA), a.observaciones(),
                a.asignadoPor(), a.simulada()));
    }
}
