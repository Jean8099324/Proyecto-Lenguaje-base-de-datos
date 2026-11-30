
package com.rescatevial.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import lombok.Data;

/*
 * MODULO DE PAGOS
 *
 * DESCRIPCION:
 * CLASE ENCARGADA DE REPRESENTAR
 * LOS PAGOS ASOCIADOS A LAS FACTURAS
 * GENERADAS POR LOS INCIDENTES.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Data
public class Pago {

    // ESTADOS DEL PAGO
    public static final Long ACTIVO = 1L;
    public static final Long INACTIVO = 2L;

    // IDENTIFICADORES
    private Long idFactura;
    private Long idPago;

    // INFORMACION DEL PAGO
    private LocalDate fechaPago;
    private String horaPago;
    private BigDecimal montoAportado = BigDecimal.ZERO;

    // METODO DE PAGO
    private Long idMetodoPago;
    private String metodoPago;

    // ESTADO DEL PAGO
    private Long idEstado = ACTIVO;
    private String estado;

    /*
     * VERIFICAR SI EL PAGO ESTA ACTIVO
     */
    public boolean isActivo() {

        return ACTIVO.equals(idEstado);
    }

    /*
     * VERIFICAR SI EL PAGO ESTA INACTIVO
     */
    public boolean isInactivo() {

        return INACTIVO.equals(idEstado);
    }

    /*
     * VALIDAR MONTO APORTADO
     */
    public boolean isMontoValido() {

        return montoAportado != null
                && montoAportado.compareTo(
                        BigDecimal.ZERO) > 0;
    }

    /*
     * VALIDAR METODO DE PAGO
     */
    public boolean isMetodoPagoValido() {

        return idMetodoPago != null
                && idMetodoPago > 0;
    }

    /*
     * VALIDAR FACTURA ASOCIADA
     */
    public boolean isFacturaValida() {

        return idFactura != null
                && idFactura > 0;
    }

    /*
     * VALIDAR INFORMACION DEL PAGO
     */
    public boolean isPagoValido() {

        return isFacturaValida()
                && isMontoValido()
                && isMetodoPagoValido()
                && isActivo();
    }
}
