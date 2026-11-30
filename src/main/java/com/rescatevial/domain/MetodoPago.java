
package com.rescatevial.domain;

import lombok.Data;

/*
 * MODULO DE METODOS DE PAGO
 *
 * DESCRIPCION:
 * CLASE ENCARGADA DE REPRESENTAR
 * LOS METODOS DE PAGO DISPONIBLES
 * PARA CANCELAR LAS FACTURAS.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Data
public class MetodoPago {

    // ESTADOS DEL METODO DE PAGO
    public static final Long ACTIVO = 1L;
    public static final Long INACTIVO = 2L;

    // METODOS DE PAGO CONOCIDOS
    public static final Long EFECTIVO = 1L;
    public static final Long TARJETA = 2L;
    public static final Long SINPE_MOVIL = 3L;
    public static final Long TRANSFERENCIA_BANCARIA = 4L;

    // INFORMACION DEL METODO DE PAGO
    private Long idMetodoPago;
    private String nombreMetodoPago;

    // ESTADO
    private Long idEstado;
    private String estado;

    /*
     * VERIFICAR SI EL METODO ESTA ACTIVO
     */
    public boolean isActivo() {

        return ACTIVO.equals(idEstado);
    }

    /*
     * VERIFICAR SI EL METODO ESTA INACTIVO
     */
    public boolean isInactivo() {

        return INACTIVO.equals(idEstado);
    }

    /*
     * VERIFICAR PAGO EN EFECTIVO
     */
    public boolean isEfectivo() {

        return EFECTIVO.equals(idMetodoPago);
    }

    /*
     * VERIFICAR PAGO CON TARJETA
     */
    public boolean isTarjeta() {

        return TARJETA.equals(idMetodoPago);
    }

    /*
     * VERIFICAR PAGO POR SINPE MOVIL
     */
    public boolean isSinpeMovil() {

        return SINPE_MOVIL.equals(idMetodoPago);
    }

    /*
     * VERIFICAR TRANSFERENCIA BANCARIA
     */
    public boolean isTransferenciaBancaria() {

        return TRANSFERENCIA_BANCARIA.equals(
                idMetodoPago);
    }

    /*
     * VERIFICAR DISPONIBILIDAD
     */
    public boolean isDisponible() {

        return idMetodoPago != null
                && idMetodoPago > 0
                && isActivo();
    }
}
