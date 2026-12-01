package com.rescatevial.simulacion;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * SIMULACIÓN. Avance de un incidente en el módulo de inspecciones.
 * Vive solo en memoria: no se guarda en la base de datos y se pierde al reiniciar.
 */
public class CasoSimulado {
    public enum Resultado { RESUELTO_EN_SITIO, SOLO_INSPECCION, CLIENTE_AL_TALLER, REQUIERE_GRUA }
    public enum DecisionKm { PENDIENTE, APROBADO, AJUSTADO, EXONERADO }

    /** Cargo de kilometraje adicional que Despacho debe aprobar antes de cobrarse. */
    public static class Kilometraje {
        private final String concepto;
        private final int kmRecorridos;
        private final int kmIncluidos;
        private final BigDecimal precioKm;
        private DecisionKm decision = DecisionKm.PENDIENTE;
        private int kmCobrados;
        private String motivo;
        private String aprobadoPor;

        Kilometraje(String concepto, int kmRecorridos, int kmIncluidos, BigDecimal precioKm) {
            this.concepto = concepto;
            this.kmRecorridos = kmRecorridos;
            this.kmIncluidos = kmIncluidos;
            this.precioKm = precioKm;
            this.kmCobrados = getKmAdicionales();
        }

        public String getConcepto() { return concepto; }
        public int getKmRecorridos() { return kmRecorridos; }
        public int getKmIncluidos() { return kmIncluidos; }
        public int getKmAdicionales() { return Math.max(0, kmRecorridos - kmIncluidos); }
        public BigDecimal getPrecioKm() { return precioKm; }
        public BigDecimal getMontoCalculado() { return precioKm.multiply(BigDecimal.valueOf(getKmAdicionales())); }
        public DecisionKm getDecision() { return decision; }
        public int getKmCobrados() { return kmCobrados; }
        public String getMotivo() { return motivo; }
        public String getAprobadoPor() { return aprobadoPor; }
        public boolean isPendiente() { return decision == DecisionKm.PENDIENTE && getKmAdicionales() > 0; }

        void decidir(DecisionKm decision, int kmCobrados, String motivo, String usuario) {
            this.decision = decision;
            this.kmCobrados = kmCobrados;
            this.motivo = motivo;
            this.aprobadoPor = usuario;
        }
    }

    public record Repuesto(Long idRepuesto, String nombre, int cantidad, BigDecimal precioUnitario) {
        public BigDecimal total() { return precioUnitario.multiply(BigDecimal.valueOf(cantidad)); }
    }

    public record Evento(Instant momento, EtapaIncidente etapa, String detalle, String usuario) {
        private static final java.time.format.DateTimeFormatter HORA = java.time.format.DateTimeFormatter
                .ofPattern("dd/MM/yyyy HH:mm:ss").withZone(java.time.ZoneId.of("America/Costa_Rica"));

        public String hora() { return HORA.format(momento); }
    }

    private final Long idIncidente;
    private EtapaIncidente etapa = EtapaIncidente.INCIDENTE_REPORTADO;
    private boolean urgentePorGrua;
    private final List<Evento> bitacora = new ArrayList<>();

    private Long idUnidadTecnica;
    private String unidadTecnica;
    private String inspector;
    private Instant asignadaEn;
    private Integer odometroSalida;
    private Integer odometroLlegada;
    private String diagnostico;
    private Resultado resultado;
    private final List<Repuesto> repuestos = new ArrayList<>();
    private Kilometraje kmVisita;

    private Long idGrua;
    private String grua;
    private String operadorGrua;
    private Integer odometroCarga;
    private Integer odometroEntrega;
    private Kilometraje kmGrua;

    private Long idTaller;
    private String taller;
    private BigDecimal montoCotizacion;
    private Boolean cotizacionAprobada;
    private Integer diasHastaRetiro;

    private Instant gruaAsignadaEn;
    private boolean anticipoVisita;
    private boolean anticipoGrua;
    private boolean visitaDevuelta;
    private boolean gruaDevuelta;
    private boolean facturado;

    CasoSimulado(Long idIncidente) {
        this.idIncidente = idIncidente;
    }

    void registrar(EtapaIncidente nueva, String detalle, String usuario, Instant momento) {
        this.etapa = nueva;
        bitacora.add(new Evento(momento, nueva, detalle, usuario));
    }

    void anotar(String detalle, String usuario, Instant momento) {
        bitacora.add(new Evento(momento, etapa, detalle, usuario));
    }

    public Long getIdIncidente() { return idIncidente; }
    public EtapaIncidente getEtapa() { return etapa; }
    public boolean isUrgentePorGrua() { return urgentePorGrua; }
    void setUrgentePorGrua(boolean valor) { this.urgentePorGrua = valor; }
    public List<Evento> getBitacora() { return List.copyOf(bitacora); }

    public Long getIdUnidadTecnica() { return idUnidadTecnica; }
    public String getUnidadTecnica() { return unidadTecnica; }
    public String getInspector() { return inspector; }
    public Instant getAsignadaEn() { return asignadaEn; }
    void asignarUnidadTecnica(Long id, String unidad, String persona, Instant momento) {
        this.idUnidadTecnica = id;
        this.unidadTecnica = unidad;
        this.inspector = persona;
        this.asignadaEn = momento;
    }
    void liberarUnidadTecnica() { this.idUnidadTecnica = null; }

    public Integer getOdometroSalida() { return odometroSalida; }
    void setOdometroSalida(Integer valor) { this.odometroSalida = valor; }
    public Integer getOdometroLlegada() { return odometroLlegada; }
    void setOdometroLlegada(Integer valor) { this.odometroLlegada = valor; }
    public String getDiagnostico() { return diagnostico; }
    void setDiagnostico(String valor) { this.diagnostico = valor; }
    public Resultado getResultado() { return resultado; }
    void setResultado(Resultado valor) { this.resultado = valor; }
    public List<Repuesto> getRepuestos() { return List.copyOf(repuestos); }
    void agregarRepuesto(Repuesto repuesto) { repuestos.add(repuesto); }
    void quitarRepuesto(int indice) { if (indice >= 0 && indice < repuestos.size()) repuestos.remove(indice); }
    public Kilometraje getKmVisita() { return kmVisita; }
    void setKmVisita(Kilometraje valor) { this.kmVisita = valor; }

    public Long getIdGrua() { return idGrua; }
    public String getGrua() { return grua; }
    public String getOperadorGrua() { return operadorGrua; }
    public Instant getGruaAsignadaEn() { return gruaAsignadaEn; }
    void asignarGrua(Long id, String unidad, String persona, Instant momento) {
        this.idGrua = id;
        this.grua = unidad;
        this.operadorGrua = persona;
        this.gruaAsignadaEn = momento;
    }
    void liberarGrua() { this.idGrua = null; }
    public Integer getOdometroCarga() { return odometroCarga; }
    void setOdometroCarga(Integer valor) { this.odometroCarga = valor; }
    public Integer getOdometroEntrega() { return odometroEntrega; }
    void setOdometroEntrega(Integer valor) { this.odometroEntrega = valor; }
    public Kilometraje getKmGrua() { return kmGrua; }
    void setKmGrua(Kilometraje valor) { this.kmGrua = valor; }

    public Long getIdTaller() { return idTaller; }
    public String getTaller() { return taller; }
    void setTaller(Long id, String nombre) { this.idTaller = id; this.taller = nombre; }
    public BigDecimal getMontoCotizacion() { return montoCotizacion; }
    void setMontoCotizacion(BigDecimal valor) { this.montoCotizacion = valor; }
    public Boolean getCotizacionAprobada() { return cotizacionAprobada; }
    void setCotizacionAprobada(Boolean valor) { this.cotizacionAprobada = valor; }
    public Integer getDiasHastaRetiro() { return diasHastaRetiro; }
    void setDiasHastaRetiro(Integer valor) { this.diasHastaRetiro = valor; }

    public boolean isAnticipoVisita() { return anticipoVisita; }
    void setAnticipoVisita(boolean valor) { this.anticipoVisita = valor; }
    public boolean isAnticipoGrua() { return anticipoGrua; }
    void setAnticipoGrua(boolean valor) { this.anticipoGrua = valor; }
    public boolean isVisitaDevuelta() { return visitaDevuelta; }
    void setVisitaDevuelta(boolean valor) { this.visitaDevuelta = valor; }
    public boolean isGruaDevuelta() { return gruaDevuelta; }
    void setGruaDevuelta(boolean valor) { this.gruaDevuelta = valor; }

    /** Anticipo que la empresa retuvo al cancelarse el caso y que un reclamo podría devolver. */
    public boolean isAnticipoRetenido() {
        return etapa == EtapaIncidente.INCIDENTE_CANCELADO
                && ((anticipoGrua && !gruaDevuelta) || (anticipoVisita && !visitaDevuelta && odometroLlegada == null));
    }
    public boolean isFacturado() { return facturado; }
    void setFacturado(boolean valor) { this.facturado = valor; }

    /** Hay kilometraje adicional esperando la decisión de Despacho. */
    public boolean isKmPendiente() {
        return (kmVisita != null && kmVisita.isPendiente()) || (kmGrua != null && kmGrua.isPendiente());
    }
}
