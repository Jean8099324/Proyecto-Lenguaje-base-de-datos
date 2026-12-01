package com.rescatevial.domain;

import java.io.Serializable;
import java.math.BigDecimal;
import lombok.Data;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: CLASE DE DOMINIO PARA REPRESENTAR
 * LOS CONCEPTOS DE SERVICIOS DISPONIBLES
 * PARA LA FACTURACION DE INCIDENTES.
 */

@Data
public class ConceptoServicio implements Serializable {

    private static final long serialVersionUID = 1L;

    // IDENTIFICADOR DEL CONCEPTO
    private Long idConcepto;

    // INFORMACION DEL SERVICIO
    private String nombreConcepto;
    private String descripcion;
    private BigDecimal precioUnitario;

    // ESTADO DEL CONCEPTO
    private Long idEstado;

    // CONSTANTES DE ESTADOS
    public static final Long ACTIVO = 1L;
    public static final Long INACTIVO = 2L;

    // VALIDAR SI EL CONCEPTO ESTA ACTIVO
    public boolean isActivo() {

        return ACTIVO.equals(idEstado);
    }

    // VALIDAR SI EL CONCEPTO ESTA INACTIVO
    public boolean isInactivo() {

        return INACTIVO.equals(idEstado);
    }

    // VALIDAR EL PRECIO DEL SERVICIO
    public boolean isPrecioValido() {

        return precioUnitario != null
                && precioUnitario.signum() >= 0;
    }

    // VALIDAR DISPONIBILIDAD DEL CONCEPTO
    public boolean isDisponible() {

        return idConcepto != null
                && idConcepto > 0
                && isActivo()
                && isPrecioValido();
    }
}