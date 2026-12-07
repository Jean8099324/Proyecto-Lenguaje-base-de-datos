package com.rescatevial.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Servicio de grúa de un caso D.
 * El operador marca entrada con su grúa y queda disponible ese día, salvo mientras atiende un servicio.
 * El inspector solo marca D: el caso entra a la bolsa del taller de destino (primero que llega, primero que sale)
 * y el operador disponible de ese taller toma el primero; después Salir → Llegué → Vehículo cargado → Entrega en taller.
 * Implementación real: ServicioGruaRepository (Oracle). Simulada: ServicioGruaSimulado (memoria).
 * En Oracle no hay turnos: la disponibilidad la da el estado de la grúa y el operador la escoge al tomar el servicio,
 * registra el odómetro inicial al salir y el final (con observaciones) al entregar.
 */
public interface ServicioGrua {

    /* true: el operador marca entrada con una grúa para el día (simulación). false: escoge la grúa al tomar (Oracle). */
    default boolean conTurnos() {
        return true;
    }

    /* Bolsa que ve el operador: la de su taller. */
    default List<Servicio> bolsaDe(Long operador, Long taller) {
        return porTomar(taller);
    }

    /* Grúas disponibles del taller del operador para tomar un servicio (solo sin turnos). */
    default List<Grua> gruasParaTomar(Long operador) {
        return List.of();
    }

    /* Última grúa que usó el operador: se propone de primera al tomar (aceptar o cambiar). */
    default Optional<Long> ultimaGrua(Long operador) {
        return Optional.empty();
    }

    /* Inspector, resultado D: el caso entra a la bolsa del taller de destino. Incidente queda en 13 hasta que lo tomen. */
    void solicitar(Long incidente, Long taller);

    /* Bolsa: casos D que nadie ha tomado, de todos los talleres, en orden de llegada. */
    List<Servicio> porTomar();

    /* Bolsa de un taller: solo la ven y la toman los operadores de ese taller. */
    default List<Servicio> porTomar(Long taller) {
        return taller == null ? List.of()
                : porTomar().stream().filter(s -> taller.equals(s.taller())).toList();
    }

    Optional<Servicio> servicio(Long incidente);

    /* Servicio tomado y sin entregar del operador (solo uno a la vez). */
    Optional<Servicio> enCurso(Long operador);

    List<Servicio> entregadosDe(Long operador);

    /* Marcar entrada: el operador elige una grúa de su taller para el día. Grúa 9 → 10. */
    void marcarEntrada(Long operador, Long grua);

    /* Marcar salida: termina el turno si no tiene un servicio en curso. Grúa 10 → 9. */
    void marcarSalida(Long operador);

    /* Turno vigente del operador (entrada de hoy sin salida). */
    Optional<Turno> turno(Long operador);

    /* Turnos vigentes de todos los operadores (para Despacho). */
    List<Turno> turnos();

    /* Tomar: solo el primero de la bolsa de su taller y solo si está disponible. Incidente 13 → 14.
       grua: la que escoge el operador (sin turnos); con turnos se usa la del turno. */
    void tomar(Long incidente, Long operador, Long grua);

    /* Salir: 14 → 15, grúa 10 → 11. kilometrajeInicial: odómetro al salir (sin turnos). */
    void salir(Long incidente, Long operador, Long kilometrajeInicial);

    /* Llegué: 15 → 16. */
    void llegar(Long incidente, Long operador);

    /* Vehículo cargado: 16 → 7. Con turnos aquí se registra el odómetro inicial. */
    void cargar(Long incidente, Long operador, Long kilometrajeInicial);

    /* Entrega en taller: odómetro final y observaciones; la grúa vuelve a quedar disponible. */
    void entregar(Long incidente, Long operador, Long kilometrajeFinal, String observaciones);

    /* Grúas tomadas por turnos que Oracle todavía no conoce (solo en simulación). */
    Set<Long> gruasEnUso();

    default boolean disponible(Long operador) {
        return turno(operador).isPresent() && enCurso(operador).isEmpty();
    }

    record Grua(Long id, String etiqueta) {}

    record Turno(Long operador, String operadorNombre, Long taller, Long grua, String gruaEtiqueta,
            LocalDateTime entrada, boolean simulado) {}

    record Servicio(long numero, Long incidente, Long taller, LocalDateTime solicitud, Long operador, String operadorNombre,
            Long grua, String gruaEtiqueta, LocalDateTime toma, LocalDateTime salida, LocalDateTime llegada,
            Long kilometrajeInicial, LocalDateTime carga, Long kilometrajeFinal, LocalDateTime entrega,
            long kmRecorridos, long kmAdicionales, long montoPendiente, boolean simulado) {

        public boolean porTomar() {
            return operador == null;
        }

        public boolean enCurso() {
            return operador != null && entrega == null;
        }

        public long estado() {
            if (entrega != null) return 21L;
            if (carga != null) return 7L;
            if (llegada != null) return 16L;
            if (salida != null) return 15L;
            if (operador != null) return 14L;
            return 13L;
        }

        public String etiquetaEstado() {
            return switch ((int) estado()) {
                case 21 -> "TALLER RECEPCIÓN";
                case 7 -> "GRÚA TRASLADANDO VEHÍCULO";
                case 16 -> "GRÚA CARGANDO VEHÍCULO";
                case 15 -> "GRÚA EN CAMINO";
                case 14 -> "GRÚA ASIGNADA";
                default -> "ESPERANDO GRÚA";
            };
        }
    }
}
