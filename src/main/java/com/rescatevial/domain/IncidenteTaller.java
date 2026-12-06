package com.rescatevial.domain;

import java.time.LocalDate;

// DATOS DE LOS INCIDENTES ASIGNADOS AL TALLER

public record IncidenteTaller(

        Long idIncidente,
        Long idVehiculo,
        String placa,
        LocalDate fechaReporte,
        String horaReporte,
        String detallesIncidente,
        Long idTaller,
        String nombreTaller,
        Long idMecanicoResponsable,
        Long idEstado,
        String nombreEstado

) {
}