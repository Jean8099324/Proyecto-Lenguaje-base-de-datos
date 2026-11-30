
package com.rescatevial.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import lombok.Data;

/*
 * MODULO DE PROFORMAS
 *
 * DESCRIPCION:
 * MODELO ENCARGADO DE REPRESENTAR
 * LAS COTIZACIONES GENERADAS PARA
 * LOS SERVICIOS Y REPARACIONES
 * ASOCIADOS A UN INCIDENTE.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Data
public class Proforma {

    // CONSTANTES DE ESTADOS
    public static final Long COTIZACION_PENDIENTE = 27L;
    public static final Long COTIZACION_APROBADA = 24L;
    public static final Long COTIZACION_FACTURADA = 81L;

    // IDENTIFICADORES
    private Long idProforma;
    private Long idIncidente;

    // VERSION DE LA PROFORMA
    private Long numeroVersion;

    // FECHAS DE LA PROFORMA
    private LocalDateTime fechaCreacion;
    private LocalDateTime fechaEnvio;
    private LocalDateTime fechaRespuesta;

    // USUARIO QUE AUTORIZA
    private Long idUsuarioAutoriza;

    // IMPORTE TOTAL ESTIMADO
    private BigDecimal totalEstimado = BigDecimal.ZERO;

    // ESTADO DE LA PROFORMA
    private Long idEstado;
    private String estado;

    // DETALLES DE SERVICIOS Y REPUESTOS
    private List<DetalleProforma> detalles = new ArrayList<>();

    // VERIFICAR SI ESTA PENDIENTE
    public boolean isPendiente() {

        return COTIZACION_PENDIENTE.equals(idEstado);
    }

    // VERIFICAR SI ESTA APROBADA
    public boolean isAprobada() {

        return COTIZACION_APROBADA.equals(idEstado);
    }

    // VERIFICAR SI ESTA FACTURADA
    public boolean isFacturada() {

        return COTIZACION_FACTURADA.equals(idEstado);
    }

    // VERIFICAR SI ADMITE AUTORIZACION
    public boolean isPuedeAutorizar() {

        return isPendiente()
                && totalEstimado != null
                && totalEstimado.compareTo(BigDecimal.ZERO) > 0;
    }

    // VERIFICAR SI ADMITE FACTURACION
    public boolean isPuedeFacturar() {

        return isAprobada()
                && totalEstimado != null
                && totalEstimado.compareTo(BigDecimal.ZERO) > 0;
    }
}
