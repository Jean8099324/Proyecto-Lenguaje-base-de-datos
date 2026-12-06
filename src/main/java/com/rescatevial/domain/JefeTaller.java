
package com.rescatevial.domain;

/**
 * DATOS DEL MECANICO RESPONSABLE DE UN TALLER.
 */
public record JefeTaller(

        Long idTaller,
        String nombreTaller,
        Long idUsuario,
        String nombre,
        String primerApellido,
        String segundoApellido,
        String username

) {
}
