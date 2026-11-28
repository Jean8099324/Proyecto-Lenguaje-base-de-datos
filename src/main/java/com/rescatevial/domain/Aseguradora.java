package com.rescatevial.domain;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.OffsetDateTime;
import lombok.Data;

@Data
public class Aseguradora {
    private Long id;

    @NotBlank(message = "Escriba el nombre de la aseguradora.")
    @Size(max = 100)
    private String nombreAseguradora;

    @Size(max = 20)
    private String telefono;

    @Email(message = "Escriba un correo válido.")
    @Size(max = 100)
    private String correo;

    @Size(max = 500)
    private String descripcion;

    @NotBlank
    @Pattern(regexp = "ACTIVA|INACTIVA", message = "Seleccione un estado válido.")
    private String estado = "ACTIVA";

    private String creadoPor;
    private String modificadoPor;
    private String accion;
    private OffsetDateTime fechaCreacion;
    private OffsetDateTime fechaModificacion;

    public boolean isActiva() {
        return "ACTIVA".equals(estado);
    }
}
