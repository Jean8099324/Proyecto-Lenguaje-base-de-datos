package com.rescatevial.domain;

import java.io.Serializable;
import java.math.BigDecimal;

import lombok.Data;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: CLASE DE DOMINIO PARA REPRESENTAR
 * LOS SERVICIOS REALIZADOS EN UN INCIDENTE
 * Y SUS IMPORTES PARA LA FACTURACION.
 */

@Data
public class ServicioIncidente implements Serializable {

    private static final long serialVersionUID = 1L;

    // IDENTIFICADOR DEL SERVICIO
    private Long idServicio;

    // RELACIONES CON OTRAS TABLAS
    private Long idIncidente;
    private Long idConcepto;

    // INFORMACION DEL SERVICIO
    private String nombreConcepto;
    private String descripcion;

    // INFORMACION PARA LA FACTURACION
    private BigDecimal cantidad;
    private BigDecimal precioUnitarioAplicado;

    // CONSTANTES DE ESTADOS
    public static final Long ACTIVO = 1L;
    public static final Long INACTIVO = 2L;

    // ESTADO DEL SERVICIO
    private Long idEstado = ACTIVO;

    // CALCULAR EL SUBTOTAL DEL SERVICIO
    public BigDecimal getSubtotal() {

        if (cantidad == null
                || precioUnitarioAplicado == null) {

            return BigDecimal.ZERO;
        }

        return cantidad.multiply(
                precioUnitarioAplicado);
    }

    // VALIDAR SI EL SERVICIO ESTA ACTIVO
    public boolean isActivo() {

        return ACTIVO.equals(idEstado);
    }

    // VALIDAR SI EL SERVICIO ESTA INACTIVO
    public boolean isInactivo() {

        return INACTIVO.equals(idEstado);
    }

    // VALIDAR EL INCIDENTE
    public boolean isIncidenteValido() {

        return idIncidente != null
                && idIncidente > 0;
    }

    // VALIDAR EL CONCEPTO
    public boolean isConceptoValido() {

        return idConcepto != null
                && idConcepto > 0;
    }

    // VALIDAR LA CANTIDAD
    public boolean isCantidadValida() {

        return cantidad != null
                && cantidad.signum() > 0;
    }

    // VALIDAR EL PRECIO UNITARIO
    public boolean isPrecioValido() {

        return precioUnitarioAplicado != null
                && precioUnitarioAplicado.signum() >= 0;
    }

    // VALIDAR LOS IMPORTES DEL SERVICIO
    public boolean isImporteValido() {

        return isCantidadValida()
                && isPrecioValido();
    }

    // VALIDAR SI EL SERVICIO SE PUEDE FACTURAR
    public boolean isFacturable() {

        return isActivo()
                && isIncidenteValido()
                && isConceptoValido()
                && isImporteValido();
    }
}