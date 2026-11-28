package com.rescatevial.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class Taller {
    private Long id;
    @NotBlank @Size(max = 100) private String nombreTaller;
    @Size(max = 100) private String horarioTaller;
    @Size(max = 200) private String otrasSenas;
    @NotNull private Long idProvincia;
    @NotNull private Long idCanton;
    @NotNull private Long idDistrito;
    @NotNull private Long idEstado = 1L;
    private String nombreProvincia;
    private String nombreCanton;
    private String nombreDistrito;
    private String nombreEstado;

    public boolean isActivo() {
        return idEstado != null ? Long.valueOf(1L).equals(idEstado)
                : nombreEstado != null && "ACTIVO".equalsIgnoreCase(nombreEstado.trim());
    }
    public String getUbicacion() {
        return String.join(", ", java.util.stream.Stream.of(nombreProvincia, nombreCanton, nombreDistrito)
                .filter(java.util.Objects::nonNull).toList());
    }
}
