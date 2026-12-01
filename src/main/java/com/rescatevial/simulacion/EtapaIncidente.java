package com.rescatevial.simulacion;

import java.util.EnumSet;
import java.util.Set;

/**
 * SIMULACIÓN. Estados del incidente propuestos en la guía del módulo de inspecciones.
 * Reproduce en Java la validación de transiciones que hará la base de datos
 * (FIDE_VALIDAR_TRANSICION_INCIDENTE_FN). Se elimina cuando el paquete la implemente.
 */
public enum EtapaIncidente {
    INCIDENTE_REPORTADO(3, "Incidente", "Reportado", "Servicio al cliente"),
    UNIDAD_TECNICA_ASIGNADA(4, "Unidad técnica", "Asignada", "Despacho"),
    UNIDAD_TECNICA_EN_CAMINO(5, "Unidad técnica", "En camino", "Inspector"),
    INSPECCION_EN_PROCESO(6, "Inspección", "En proceso", "Inspector"),
    INSPECCION_FINALIZADA(13, "Inspección", "Finalizada", "Inspector"),
    GRUA_ASIGNADA(14, "Grúa", "Asignada", "Inspector o Despacho"),
    GRUA_EN_CAMINO(15, "Grúa", "En camino", "Operador de grúa"),
    GRUA_CARGANDO_VEHICULO(16, "Grúa", "Cargando vehículo", "Operador de grúa"),
    GRUA_TRASLADANDO_VEHICULO(7, "Grúa", "Trasladando vehículo", "Operador de grúa"),
    CLIENTE_TRASLADANDO_VEHICULO(17, "Cliente", "Trasladando vehículo", "Cliente"),
    TALLER_RECEPCION_DE_VEHICULO(21, "Taller", "Recepción de vehículo", "Mecánico"),
    TALLER_REVISANDO_VEHICULO(22, "Taller", "Revisando vehículo", "Mecánico"),
    TALLER_GENERANDO_COTIZACION(23, "Taller", "Generando cotización", "Mecánico"),
    TALLER_REPARANDO(25, "Taller", "Reparando", "Mecánico"),
    TALLER_ATENCION_FINALIZADA(26, "Taller", "Atención finalizada", "Mecánico"),
    INCIDENTE_FINALIZADO(8, "Incidente", "Finalizado", "Facturación"),
    INCIDENTE_CANCELADO(18, "Incidente", "Cancelado", "Cliente o servicio al cliente");

    private final long idPropuesto;
    private final String sujeto;
    private final String proceso;
    private final String responsable;

    EtapaIncidente(long idPropuesto, String sujeto, String proceso, String responsable) {
        this.idPropuesto = idPropuesto;
        this.sujeto = sujeto;
        this.proceso = proceso;
        this.responsable = responsable;
    }

    public long getIdPropuesto() { return idPropuesto; }
    public String getSujeto() { return sujeto; }
    public String getProceso() { return proceso; }
    public String getResponsable() { return responsable; }
    public String getEtiqueta() { return sujeto + " · " + proceso; }
    public boolean isFinal() { return this == INCIDENTE_FINALIZADO || this == INCIDENTE_CANCELADO; }

    /** Transiciones válidas; es la misma tabla que la guía pide validar en la base de datos. */
    public Set<EtapaIncidente> siguientes() {
        return switch (this) {
            case INCIDENTE_REPORTADO -> EnumSet.of(UNIDAD_TECNICA_ASIGNADA, GRUA_ASIGNADA, INCIDENTE_CANCELADO);
            case UNIDAD_TECNICA_ASIGNADA -> EnumSet.of(UNIDAD_TECNICA_EN_CAMINO, INCIDENTE_CANCELADO);
            case UNIDAD_TECNICA_EN_CAMINO -> EnumSet.of(INSPECCION_EN_PROCESO, INCIDENTE_CANCELADO);
            case INSPECCION_EN_PROCESO -> EnumSet.of(INSPECCION_FINALIZADA);
            case INSPECCION_FINALIZADA -> EnumSet.of(GRUA_ASIGNADA, CLIENTE_TRASLADANDO_VEHICULO,
                    INCIDENTE_REPORTADO, INCIDENTE_FINALIZADO);
            case GRUA_ASIGNADA -> EnumSet.of(GRUA_EN_CAMINO, INCIDENTE_CANCELADO);
            case GRUA_EN_CAMINO -> EnumSet.of(GRUA_CARGANDO_VEHICULO);
            case GRUA_CARGANDO_VEHICULO -> EnumSet.of(GRUA_TRASLADANDO_VEHICULO);
            case GRUA_TRASLADANDO_VEHICULO, CLIENTE_TRASLADANDO_VEHICULO -> EnumSet.of(TALLER_RECEPCION_DE_VEHICULO);
            case TALLER_RECEPCION_DE_VEHICULO -> EnumSet.of(TALLER_REVISANDO_VEHICULO);
            case TALLER_REVISANDO_VEHICULO -> EnumSet.of(TALLER_GENERANDO_COTIZACION);
            case TALLER_GENERANDO_COTIZACION -> EnumSet.of(TALLER_REPARANDO, TALLER_ATENCION_FINALIZADA);
            case TALLER_REPARANDO -> EnumSet.of(TALLER_ATENCION_FINALIZADA);
            case TALLER_ATENCION_FINALIZADA -> EnumSet.of(INCIDENTE_FINALIZADO);
            case INCIDENTE_FINALIZADO, INCIDENTE_CANCELADO -> EnumSet.noneOf(EtapaIncidente.class);
        };
    }

    public boolean puedePasarA(EtapaIncidente destino) {
        return siguientes().contains(destino);
    }
}
