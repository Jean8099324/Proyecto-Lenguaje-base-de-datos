package com.rescatevial.domain;

import java.io.Serializable;

/**
 * Datos de un registro de cliente que espera la verificación del correo.
 * Se guarda en la sesión con la contraseña ya cifrada, nunca en texto plano.
 */
public record RegistroClientePendiente(String nombre, String primerApellido, String segundoApellido,
                                       String username, String correo, String passwordHash)
        implements Serializable {
}
