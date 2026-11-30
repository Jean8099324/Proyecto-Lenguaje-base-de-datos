
package com.rescatevial.domain;

import java.math.BigDecimal;

import lombok.Data;

/*
 * MODULO DE DETALLES DE PROFORMAS
 *
 * DESCRIPCION:
 * MODELO ENCARGADO DE REPRESENTAR
 * LOS SERVICIOS Y REPUESTOS
 * REGISTRADOS EN UNA PROFORMA.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Data
public class DetalleProforma {

    // CONSTANTES DE ESTADOS
    public static final Long ACTIVO = 1L;
    public static final Long INACTIVO = 2L;

    // IDENTIFICADORES
    private Long idDetalleProforma;
    private Long idProforma;

    // CONCEPTO DEL SERVICIO
    private Long idConcepto;

    // REPUESTO UTILIZADO
    private Long idRepuesto;

    // DESCRIPCION DEL DETALLE
    private String descripcion;

    // CANTIDAD Y PRECIO
    private BigDecimal cantidad;
    private BigDecimal precioUnitario;

    // ESTADO DEL DETALLE
    private Long idEstado = ACTIVO;

    /*
     * CALCULAR SUBTOTAL
     *
     * DESCRIPCION:
     * MULTIPLICA LA CANTIDAD POR
     * EL PRECIO UNITARIO.
     */
    public BigDecimal getSubtotal() {

        if (cantidad == null || precioUnitario == null) {

            return BigDecimal.ZERO;
        }

        return cantidad.multiply(precioUnitario);
    }

    // VERIFICAR SI EL DETALLE ESTA ACTIVO
    public boolean isActivo() {

        return ACTIVO.equals(idEstado);
    }

    // VERIFICAR SI CORRESPONDE A UN SERVICIO
    public boolean isServicio() {

        return idConcepto != null
                && idRepuesto == null;
    }

    // VERIFICAR SI CORRESPONDE A UN REPUESTO
    public boolean isRepuesto() {

        return idRepuesto != null
                && idConcepto == null;
    }

    // VERIFICAR TIPO DE DETALLE
    public boolean isTipoValido() {

        return isServicio() || isRepuesto();
    }

    // VERIFICAR CANTIDAD Y PRECIO
    public boolean isImporteValido() {

        return cantidad != null
                && precioUnitario != null
                && cantidad.compareTo(BigDecimal.ZERO) > 0
                && precioUnitario.compareTo(BigDecimal.ZERO) >= 0;
    }
}
