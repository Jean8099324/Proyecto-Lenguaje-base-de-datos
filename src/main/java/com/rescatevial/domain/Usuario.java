package com.rescatevial.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.Email;
import java.io.Serializable;
import java.time.LocalDate;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import lombok.Data;
import lombok.ToString;

@Data
public class Usuario implements Serializable {

    private static final long serialVersionUID = 1L;

    @Positive
    private Long id;
    @NotBlank @Size(max = 100)
    private String nombre;
    @NotBlank @Size(max = 100)
    private String primerApellido;
    @Size(max = 100)
    private String segundoApellido;
    private LocalDate fechaNacimiento;
    @NotBlank @Size(max = 100)
    private String username;
    @Email @Size(max = 150)
    private String correo;
    @Pattern(regexp = "^$|.{8,512}$", message = "La contraseña debe tener al menos 8 caracteres.")
    @ToString.Exclude
    private String password;
    private Instant fechaCreacion;
    private Instant fechaModificacion;
    private Instant fechaEliminacion;
    @NotNull @Positive
    private Long tipoUsuario;
    @NotNull @Positive
    private Long estado;
    private String tipoUsuarioNombre;
    private String estadoNombre;
    private Set<String> rolesNombresSeleccionados = new HashSet<>();

    private Set<Rol> roles = new HashSet<>();

    /* Taller de la persona de campo; se guarda aparte con PersonalTaller (no viaja en los SP de usuario). */
    private Long idTaller;

    /** Username visible; oculta el identificador técnico usado para clientes sin cuenta. */
    public String usernameParaMostrar() {
        if (username == null || username.isBlank()) return "No registrado";
        if (username.startsWith("cliente-") || username.matches("(?i)^github-[0-9]+$")) {
            try {
                java.util.UUID.fromString(username.substring("cliente-".length()));
                return "No registrado";
            } catch (IllegalArgumentException ignored) {
                // Es un username de usuario normal que casualmente comparte el prefijo.
            }
        }
        return username;
    }

}
