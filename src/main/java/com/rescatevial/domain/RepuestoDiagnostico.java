package com.rescatevial.domain;

import java.math.BigDecimal;

public record RepuestoDiagnostico(
        Long idInventario, Long idTaller, Long idRepuesto,
        String nombre, String descripcion, BigDecimal precio,
        long cantidadFisica, long cantidadReservada,
        long cantidadDisponible, long stockMinimo, String estado) {
}
