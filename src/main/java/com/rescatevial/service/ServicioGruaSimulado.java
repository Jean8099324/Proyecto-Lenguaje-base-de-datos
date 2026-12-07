package com.rescatevial.service;

import com.rescatevial.domain.UnidadDisponibleDespacho;
import com.rescatevial.domain.Usuario;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * ACCIÓN SIMULADA: turnos y servicios de grúa en la memoria de la aplicación, sin escribir en Oracle.
 * Se pierde al reiniciar la aplicación. Se usa solo con rescatevial.grua.real=false;
 * la versión real es ServicioGruaRepository (FIDE_SERVICIOS_GRUAS_TB y sus procedimientos).
 */
@Service
@ConditionalOnProperty(name = "rescatevial.grua.real", havingValue = "false", matchIfMissing = true)
public class ServicioGruaSimulado implements ServicioGrua {
    private static final ZoneId COSTA_RICA = ZoneId.of("America/Costa_Rica");
    /* ACCIÓN SIMULADA: tarifa de grúa copiada de Oracle; la real la da FIDE_OBTENER_TARIFA_POR_TIPO_UNIDAD_SP. */
    private static final long KM_INCLUIDOS = 10;
    private static final long PRECIO_KILOMETRO = 800;

    private final DespachoService despacho;
    private final HistorialIncidente historial;
    private final UsuarioService usuarios;
    private final PersonalTaller personalTaller;
    private final Map<Long, Servicio> servicios = new ConcurrentHashMap<>();
    private final Map<Long, Turno> turnos = new ConcurrentHashMap<>();
    /* Equivale a ID_SERVICIO_GRUA_SEQ: desempata solicitudes del mismo instante. */
    private final AtomicLong consecutivo = new AtomicLong();

    public ServicioGruaSimulado(DespachoService despacho, HistorialIncidente historial, UsuarioService usuarios,
            PersonalTaller personalTaller) {
        this.personalTaller = personalTaller;
        this.despacho = despacho;
        this.historial = historial;
        this.usuarios = usuarios;
    }

    /* ACCIÓN SIMULADA: en Oracle lo hace FIDE_FINALIZAR_INSPECCION_SP al insertar el servicio sin operador. */
    @Override
    public synchronized void solicitar(Long incidente, Long taller) {
        if (servicios.containsKey(incidente)) {
            throw new IllegalArgumentException("El incidente ya tiene un servicio de grúa.");
        }
        if (taller == null) {
            throw new IllegalArgumentException("Selecciona el taller de destino para la grúa.");
        }
        servicios.put(incidente, new Servicio(consecutivo.incrementAndGet(), incidente, taller, ahora(), null, null, null, null,
                null, null, null, null, null, null, null, 0, 0, 0, true));
        historial.registrar(incidente, "SOLICITUD_GRUA",
                "Requiere grúa: el caso queda en la bolsa del taller para el primer operador disponible.");
    }

    @Override
    public List<Servicio> porTomar() {
        return servicios.values().stream()
                .filter(item -> item.porTomar())
                .sorted(Comparator.comparing((Servicio item) -> item.solicitud()).thenComparingLong(item -> item.numero()))
                .toList();
    }

    @Override
    public Optional<Servicio> servicio(Long incidente) {
        return Optional.ofNullable(servicios.get(incidente));
    }

    @Override
    public Optional<Servicio> enCurso(Long operador) {
        return servicios.values().stream()
                .filter(s -> operador.equals(s.operador()) && s.enCurso())
                .findFirst();
    }

    @Override
    public List<Servicio> entregadosDe(Long operador) {
        return servicios.values().stream()
                .filter(s -> operador.equals(s.operador()) && s.entrega() != null)
                .sorted(Comparator.comparing((Servicio item) -> item.entrega()).reversed())
                .toList();
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_MARCAR_ENTRADA_OPERADOR_SP. */
    @Override
    public synchronized void marcarEntrada(Long operador, Long grua) {
        if (turno(operador).isPresent()) {
            throw new IllegalArgumentException("Ya marcaste entrada hoy.");
        }
        Usuario usuario = usuarios.operadoresGruaActivos().stream()
                .filter(u -> u.getId().equals(operador))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Solo un operador de grúa activo puede marcar entrada."));
        Long taller = personalTaller.tallerDeUsuario(operador)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Tu usuario no tiene taller asignado. Pide al administrador que lo asigne en Personal."));
        UnidadDisponibleDespacho libre = despacho.unidadesDisponibles().stream()
                .filter(u -> u.getId().equals(grua) && !gruasEnUso().contains(grua)
                        && personalTaller.unidadEnTaller(grua, taller)
                        && u.getTipo() != null && u.getTipo().toUpperCase().contains("GRUA"))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Selecciona una grúa disponible de tu taller."));
        turnos.put(operador, new Turno(operador, usuario.getNombre() + " " + usuario.getPrimerApellido(), taller,
                grua, libre.getEtiqueta(), ahora(), true));
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_MARCAR_SALIDA_OPERADOR_SP. */
    @Override
    public synchronized void marcarSalida(Long operador) {
        if (turno(operador).isEmpty()) {
            throw new IllegalArgumentException("No tienes un turno abierto.");
        }
        if (enCurso(operador).isPresent()) {
            throw new IllegalArgumentException("Entrega primero el servicio en curso.");
        }
        turnos.remove(operador);
    }

    /* El turno vale solo para el día en que se marcó la entrada. */
    @Override
    public Optional<Turno> turno(Long operador) {
        return Optional.ofNullable(turnos.get(operador)).filter(ServicioGruaSimulado::deHoy);
    }

    @Override
    public List<Turno> turnos() {
        return turnos.values().stream()
                .filter(ServicioGruaSimulado::deHoy)
                .sorted(Comparator.comparing(item -> item.entrada()))
                .toList();
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_TOMAR_SERVICIO_GRUA_SP. */
    @Override
    public synchronized void tomar(Long incidente, Long operador, Long grua) {
        Turno turno = turno(operador)
                .orElseThrow(() -> new IllegalArgumentException("Marca entrada con tu grúa antes de tomar un servicio."));
        if (enCurso(operador).isPresent()) {
            throw new IllegalArgumentException("Entrega primero el servicio en curso.");
        }
        List<Servicio> bolsa = porTomar(turno.taller());
        if (bolsa.isEmpty() || !bolsa.get(0).incidente().equals(incidente)) {
            throw new IllegalArgumentException(bolsa.isEmpty() ? "No hay servicios por tomar en tu taller."
                    : "Toma primero el servicio #" + String.format("%06d", bolsa.get(0).incidente())
                            + ", que va de primero en la bolsa.");
        }
        Servicio s = servicios.get(incidente);
        servicios.put(incidente, new Servicio(s.numero(), incidente, s.taller(), s.solicitud(), operador, turno.operadorNombre(),
                turno.grua(), turno.gruaEtiqueta(), ahora(), null, null, null, null, null, null, 0, 0, 0, true));
        historial.registrar(incidente, "OPERADOR_ASIGNADO",
                turno.operadorNombre() + " tomó el servicio con la grúa " + turno.gruaEtiqueta() + ".");
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_REGISTRAR_SALIDA_GRUA_SP. */
    @Override
    public synchronized void salir(Long incidente, Long operador, Long kilometrajeInicial) {
        Servicio s = propio(incidente, operador, 14L, "Este servicio no está pendiente de salida.");
        guardar(s, ahora(), null, null, null, null, null);
        historial.registrar(incidente, "GRUA_SALIDA", "El operador salió con la grúa " + s.gruaEtiqueta() + ".");
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_REGISTRAR_LLEGADA_GRUA_SP. */
    @Override
    public synchronized void llegar(Long incidente, Long operador) {
        Servicio s = propio(incidente, operador, 15L, "La grúa no está en camino.");
        guardar(s, s.salida(), ahora(), null, null, null, null);
        historial.registrar(incidente, "GRUA_LLEGADA", "La grúa llegó al sitio.");
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_REGISTRAR_CARGA_VEHICULO_SP. */
    @Override
    public synchronized void cargar(Long incidente, Long operador, Long kilometrajeInicial) {
        Servicio s = propio(incidente, operador, 16L, "La grúa no está en el sitio.");
        if (kilometrajeInicial == null || kilometrajeInicial < 0) {
            throw new IllegalArgumentException("Indica el odómetro de la grúa al cargar.");
        }
        guardar(s, s.salida(), s.llegada(), kilometrajeInicial, ahora(), null, null);
        historial.registrar(incidente, "VEHICULO_CARGADO",
                "Vehículo cargado, odómetro de la grúa " + kilometrajeInicial + " km. Traslado al taller.");
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_REGISTRAR_ENTREGA_TALLER_SP (km adicionales pendientes de aprobación). */
    @Override
    public synchronized void entregar(Long incidente, Long operador, Long kilometrajeFinal, String observaciones) {
        Servicio s = propio(incidente, operador, 7L, "El vehículo no está en traslado.");
        if (kilometrajeFinal == null || kilometrajeFinal < s.kilometrajeInicial()) {
            throw new IllegalArgumentException(
                    "El kilometraje final debe ser mayor o igual al inicial (" + s.kilometrajeInicial() + ").");
        }
        guardar(s, s.salida(), s.llegada(), s.kilometrajeInicial(), s.carga(), kilometrajeFinal, ahora());
        Servicio f = servicios.get(incidente);
        historial.registrar(incidente, "ENTREGA_TALLER", "Vehículo entregado en el taller, odómetro "
                + kilometrajeFinal + " km (" + f.kmRecorridos() + " km recorridos"
                + (f.kmAdicionales() > 0 ? ", " + f.kmAdicionales() + " adicionales: ₡" + f.montoPendiente()
                        + " pendientes de aprobación" : "") + "). El operador queda disponible.");
    }

    /* Grúas de los turnos de hoy: en Oracle ya no salen como DISPONIBLES (10 u 11). */
    @Override
    public Set<Long> gruasEnUso() {
        return turnos().stream().map(item -> item.grua()).collect(Collectors.toSet());
    }

    private Servicio propio(Long incidente, Long operador, long estado, String error) {
        Servicio s = servicios.get(incidente);
        if (s == null || !operador.equals(s.operador())) {
            throw new IllegalArgumentException("El servicio no está asignado a este operador.");
        }
        if (s.estado() != estado) {
            throw new IllegalArgumentException(error);
        }
        return s;
    }

    private void guardar(Servicio s, LocalDateTime salida, LocalDateTime llegada,
            Long kmInicial, LocalDateTime carga, Long kmFinal, LocalDateTime entrega) {
        long recorridos = kmFinal == null ? 0 : kmFinal - kmInicial;
        long adicionales = Math.max(0, recorridos - KM_INCLUIDOS);
        servicios.put(s.incidente(), new Servicio(s.numero(), s.incidente(), s.taller(), s.solicitud(), s.operador(),
                s.operadorNombre(), s.grua(), s.gruaEtiqueta(), s.toma(), salida, llegada, kmInicial, carga, kmFinal,
                entrega, recorridos, adicionales, adicionales * PRECIO_KILOMETRO, true));
    }

    private static boolean deHoy(Turno turno) {
        return turno.entrada().toLocalDate().equals(LocalDate.now(COSTA_RICA));
    }

    private static LocalDateTime ahora() {
        return LocalDateTime.now(COSTA_RICA).withNano(0);
    }
}
