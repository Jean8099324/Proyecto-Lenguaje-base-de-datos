package com.rescatevial.simulacion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * SIMULACIÓN. Cargos del incidente agrupados como se facturarían:
 * anticipo al solicitar, factura complementaria de la asistencia y factura del taller.
 */
public record ResumenCargos(List<Grupo> grupos) {

    /** Una línea excluida se muestra (por aprobar o devuelta) pero no suma al total. */
    public record Linea(String descripcion, String cantidad, BigDecimal precio, BigDecimal total, boolean excluida) {}

    public record Grupo(String titulo, String nota, List<Linea> lineas) {
        public BigDecimal getSubtotal() {
            BigDecimal suma = BigDecimal.ZERO;
            for (Linea linea : lineas) {
                if (!linea.excluida()) suma = suma.add(linea.total());
            }
            return suma;
        }
        public BigDecimal getIva() {
            return getSubtotal().multiply(TarifasSimuladas.IVA).setScale(0, RoundingMode.HALF_UP);
        }
        public BigDecimal getTotal() { return getSubtotal().add(getIva()); }
    }

    /** Lo que el cliente termina pagando: no cuenta cargos por aprobar ni anticipos devueltos. */
    public BigDecimal getTotalCliente() {
        BigDecimal suma = BigDecimal.ZERO;
        for (Grupo grupo : grupos) suma = suma.add(grupo.getTotal());
        return suma;
    }
}
