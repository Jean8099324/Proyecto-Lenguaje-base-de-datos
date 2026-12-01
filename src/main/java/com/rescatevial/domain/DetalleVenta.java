package com.rescatevial.domain;

import java.math.BigDecimal;

import lombok.Data;

/*
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * MODELO ENCARGADO DE REPRESENTAR LOS
 * DETALLES DE SERVICIOS Y REPUESTOS
 * REGISTRADOS EN FIDE_DETALLE_VENTAS_TB.
 */

@Data
public class DetalleVenta {

    private static final Long ESTADO_ACTIVO = 1L;

    private Long idDetalleVenta;

    private Long idVenta;

    private Long idServicioIncidente;

    private Long idRepuesto;

    private String descripcion;

    private BigDecimal cantidad;

    private BigDecimal precioUnitario;

    private Long idEstado;

    /*
     * CALCULAR SUBTOTAL DEL DETALLE
     */

    public BigDecimal getSubtotal() {

        if (cantidad == null || precioUnitario == null) {

            throw new IllegalStateException(
                    "El detalle de venta contiene importes incompletos.");
        }

        return cantidad.multiply(precioUnitario);
    }

    /*
     * VERIFICAR ESTADO DEL DETALLE
     */

    public boolean isActivo() {

        return ESTADO_ACTIVO.equals(idEstado);
    }

    /*
     * IDENTIFICAR SI CORRESPONDE A UN SERVICIO
     */

    public boolean isServicio() {

        return idServicioIncidente != null
                && idRepuesto == null;
    }

    /*
     * IDENTIFICAR SI CORRESPONDE A UN REPUESTO
     */

    public boolean isRepuesto() {

        return idRepuesto != null
                && idServicioIncidente == null;
    }

    /*
     * OBTENER TIPO DE CONCEPTO
     */

    public String getTipoConcepto() {

        if (isServicio()) {

            return "SERVICIO";
        }

        if (isRepuesto()) {

            return "REPUESTO";
        }

        return "NO IDENTIFICADO";
    }

    /*
     * VALIDAR TIPO DE CONCEPTO
     */

    public boolean isTipoValido() {

        return isServicio() || isRepuesto();
    }

    /*
     * VALIDAR IMPORTES DEL DETALLE
     */

    public boolean isImporteValido() {

        return cantidad != null
                && cantidad.signum() > 0
                && precioUnitario != null
                && precioUnitario.signum() >= 0;
    }
}