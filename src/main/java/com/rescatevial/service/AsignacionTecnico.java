package com.rescatevial.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Asignación de incidentes a una persona (técnico), sin unidad: el técnico elige la unidad al iniciar.
 * Implementación real: AsignacionTecnicoRepository (FIDE_ASIGNAR_INSPECTOR_SP), con rescatevial.inspecciones.real=true.
 * Implementación simulada: AsignacionTecnicoSimulada (memoria de la aplicación).
 */
public interface AsignacionTecnico {

    /** taller: el que Despacho eligió; el técnico debe pertenecer a él y queda como destino sugerido. */
    void asignar(Long incidente, Long tecnico, Long taller, String observaciones, String asignadoPor);

    Optional<Asignacion> asignacion(Long incidente);

    /** Asignaciones vigentes del técnico, en orden de atención: primero que llega, primero que sale (no se reordena). */
    List<Asignacion> asignacionesDe(Long tecnico);

    /** Pendientes de iniciar, en orden de atención. */
    default List<Asignacion> pendientesDe(Long tecnico) {
        return asignacionesDe(tecnico).stream().filter(a -> a.fechaInicio() == null).toList();
    }

    /** El técnico inició (salió): la asignación sale del orden de atención. */
    void marcarInicio(Long incidente);

    /** El técnico finalizó la inspección: queda libre para el siguiente. */
    void marcarFin(Long incidente);

    /** numero: consecutivo de la asignación (equivale a ID_INSPECCION); desempata dos asignaciones a la misma hora. */
    record Asignacion(long numero, Long incidente, Long tecnico, Long taller, LocalDateTime fechaAsignacion,
            LocalDateTime fechaInicio, LocalDateTime fechaFin, String observaciones, String asignadoPor, boolean simulada) {
        public boolean enAtencion() {
            return fechaInicio != null && fechaFin == null;
        }
    }
}
