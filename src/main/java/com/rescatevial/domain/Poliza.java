package com.rescatevial.domain;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Data;
import org.springframework.format.annotation.DateTimeFormat;

@Data
public class Poliza {
    private Long id;

    @NotNull(message = "Seleccione una aseguradora.")
    private Long idAseguradora;

    @NotNull(message = "Seleccione un vehículo.")
    private Long idVehiculo;

    @NotBlank(message = "Escriba el número de póliza.")
    @Size(max = 50)
    private String numeroPoliza;

    @Size(max = 100)
    private String tipoCobertura;

    @Size(max = 500)
    private String descripcionCobertura;

    @NotNull(message = "Indique la fecha de inicio.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate fechaInicio;

    @NotNull(message = "Indique la fecha de vencimiento.")
    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate fechaVencimiento;

    @NotBlank
    @Pattern(regexp = "ACTIVA|INACTIVA|VENCIDA", message = "Seleccione un estado válido.")
    private String estado = "ACTIVA";

    private String nombreAseguradora;
    private String placa;

    public boolean isActiva() {
        return "ACTIVA".equals(estado);
    }
}
