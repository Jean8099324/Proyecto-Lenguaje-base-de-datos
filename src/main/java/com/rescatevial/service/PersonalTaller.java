package com.rescatevial.service;

import java.util.Map;
import java.util.Optional;

/**
 * Taller al que pertenece cada persona de campo (inspector, operador de grúa, mecánico) y cada unidad.
 * Cada una pertenece a un solo taller. Implementación real: PersonalTallerRepository (columna ID_TALLER
 * propuesta en SCRIPTS SQL/IA). Simulada: PersonalTallerSimulado (memoria de la aplicación).
 */
public interface PersonalTaller {

    Optional<Long> tallerDeUsuario(Long usuario);

    /* taller null: la persona queda sin taller. */
    void asignarUsuario(Long usuario, Long taller);

    Optional<Long> tallerDeUnidad(Long unidad);

    void asignarUnidad(Long unidad, Long taller);

    /* usuario → taller, para listados. */
    Map<Long, Long> usuarios();

    /* unidad → taller, para listados. */
    Map<Long, Long> unidades();

    default boolean usuarioEnTaller(Long usuario, Long taller) {
        return taller != null && tallerDeUsuario(usuario).filter(taller::equals).isPresent();
    }

    default boolean unidadEnTaller(Long unidad, Long taller) {
        return taller != null && tallerDeUnidad(unidad).filter(taller::equals).isPresent();
    }
}
