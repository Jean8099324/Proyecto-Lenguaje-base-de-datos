package com.rescatevial.simulacion;

import static com.rescatevial.simulacion.EtapaIncidente.*;

import com.rescatevial.simulacion.CasoSimulado.DecisionKm;
import com.rescatevial.simulacion.CasoSimulado.Kilometraje;
import com.rescatevial.simulacion.CasoSimulado.Resultado;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

/**
 * SIMULACIÓN DEL MÓDULO DE INSPECCIONES.
 * Lleva el avance de cada incidente en memoria y aplica las reglas de la guía
 * (transiciones, anticipo, kilometraje aprobado por Despacho, almacenaje, IVA).
 * No escribe en la base de datos. Se elimina cuando el paquete Oracle implemente el módulo.
 */
@Service
public class SimulacionInspeccionService {
    private final Map<Long, CasoSimulado> casos = new ConcurrentHashMap<>();
    private final Clock reloj;

    @Autowired
    public SimulacionInspeccionService() {
        this(Clock.systemDefaultZone());
    }

    SimulacionInspeccionService(Clock reloj) {
        this.reloj = reloj;
    }

    public Optional<CasoSimulado> caso(Long idIncidente) {
        return Optional.ofNullable(casos.get(idIncidente));
    }

    public Collection<CasoSimulado> casos() {
        return casos.values();
    }

    public CasoSimulado iniciar(Long idIncidente, String usuario) {
        return casos.computeIfAbsent(idIncidente, id -> {
            CasoSimulado caso = new CasoSimulado(id);
            caso.anotar("Inicio de la simulación", usuario, ahora());
            return caso;
        });
    }

    public void reiniciar(Long idIncidente) {
        casos.remove(idIncidente);
    }

    public void reiniciarTodo() {
        casos.clear();
    }

    /** Unidades ocupadas por la simulación; Despacho no puede volver a asignarlas. */
    public boolean unidadOcupada(Long idUnidad) {
        return idUnidad != null && casos.values().stream().anyMatch(c ->
                idUnidad.equals(c.getIdUnidadTecnica()) || idUnidad.equals(c.getIdGrua()));
    }

    // ----- Despacho -----

    public void asignarUnidadTecnica(Long id, Long idUnidad, String unidad, String inspector, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, UNIDAD_TECNICA_ASIGNADA);
            if (caso.isUrgentePorGrua()) {
                throw new IllegalStateException("El caso ya fue inspeccionado y requiere grúa: asigne una grúa.");
            }
            validarUnidadLibre(idUnidad);
            caso.asignarUnidadTecnica(idUnidad, unidad, inspector, ahora());
            caso.setAnticipoVisita(true);
            caso.registrar(UNIDAD_TECNICA_ASIGNADA, unidad + " · " + inspector
                    + ". Se cobra el anticipo de la visita técnica.", usuario, ahora());
        }
    }

    public void decidirKilometraje(Long id, String cual, DecisionKm decision, Integer km, String motivo, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            Kilometraje cargo = "grua".equals(cual) ? caso.getKmGrua() : caso.getKmVisita();
            if (cargo == null || !cargo.isPendiente()) {
                throw new IllegalStateException("No hay kilometraje pendiente de aprobar.");
            }
            int cobrados = switch (decision) {
                case APROBADO -> cargo.getKmAdicionales();
                case EXONERADO -> 0;
                case AJUSTADO -> {
                    if (km == null || km < 0 || km >= cargo.getKmAdicionales()) {
                        throw new IllegalArgumentException("Al ajustar, los km cobrados deben ser menores que "
                                + cargo.getKmAdicionales() + ".");
                    }
                    yield km;
                }
                case PENDIENTE -> throw new IllegalArgumentException("Elija aprobar, ajustar o exonerar.");
            };
            if (decision != DecisionKm.APROBADO && (motivo == null || motivo.isBlank())) {
                throw new IllegalArgumentException("Indique el motivo del ajuste o de la exoneración.");
            }
            cargo.decidir(decision, cobrados, motivo == null ? null : motivo.trim(), usuario);
            caso.anotar(cargo.getConcepto() + ": " + decision.name().toLowerCase() + " (" + cobrados + " km cobrados)",
                    usuario, ahora());
        }
    }

    // ----- Inspector -----

    public void salir(Long id, Integer odometro, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, UNIDAD_TECNICA_EN_CAMINO);
            caso.setOdometroSalida(odometroValido(odometro));
            caso.registrar(UNIDAD_TECNICA_EN_CAMINO, "Odómetro de salida: " + odometro + " km", usuario, ahora());
        }
    }

    public void llegar(Long id, Integer odometro, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, INSPECCION_EN_PROCESO);
            int llegada = odometroValido(odometro);
            if (llegada < caso.getOdometroSalida()) {
                throw new IllegalArgumentException("El odómetro de llegada no puede ser menor que el de salida.");
            }
            caso.setOdometroLlegada(llegada);
            caso.registrar(INSPECCION_EN_PROCESO, "Recorrido: " + (llegada - caso.getOdometroSalida()) + " km",
                    usuario, ahora());
        }
    }

    public void agregarRepuesto(Long id, Long idRepuesto, String nombre, BigDecimal precio, Integer cantidad, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            if (caso.getEtapa() != INSPECCION_EN_PROCESO) {
                throw new IllegalStateException("Los repuestos se registran durante la inspección.");
            }
            if (cantidad == null || cantidad <= 0) throw new IllegalArgumentException("La cantidad debe ser mayor a cero.");
            if (precio == null || precio.signum() < 0) throw new IllegalArgumentException("El repuesto no tiene precio válido.");
            caso.agregarRepuesto(new CasoSimulado.Repuesto(idRepuesto, nombre, cantidad, precio));
            caso.anotar("Repuesto instalado: " + cantidad + " × " + nombre + " (salida directa de inventario)",
                    usuario, ahora());
        }
    }

    public void quitarRepuesto(Long id, int indice, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            if (caso.getEtapa() != INSPECCION_EN_PROCESO) {
                throw new IllegalStateException("Los repuestos solo se corrigen durante la inspección.");
            }
            caso.quitarRepuesto(indice);
        }
    }

    public void finalizarInspeccion(Long id, String diagnostico, Resultado resultado, Long idTaller, String taller, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, INSPECCION_FINALIZADA);
            if (diagnostico == null || diagnostico.isBlank()) throw new IllegalArgumentException("Escriba el diagnóstico.");
            if (resultado == null) throw new IllegalArgumentException("Indique el resultado de la inspección.");
            boolean vaAlTaller = resultado == Resultado.CLIENTE_AL_TALLER || resultado == Resultado.REQUIERE_GRUA;
            if (vaAlTaller && idTaller == null) throw new IllegalArgumentException("Seleccione el taller de destino.");
            caso.setDiagnostico(diagnostico.trim());
            caso.setResultado(resultado);
            if (vaAlTaller) caso.setTaller(idTaller, taller);
            caso.setKmVisita(new Kilometraje("Kilometraje adicional · unidad técnica",
                    caso.getOdometroLlegada() - caso.getOdometroSalida(),
                    TarifasSimuladas.VISITA_KM_INCLUIDOS, TarifasSimuladas.VISITA_PRECIO_KM));
            caso.liberarUnidadTecnica();
            caso.registrar(INSPECCION_FINALIZADA, textoResultado(resultado) + ". La unidad técnica queda disponible.",
                    usuario, ahora());
            if (resultado == Resultado.CLIENTE_AL_TALLER) {
                caso.registrar(CLIENTE_TRASLADANDO_VEHICULO, "El cliente lleva el vehículo a " + taller, usuario, ahora());
            }
        }
    }

    public void asignarGrua(Long id, Long idGrua, String grua, String operador, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            if (caso.getResultado() != Resultado.REQUIERE_GRUA) {
                throw new IllegalStateException("La grúa se asigna cuando la inspección determina que se requiere.");
            }
            exigir(caso, GRUA_ASIGNADA);
            validarUnidadLibre(idGrua);
            caso.asignarGrua(idGrua, grua, operador, ahora());
            caso.setUrgentePorGrua(false);
            caso.setAnticipoGrua(true);
            caso.registrar(GRUA_ASIGNADA, grua + " · " + operador + ". Se cobra el anticipo del servicio de grúa.",
                    usuario, ahora());
        }
    }

    /** No hay grúa disponible: el caso vuelve a la cola de Despacho como urgente. */
    public void sinGruaDisponible(Long id, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            if (caso.getResultado() != Resultado.REQUIERE_GRUA) throw new IllegalStateException("El caso no requiere grúa.");
            exigir(caso, INCIDENTE_REPORTADO);
            caso.setUrgentePorGrua(true);
            caso.registrar(INCIDENTE_REPORTADO, "Sin grúa disponible: vuelve a Despacho como URGENTE "
                    + "(requiere grúa · inspección realizada).", usuario, ahora());
        }
    }

    // ----- Operador de grúa -----

    public void gruaSalir(Long id, String usuario) {
        avanzar(id, GRUA_EN_CAMINO, "La grúa sale hacia el incidente", usuario);
    }

    public void gruaLlegar(Long id, String usuario) {
        avanzar(id, GRUA_CARGANDO_VEHICULO, "La grúa llegó y carga el vehículo", usuario);
    }

    public void gruaCargado(Long id, Integer odometro, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, GRUA_TRASLADANDO_VEHICULO);
            caso.setOdometroCarga(odometroValido(odometro));
            caso.registrar(GRUA_TRASLADANDO_VEHICULO, "Vehículo cargado. Odómetro: " + odometro + " km. Destino: "
                    + caso.getTaller(), usuario, ahora());
        }
    }

    // ----- Taller -----

    public void recibirVehiculo(Long id, Integer odometroEntrega, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, TALLER_RECEPCION_DE_VEHICULO);
            String detalle = "Vehículo recibido en " + caso.getTaller();
            if (caso.getEtapa() == GRUA_TRASLADANDO_VEHICULO) {
                int entrega = odometroValido(odometroEntrega);
                if (entrega < caso.getOdometroCarga()) {
                    throw new IllegalArgumentException("El odómetro de entrega no puede ser menor que el de carga.");
                }
                caso.setOdometroEntrega(entrega);
                caso.setKmGrua(new Kilometraje("Kilometraje adicional · grúa", entrega - caso.getOdometroCarga(),
                        TarifasSimuladas.GRUA_KM_INCLUIDOS, TarifasSimuladas.GRUA_PRECIO_KM));
                caso.liberarGrua();
                detalle += ". Traslado: " + (entrega - caso.getOdometroCarga()) + " km; la grúa queda disponible.";
            }
            caso.registrar(TALLER_RECEPCION_DE_VEHICULO, detalle, usuario, ahora());
        }
    }

    public void revisar(Long id, String usuario) {
        avanzar(id, TALLER_REVISANDO_VEHICULO, "Revisión en taller iniciada", usuario);
    }

    public void cotizar(Long id, BigDecimal monto, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, TALLER_GENERANDO_COTIZACION);
            if (monto == null || monto.signum() <= 0) throw new IllegalArgumentException("El monto debe ser mayor a cero.");
            caso.setMontoCotizacion(monto);
            caso.registrar(TALLER_GENERANDO_COTIZACION, "Cotización enviada al cliente", usuario, ahora());
        }
    }

    public void decidirCotizacion(Long id, boolean aprobada, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            EtapaIncidente destino = aprobada ? TALLER_REPARANDO : TALLER_ATENCION_FINALIZADA;
            exigir(caso, destino);
            caso.setCotizacionAprobada(aprobada);
            caso.registrar(destino, aprobada ? "El cliente aprobó la cotización"
                    : "El cliente rechazó la cotización: se cobra la revisión. Empieza a contar el almacenaje.",
                    usuario, ahora());
        }
    }

    public void terminarReparacion(Long id, String usuario) {
        avanzar(id, TALLER_ATENCION_FINALIZADA, "Reparación terminada. Empieza a contar el almacenaje.", usuario);
    }

    // ----- Cierre -----

    /** Casos A y B: facturación emite la factura complementaria y cierra el incidente. */
    public void emitirFactura(Long id, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            if (caso.getEtapa() != INSPECCION_FINALIZADA
                    || (caso.getResultado() != Resultado.RESUELTO_EN_SITIO && caso.getResultado() != Resultado.SOLO_INSPECCION)) {
                throw new IllegalStateException("Solo se factura así un caso resuelto en el sitio o cerrado con la inspección.");
            }
            cerrar(caso, "Factura emitida", usuario);
        }
    }

    /** El cliente retira el vehículo del taller y paga. */
    public void entregarVehiculo(Long id, Integer diasHastaRetiro, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, INCIDENTE_FINALIZADO);
            if (diasHastaRetiro == null || diasHastaRetiro < 0) {
                throw new IllegalArgumentException("Indique cuántos días tardó el cliente en retirar el vehículo.");
            }
            if (caso.isKmPendiente()) {
                throw new IllegalStateException("Despacho debe aprobar, ajustar o exonerar el kilometraje antes de facturar.");
            }
            caso.setDiasHastaRetiro(diasHastaRetiro);
            cerrar(caso, "Vehículo entregado al cliente " + diasHastaRetiro + " días después de terminar", usuario);
        }
    }

    public void cancelar(Long id, String motivo, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, INCIDENTE_CANCELADO);
            if (motivo == null || motivo.isBlank()) throw new IllegalArgumentException("Indique el motivo de la cancelación.");
            String detalle = "Cancelado: " + motivo.trim();
            // Solo se puede devolver el anticipo del servicio que todavía no se prestó.
            // Si la inspección ya ocurrió, la visita técnica se cobra siempre.
            Instant asignacion = caso.getEtapa() == GRUA_ASIGNADA ? caso.getGruaAsignadaEn()
                    : caso.getOdometroLlegada() == null ? caso.getAsignadaEn() : null;
            if (asignacion != null) {
                if (dentroDelPeriodoSinCosto(asignacion)) {
                    if (caso.getEtapa() == GRUA_ASIGNADA) caso.setGruaDevuelta(true); else caso.setVisitaDevuelta(true);
                    detalle += ". Dentro de los 5 minutos: devolución automática del anticipo.";
                } else {
                    detalle += ". Fuera de los 5 minutos: la empresa retiene el anticipo; el cliente puede reclamar por correo.";
                }
            }
            caso.liberarUnidadTecnica();
            caso.liberarGrua();
            caso.registrar(INCIDENTE_CANCELADO, detalle, usuario, ahora());
        }
    }

    /** Un reclamo aceptado por el administrador devuelve el anticipo retenido. */
    public void aceptarReclamo(Long id, String motivo, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            if (!caso.isAnticipoRetenido()) throw new IllegalStateException("No hay anticipo retenido que devolver.");
            if (motivo == null || motivo.isBlank()) throw new IllegalArgumentException("Indique el motivo de la devolución.");
            if (caso.isAnticipoGrua() && !caso.isGruaDevuelta()) caso.setGruaDevuelta(true); else caso.setVisitaDevuelta(true);
            caso.anotar("Reclamo aceptado, anticipo devuelto: " + motivo.trim(), usuario, ahora());
        }
    }

    private boolean dentroDelPeriodoSinCosto(Instant asignacion) {
        return Duration.between(asignacion, ahora()).compareTo(TarifasSimuladas.CANCELACION_SIN_COSTO) <= 0;
    }

    // ----- Cargos -----

    public ResumenCargos cargos(CasoSimulado caso) {
        List<ResumenCargos.Grupo> grupos = new ArrayList<>();

        List<ResumenCargos.Linea> anticipo = new ArrayList<>();
        if (caso.isAnticipoVisita()) {
            anticipo.add(anticipo("Visita técnica (incluye " + TarifasSimuladas.VISITA_KM_INCLUIDOS + " km)",
                    TarifasSimuladas.VISITA_TECNICA_BASE, caso.isVisitaDevuelta()));
        }
        if (caso.isAnticipoGrua()) {
            anticipo.add(anticipo("Servicio de grúa (incluye " + TarifasSimuladas.GRUA_KM_INCLUIDOS + " km)",
                    TarifasSimuladas.GRUA_BASE, caso.isGruaDevuelta()));
        }
        if (!anticipo.isEmpty()) {
            grupos.add(new ResumenCargos.Grupo("Anticipo", "Se cobra al asignar cada servicio.", anticipo));
        }

        List<ResumenCargos.Linea> asistencia = new ArrayList<>();
        agregarKilometraje(asistencia, caso.getKmVisita());
        caso.getRepuestos().forEach(r -> asistencia.add(new ResumenCargos.Linea("Repuesto: " + r.nombre(),
                String.valueOf(r.cantidad()), r.precioUnitario(), r.total(), false)));
        agregarKilometraje(asistencia, caso.getKmGrua());
        if (!asistencia.isEmpty()) {
            grupos.add(new ResumenCargos.Grupo("Complementaria de asistencia",
                    "Kilometraje aprobado por Despacho y repuestos instalados.", asistencia));
        }

        List<ResumenCargos.Linea> taller = new ArrayList<>();
        if (llego(caso, TALLER_ATENCION_FINALIZADA)) {
            taller.add(linea("Revisión en taller", 1, TarifasSimuladas.REVISION_TALLER));
            if (Boolean.TRUE.equals(caso.getCotizacionAprobada()) && caso.getMontoCotizacion() != null) {
                taller.add(linea("Reparación según cotización aprobada", 1, caso.getMontoCotizacion()));
            }
            if (caso.getDiasHastaRetiro() != null) {
                int dias = Math.max(0, caso.getDiasHastaRetiro() - TarifasSimuladas.ALMACENAJE_DIAS_GRACIA);
                if (dias > 0) {
                    taller.add(new ResumenCargos.Linea("Almacenaje (" + TarifasSimuladas.ALMACENAJE_DIAS_GRACIA
                            + " días de gracia)", dias + " días", TarifasSimuladas.ALMACENAJE_POR_DIA,
                            TarifasSimuladas.ALMACENAJE_POR_DIA.multiply(BigDecimal.valueOf(dias)), false));
                }
            }
            grupos.add(new ResumenCargos.Grupo("Taller", "Revisión, reparación y almacenaje.", taller));
        }
        return new ResumenCargos(grupos);
    }

    private static void agregarKilometraje(List<ResumenCargos.Linea> lineas, Kilometraje km) {
        if (km == null || km.getKmAdicionales() == 0) return;
        if (km.isPendiente()) {
            lineas.add(new ResumenCargos.Linea(km.getConcepto() + " · por aprobar", km.getKmAdicionales() + " km",
                    km.getPrecioKm(), km.getMontoCalculado(), true));
        } else if (km.getKmCobrados() > 0) {
            lineas.add(new ResumenCargos.Linea(km.getConcepto(), km.getKmCobrados() + " km", km.getPrecioKm(),
                    km.getPrecioKm().multiply(BigDecimal.valueOf(km.getKmCobrados())), false));
        }
    }

    private static ResumenCargos.Linea anticipo(String descripcion, BigDecimal precio, boolean devuelto) {
        return new ResumenCargos.Linea(devuelto ? descripcion + " · devuelto" : descripcion, "1", precio, precio, devuelto);
    }

    private static ResumenCargos.Linea linea(String descripcion, int cantidad, BigDecimal precio) {
        return new ResumenCargos.Linea(descripcion, String.valueOf(cantidad), precio,
                precio.multiply(BigDecimal.valueOf(cantidad)), false);
    }

    private static boolean llego(CasoSimulado caso, EtapaIncidente etapa) {
        return caso.getBitacora().stream().anyMatch(e -> e.etapa() == etapa);
    }

    // ----- Apoyo -----

    private void cerrar(CasoSimulado caso, String detalle, String usuario) {
        if (caso.isKmPendiente()) {
            throw new IllegalStateException("Despacho debe aprobar, ajustar o exonerar el kilometraje antes de facturar.");
        }
        exigir(caso, INCIDENTE_FINALIZADO);
        caso.setFacturado(true);
        caso.registrar(INCIDENTE_FINALIZADO, detalle + ". Incidente cerrado.", usuario, ahora());
    }

    private void avanzar(Long id, EtapaIncidente destino, String detalle, String usuario) {
        CasoSimulado caso = obtener(id);
        synchronized (caso) {
            exigir(caso, destino);
            caso.registrar(destino, detalle, usuario, ahora());
        }
    }

    /** Equivale a la validación de transiciones que hará la base de datos. */
    private static void exigir(CasoSimulado caso, EtapaIncidente destino) {
        if (!caso.getEtapa().puedePasarA(destino)) {
            throw new IllegalStateException("No se puede pasar de " + caso.getEtapa().name() + " a " + destino.name() + ".");
        }
    }

    private void validarUnidadLibre(Long idUnidad) {
        if (idUnidad == null) throw new IllegalArgumentException("Seleccione la unidad.");
        if (unidadOcupada(idUnidad)) throw new IllegalStateException("La unidad ya atiende otro incidente.");
    }

    private static int odometroValido(Integer odometro) {
        if (odometro == null || odometro < 0) throw new IllegalArgumentException("Indique la lectura del odómetro.");
        return odometro;
    }

    private CasoSimulado obtener(Long id) {
        CasoSimulado caso = casos.get(id);
        if (caso == null) throw new IllegalStateException("Inicie la simulación de este incidente.");
        return caso;
    }

    private Instant ahora() {
        return reloj.instant();
    }

    private static String textoResultado(Resultado resultado) {
        return switch (resultado) {
            case RESUELTO_EN_SITIO -> "Resuelto en el sitio";
            case SOLO_INSPECCION -> "No se resolvió; el cliente paga solo la inspección";
            case CLIENTE_AL_TALLER -> "El cliente lleva el vehículo al taller por sus medios";
            case REQUIERE_GRUA -> "Requiere grúa";
        };
    }
}
