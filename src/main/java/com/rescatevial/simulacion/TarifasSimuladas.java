package com.rescatevial.simulacion;

import java.math.BigDecimal;
import java.time.Duration;

/**
 * SIMULACIÓN. Valores acordados para la guía del módulo de inspecciones.
 * En la implementación real salen de FIDE_TARIFAS_TB y FIDE_CONCEPTOS_COBRO_TB.
 */
public final class TarifasSimuladas {
    public static final BigDecimal VISITA_TECNICA_BASE = new BigDecimal("18000");
    public static final int VISITA_KM_INCLUIDOS = 10;
    public static final BigDecimal VISITA_PRECIO_KM = new BigDecimal("600");

    public static final BigDecimal GRUA_BASE = new BigDecimal("25000");
    public static final int GRUA_KM_INCLUIDOS = 10;
    public static final BigDecimal GRUA_PRECIO_KM = new BigDecimal("800");

    public static final BigDecimal REVISION_TALLER = new BigDecimal("12000");
    public static final BigDecimal ALMACENAJE_POR_DIA = new BigDecimal("5000");
    public static final int ALMACENAJE_DIAS_GRACIA = 3;

    public static final Duration CANCELACION_SIN_COSTO = Duration.ofMinutes(5);
    public static final BigDecimal IVA = new BigDecimal("0.13");

    private TarifasSimuladas() {}
}
