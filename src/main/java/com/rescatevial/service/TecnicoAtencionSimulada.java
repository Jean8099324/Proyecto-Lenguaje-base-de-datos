package com.rescatevial.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Map;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * ACCIÓN SIMULADA: guarda las acciones del técnico en la memoria de la aplicación, sin escribir en Oracle.
 * Se pierde al reiniciar la aplicación. El SQL real está en SCRIPTS SQL/IA.
 * Reemplazar por TecnicoAtencionRepository cuando FIDE_REGISTRAR_SALIDA_UNIDAD_SP exista en Oracle.
 */
@Service
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "true", matchIfMissing = true)
public class TecnicoAtencionSimulada implements TecnicoAtencion {
    private static final ZoneId COSTA_RICA = ZoneId.of("America/Costa_Rica");
    private static final long ESTADO_ASIGNADO = 4L;

    private final IncidenteService incidentes;
    /* ACCIÓN SIMULADA: tarifa de la unidad técnica (tipo 3) copiada de Oracle; la real la da FIDE_OBTENER_TARIFA_POR_TIPO_UNIDAD_SP. */
    private static final long KM_INCLUIDOS = 10;
    private static final long PRECIO_KILOMETRO = 600;

    private final AsignacionTecnico asignaciones;
    private final DespachoService despacho;
    private final HistorialIncidente historial;
    private final Map<Long, SalidaUnidad> salidas = new ConcurrentHashMap<>();
    private final Map<Long, LlegadaUnidad> llegadas = new ConcurrentHashMap<>();
    private final Map<Long, InspeccionFinalizada> finalizadas = new ConcurrentHashMap<>();
    private final TallerService talleres;
    private final ServicioGrua servicioGrua;

    public TecnicoAtencionSimulada(IncidenteService incidentes, AsignacionTecnico asignaciones,
            DespachoService despacho, HistorialIncidente historial, TallerService talleres,
            ServicioGrua servicioGrua) {
        this.talleres = talleres;
        this.servicioGrua = servicioGrua;
        this.incidentes = incidentes;
        this.asignaciones = asignaciones;
        this.despacho = despacho;
        this.historial = historial;
    }

    /*
     * ACCIÓN SIMULADA: equivale a FIDE_REGISTRAR_SALIDA_UNIDAD_SP (incidente 4 → 5, unidad 9 → 11,
     * crea el viaje en el historial de la unidad). El bloqueo por orden de atención lo aplica el controlador.
     */
    @Override
    public synchronized void registrarSalida(Long incidente, Long responsable, Long unidad, Long kilometrajeInicial) {
        var unidadLibre = unidad == null || unidadesEnUso().contains(unidad) ? java.util.Optional.<com.rescatevial.domain.UnidadDisponibleDespacho>empty()
                : despacho.unidadesDisponibles().stream().filter(u -> unidad.equals(u.getId())).findFirst();
        if (unidadLibre.isEmpty()) {
            throw new IllegalArgumentException("La unidad seleccionada no está disponible.");
        }
        if (kilometrajeInicial == null || kilometrajeInicial < 0) {
            throw new IllegalArgumentException("El kilometraje inicial debe ser mayor o igual a cero.");
        }
        Long estado = incidentes.buscar(incidente)
                .orElseThrow(() -> new IllegalArgumentException("El incidente no existe."))
                .getIdEstado();
        // Un incidente asignado en memoria sigue en REPORTADO (3) en Oracle.
        boolean asignadoEnMemoria = asignaciones.asignacion(incidente)
                .filter(a -> a.tecnico().equals(responsable)).isPresent();
        boolean asignado = Long.valueOf(ESTADO_ASIGNADO).equals(estado) || (asignadoEnMemoria && Long.valueOf(3L).equals(estado));
        if (!asignado || salidas.containsKey(incidente)) {
            throw new IllegalArgumentException("No hay una asignación pendiente de salida para este responsable.");
        }
        LocalDateTime ahora = LocalDateTime.now(COSTA_RICA);
        salidas.put(incidente, new SalidaUnidad(responsable, unidad, kilometrajeInicial, ahora.toLocalDate(),
                ahora.format(DateTimeFormatter.ofPattern("HH:mm:ss")), true));
        asignaciones.marcarInicio(incidente);
        historial.registrar(incidente, "INICIADO", "Salió con " + unidadLibre.get().getEtiqueta()
                + ", odómetro " + kilometrajeInicial + " km.");
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_REGISTRAR_LLEGADA_UNIDAD_SP (incidente 5 → 6, cargo de km adicional pendiente). */
    @Override
    public synchronized void registrarLlegada(Long incidente, Long responsable, Long kilometrajeFinal) {
        SalidaUnidad salida = salidas.get(incidente);
        if (salida == null || !salida.responsable().equals(responsable) || llegadas.containsKey(incidente)) {
            throw new IllegalArgumentException("No hay una salida pendiente de llegada para este responsable.");
        }
        if (kilometrajeFinal == null || kilometrajeFinal < salida.kilometrajeInicial()) {
            throw new IllegalArgumentException(
                    "El kilometraje final debe ser mayor o igual al inicial (" + salida.kilometrajeInicial() + ").");
        }
        long recorridos = kilometrajeFinal - salida.kilometrajeInicial();
        long adicionales = Math.max(0, recorridos - KM_INCLUIDOS);
        LocalDateTime ahora = LocalDateTime.now(COSTA_RICA);
        llegadas.put(incidente, new LlegadaUnidad(kilometrajeFinal, recorridos, adicionales,
                adicionales * PRECIO_KILOMETRO, ahora.toLocalDate(),
                ahora.format(DateTimeFormatter.ofPattern("HH:mm:ss")), true));
        historial.registrar(incidente, "LLEGADA", "Llegó al sitio, odómetro " + kilometrajeFinal + " km ("
                + recorridos + " km recorridos" + (adicionales > 0 ? ", " + adicionales + " adicionales" : "") + ").");
    }

    @Override
    public Optional<LlegadaUnidad> llegada(Long incidente) {
        return Optional.ofNullable(llegadas.get(incidente));
    }

    @Override
    public Optional<SalidaUnidad> salida(Long incidente) {
        return Optional.ofNullable(salidas.get(incidente));
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_OBTENER_ULTIMA_UNIDAD_INSPECTOR_FN. */
    @Override
    public Optional<Long> ultimaUnidad(Long responsable) {
        return salidas.values().stream()
                .filter(s -> s.responsable().equals(responsable))
                .max(java.util.Comparator.comparing(SalidaUnidad::fecha).thenComparing(SalidaUnidad::hora))
                .map(SalidaUnidad::unidad);
    }

    /*
     * ACCIÓN SIMULADA: unidades técnicas EN SERVICIO (11) hasta finalizar la inspección
     * y grúas en servicio. En Oracle lo da el estado de la unidad.
     */
    @Override
    public Set<Long> unidadesEnUso() {
        Set<Long> enUso = salidas.entrySet().stream()
                .filter(e -> !finalizadas.containsKey(e.getKey()))
                .map(e -> e.getValue().unidad())
                .collect(Collectors.toSet());
        enUso.addAll(servicioGrua.gruasEnUso());
        return enUso;
    }

    /*
     * ACCIÓN SIMULADA: equivale a FIDE_FINALIZAR_INSPECCION_SP.
     * Incidente 6 → 13 y luego: A/B se queda en 13 (facturación), C → 17, D se queda en 13 en la bolsa de grúa
     * hasta que un operador disponible lo toma (→ 14). Unidad técnica 11 → 9 con hora de regreso.
     */
    @Override
    public synchronized void finalizar(Long incidente, Long responsable, Finalizacion datos) {
        SalidaUnidad salida = salidas.get(incidente);
        if (salida == null || !salida.responsable().equals(responsable)
                || !llegadas.containsKey(incidente) || finalizadas.containsKey(incidente)) {
            throw new IllegalArgumentException("No hay una inspección en el sitio pendiente de finalizar para este responsable.");
        }
        String hallazgos = datos.hallazgos() == null ? "" : datos.hallazgos().trim();
        if (hallazgos.isEmpty() || hallazgos.length() > 2000) {
            throw new IllegalArgumentException("Escribe los hallazgos (máximo 2000 caracteres).");
        }
        String resultado = datos.resultado();
        if (resultado == null || !Set.of("A", "B", "C", "D").contains(resultado)) {
            throw new IllegalArgumentException("Selecciona el resultado de la inspección.");
        }
        boolean llevaTaller = Set.of("C", "D").contains(resultado);
        Long taller = llevaTaller ? datos.taller() : null;
        if (llevaTaller && (taller == null || talleres.disponibles(null).stream().noneMatch(t -> taller.equals(t.getId())))) {
            throw new IllegalArgumentException("Selecciona un taller activo.");
        }
        LocalDateTime ahora = LocalDateTime.now(COSTA_RICA);
        var finalizada = new InspeccionFinalizada(incidente, hallazgos, resultado, taller, ahora.toLocalDate(),
                ahora.format(DateTimeFormatter.ofPattern("HH:mm:ss")), true);
        finalizadas.put(incidente, finalizada);
        asignaciones.marcarFin(incidente);
        historial.registrar(incidente, "FINALIZADO", "Resultado " + finalizada.etiquetaResultado()
                + (taller == null ? "" : ". Taller: " + nombreTaller(taller)) + ". Hallazgos: " + hallazgos);
        if ("D".equals(resultado)) {
            servicioGrua.solicitar(incidente, taller);
        }
    }

    @Override
    public Optional<InspeccionFinalizada> finalizacion(Long incidente) {
        return Optional.ofNullable(finalizadas.get(incidente));
    }

    private String nombreTaller(Long taller) {
        return talleres.buscar(taller).map(t -> t.getNombreTaller()).orElse("#" + taller);
    }

}
