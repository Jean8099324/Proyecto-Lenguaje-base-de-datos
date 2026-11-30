package com.rescatevial.domain;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RegistroCliente {
    @NotBlank(message = "Indica tu nombre.")
    @Size(max = 100)
    private String nombre;

    @NotBlank(message = "Indica tu primer apellido.")
    @Size(max = 100)
    private String primerApellido;

    @Size(max = 100)
    private String segundoApellido;

    @NotBlank(message = "Indica un usuario.")
    @Pattern(regexp = "[A-Za-z0-9._-]{3,100}", message = "El usuario debe tener entre 3 y 100 caracteres válidos.")
    private String username;

    @NotBlank(message = "Indica un correo electrónico.")
    @Email(message = "Indica un correo válido.")
    @Size(max = 150)
    private String correo;

    @NotBlank(message = "Indica una contraseña.")
    @Size(min = 8, max = 72, message = "La contraseña debe tener entre 8 y 72 caracteres.")
    private String password;

    @NotBlank(message = "Confirma tu contraseña.")
    private String confirmacion;
}
