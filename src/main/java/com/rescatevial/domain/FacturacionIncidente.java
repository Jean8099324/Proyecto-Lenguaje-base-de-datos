
package com.rescatevial.domain;

import java.math.BigDecimal;
import java.time.LocalDate;

import lombok.Data;

/*
 * MODULO DE FACTURACION DE INCIDENTES
 *
 * DESCRIPCION:
 * MODELO ENCARGADO DE REPRESENTAR
 * LA INFORMACION DE INCIDENTES,
 * PROFORMAS, VENTAS, FACTURAS,
 * PAGOS Y SALDOS PENDIENTES.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Data
public class FacturacionIncidente {

    // CONSTANTES DE ESTADOS DE FACTURACION
    public static final Long FACTURA_PENDIENTE = 82L;
    public static final Long FACTURA_PAGADA = 83L;
    public static final Long FACTURA_ANULADA = 84L;

    // DATOS DEL INCIDENTE
    private Long idIncidente;

    // DATOS DE LA PROFORMA
    private Long idProforma;

    // DATOS DE LA VENTA
    private Long idVenta;
    private LocalDate fechaVenta;
    private BigDecimal totalVenta;

    // DATOS DE LA FACTURA
    private Long idFactura;
    private LocalDate fechaFactura;
    private String horaFactura;

    // IMPORTES DE LA FACTURA
    private BigDecimal subtotal;
    private BigDecimal deducciones;
    private BigDecimal impuestos;
    private BigDecimal totalFactura;

    // INFORMACION DE PAGOS
    private BigDecimal totalPagado = BigDecimal.ZERO;

    // ESTADO DE LA FACTURA
    private Long idEstado;
    private String estado;

    /*
     * CALCULAR SALDO PENDIENTE
     *
     * DESCRIPCION:
     * CALCULA LA DIFERENCIA ENTRE
     * EL TOTAL DE LA FACTURA Y
     * LOS PAGOS REGISTRADOS.
     */
    public BigDecimal getSaldoPendiente() {

        if (totalFactura == null || isAnulada()) {

            return BigDecimal.ZERO;
        }

        BigDecimal pagado = totalPagado == null
                ? BigDecimal.ZERO
                : totalPagado;

        return totalFactura.subtract(pagado);
    }

    // VERIFICAR SI EXISTE UNA FACTURA
    public boolean isFacturada() {

        return idFactura != null;
    }

    // VERIFICAR SI LA FACTURA ESTA PENDIENTE
    public boolean isPendiente() {

        return isFacturada()
                && FACTURA_PENDIENTE.equals(idEstado);
    }

    // VERIFICAR SI LA FACTURA ESTA PAGADA
    public boolean isPagada() {

        return isFacturada()
                && FACTURA_PAGADA.equals(idEstado);
    }

    // VERIFICAR SI LA FACTURA ESTA ANULADA
    public boolean isAnulada() {

        return isFacturada()
                && FACTURA_ANULADA.equals(idEstado);
    }

    // VERIFICAR SI LA FACTURA ADMITE PAGOS
    public boolean isPuedePagar() {

        return isPendiente()
                && getSaldoPendiente()
                        .compareTo(BigDecimal.ZERO) > 0;
    }

    // VERIFICAR SI EXISTEN PAGOS REGISTRADOS
    public boolean isTienePagos() {

        return totalPagado != null
                && totalPagado.compareTo(BigDecimal.ZERO) > 0;
    }

    // VERIFICAR SI EXISTE UN PAGO PARCIAL
    public boolean isPagoParcial() {

        return isPendiente()
                && isTienePagos()
                && getSaldoPendiente()
                        .compareTo(BigDecimal.ZERO) > 0;
    }
}
