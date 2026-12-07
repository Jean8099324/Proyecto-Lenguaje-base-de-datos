package com.rescatevial.repository;

import com.rescatevial.service.HistorialIncidente;
import com.rescatevial.service.ServicioGrua;
import com.rescatevial.service.TallerService;
import com.rescatevial.service.TecnicoAtencion;
import com.rescatevial.service.UnidadService;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Acciones del técnico sobre su inspección, con los procedimientos del paquete
 * Oracle:
 * Iniciar = FIDE_ESCOGER_UNIDAD_INSPECCION_SP + FIDE_INICIAR_DESPLAZAMIENTO_SP
 * (incidente 4 → 5, unidad 9 → 11);
 * Llegué = FIDE_CONFIRMAR_LLEGADA_INCIDENTE_SP + FIDE_INICIAR_INSPECCION_SP (5
 * → 6);
 * Finalizar = FIDE_FINALIZAR_INSPECCION_SP (6 → 13, unidad → 9, odómetro
 * final).
 * Se activa con rescatevial.inspecciones.real=true.
 *
 * Oracle guarda el odómetro final al finalizar; el de llegada se conserva en
 * memoria hasta entonces (si la aplicación
 * se reinicia, el formulario de finalizar lo vuelve a pedir). El taller de
 * destino (C y D) no tiene columna en Oracle:
 * queda en memoria para la bolsa de grúa, que sigue simulada.
 */
@Repository
@ConditionalOnProperty(name = "rescatevial.inspecciones.real", havingValue = "true")
public class TecnicoAtencionRepository implements TecnicoAtencion {
    private static final ZoneId COSTA_RICA = ZoneId.of("America/Costa_Rica");
    private static final DateTimeFormatter HORA = DateTimeFormatter.ofPattern("HH:mm:ss");
    /*
     * Resultado A/B/C/D de la aplicación → NOMBRE_RESULTADO de
     * FIDE_RESULTADOS_INSPECCIONES_TB.
     */
    private static final Map<String, String> RESULTADOS = Map.of(
            "A", "RESUELTO_EN_SITIO", "B", "SOLO_INSPECCION", "C", "CLIENTE_LLEVA_AL_TALLER", "D", "REQUIERE_GRUA");

    private final JdbcTemplate jdbc;
    private final AsignacionTecnicoRepository asignaciones;
    private final HistorialIncidente historial;
    private final UnidadService unidades;
    private final TallerService talleres;
    private final ServicioGrua servicioGrua;
    private final Map<Long, SalidaUnidad> salidas = new ConcurrentHashMap<>();
    private final Map<Long, LlegadaUnidad> llegadas = new ConcurrentHashMap<>();
    private final Map<Long, InspeccionFinalizada> finalizadas = new ConcurrentHashMap<>();

    public TecnicoAtencionRepository(JdbcTemplate jdbc, AsignacionTecnicoRepository asignaciones,
            HistorialIncidente historial, UnidadService unidades, TallerService talleres, ServicioGrua servicioGrua) {
        this.jdbc = jdbc;
        this.asignaciones = asignaciones;
        this.historial = historial;
        this.unidades = unidades;
        this.talleres = talleres;
        this.servicioGrua = servicioGrua;
    }

    @Override
    @Transactional
    public void registrarSalida(Long incidente, Long responsable, Long unidad, Long kilometrajeInicial) {
        if (unidad == null) {
            throw new IllegalArgumentException("Selecciona la unidad con la que sales.");
        }
        if (kilometrajeInicial == null || kilometrajeInicial < 0) {
            throw new IllegalArgumentException("El kilometraje inicial debe ser mayor o igual a cero.");
        }
        var inspeccion = inspeccionDe(incidente, responsable);
        try {
            if (inspeccion.unidad() == null) {
                OraclePackageSupport.call(jdbc, "FIDE_ESCOGER_UNIDAD_INSPECCION_SP",
                        new SqlParameter("P_ID_INSPECCION", Types.NUMERIC),
                        new SqlParameter("P_ID_UNIDAD", Types.NUMERIC))
                        .execute(new MapSqlParameterSource()
                                .addValue("P_ID_INSPECCION", inspeccion.id())
                                .addValue("P_ID_UNIDAD", unidad));
            } else if (!inspeccion.unidad().equals(unidad)) {
                throw new IllegalArgumentException(
                        "Esta inspección ya tiene la unidad " + nombreUnidad(inspeccion.unidad()) + ".");
            }
            OraclePackageSupport.call(jdbc, "FIDE_INICIAR_DESPLAZAMIENTO_SP",
                    new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                    new SqlParameter("P_ID_RESPONSABLE", Types.NUMERIC),
                    new SqlParameter("P_KILOMETRAJE_INICIAL", Types.NUMERIC))
                    .execute(new MapSqlParameterSource()
                            .addValue("P_ID_INCIDENTE", incidente)
                            .addValue("P_ID_RESPONSABLE", responsable)
                            .addValue("P_KILOMETRAJE_INICIAL", kilometrajeInicial));
        } catch (DataAccessException error) {
            throw OraclePackageSupport.errorDeNegocio(error);
        } finally {
            asignaciones.olvidar();
        }
        LocalDateTime ahora = LocalDateTime.now(COSTA_RICA);
        salidas.put(incidente, new SalidaUnidad(responsable, unidad, kilometrajeInicial, ahora.toLocalDate(),
                ahora.format(HORA), false));
        historial.registrar(incidente, "INICIADO", "Salió con " + nombreUnidad(unidad)
                + ", odómetro " + kilometrajeInicial + " km.");
    }

    @Override
    @Transactional
    public void registrarLlegada(Long incidente, Long responsable, Long kilometrajeFinal) {
        var inspeccion = inspeccionDe(incidente, responsable);
        SalidaUnidad salida = salida(incidente)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No hay una salida pendiente de llegada para este responsable."));
        if (kilometrajeFinal == null || kilometrajeFinal < salida.kilometrajeInicial()) {
            throw new IllegalArgumentException(
                    "El kilometraje final debe ser mayor o igual al inicial (" + salida.kilometrajeInicial() + ").");
        }
        try {
            OraclePackageSupport.call(jdbc, "FIDE_CONFIRMAR_LLEGADA_INCIDENTE_SP",
                    new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                    new SqlParameter("P_ID_RESPONSABLE", Types.NUMERIC))
                    .execute(new MapSqlParameterSource()
                            .addValue("P_ID_INCIDENTE", incidente)
                            .addValue("P_ID_RESPONSABLE", responsable));
            OraclePackageSupport.call(jdbc, "FIDE_INICIAR_INSPECCION_SP",
                    new SqlParameter("P_ID_INSPECCION", Types.NUMERIC))
                    .execute(new MapSqlParameterSource().addValue("P_ID_INSPECCION", inspeccion.id()));
        } catch (DataAccessException error) {
            throw OraclePackageSupport.errorDeNegocio(error);
        } finally {
            asignaciones.olvidar();
        }
        long recorridos = kilometrajeFinal - salida.kilometrajeInicial();
        long adicionales = Math.max(0, recorridos - KM_INCLUIDOS);
        LocalDateTime ahora = LocalDateTime.now(COSTA_RICA);
        llegadas.put(incidente, new LlegadaUnidad(kilometrajeFinal, recorridos, adicionales,
                adicionales * PRECIO_KILOMETRO, ahora.toLocalDate(), ahora.format(HORA), false));
        historial.registrar(incidente, "LLEGADA", "Llegó al sitio, odómetro " + kilometrajeFinal + " km ("
                + recorridos + " km recorridos" + (adicionales > 0 ? ", " + adicionales + " adicionales" : "") + ").");
    }

    @Override
    public Optional<LlegadaUnidad> llegada(Long incidente) {
        return Optional.ofNullable(llegadas.get(incidente));
    }

    /*
     * Salida guardada en el viaje de la unidad
     * (FIDE_OBTENER_HISTORIAL_UNIDAD_POR_ID_SP); en memoria si ya finalizó.
     */
    @Override
    public Optional<SalidaUnidad> salida(Long incidente) {
        var inspeccion = asignaciones.inspeccion(incidente).orElse(null);
        if (inspeccion == null || inspeccion.unidad() == null || inspeccion.historial() == null) {
            return Optional.ofNullable(salidas.get(incidente));
        }
        var filas = OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_HISTORIAL_UNIDAD_POR_ID_SP",
                new SqlParameter("P_ID_UNIDAD", Types.NUMERIC),
                new SqlParameter("P_ID_HISTORIAL", Types.NUMERIC),
                OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_UNIDAD", inspeccion.unidad())
                        .addValue("P_ID_HISTORIAL", inspeccion.historial())));
        if (filas.isEmpty() || !(filas.get(0).get("KILOMETRAJE_INICIAL") instanceof Number km)) {
            return Optional.empty();
        }
        var fila = filas.get(0);
        LocalDate fecha = fila.get("FECHA_SALIDA_UNIDAD") instanceof Timestamp t ? t.toLocalDateTime().toLocalDate()
                : fila.get("FECHA_SALIDA_UNIDAD") instanceof java.sql.Date d ? d.toLocalDate() : null;
        Object hora = fila.get("HORA_SALIDA_UNIDAD");
        var salida = new SalidaUnidad(inspeccion.tecnico(), inspeccion.unidad(), km.longValue(), fecha,
                hora == null ? "" : hora.toString(), false);
        salidas.put(incidente, salida);
        return Optional.of(salida);
    }

    @Override
    public Optional<Long> ultimaUnidad(Long responsable) {
        if (responsable == null)
            return Optional.empty();
        Object unidad = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withFunctionName("FIDE_OBTENER_ULTIMA_UNIDAD_INSPECTOR_FN")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlOutParameter("RESULTADO", Types.NUMERIC),
                        new SqlParameter("P_ID_INSPECTOR", Types.NUMERIC))
                .executeFunction(Object.class, new MapSqlParameterSource().addValue("P_ID_INSPECTOR", responsable));
        return unidad instanceof Number n ? Optional.of(n.longValue()) : Optional.empty();
    }

    /*
     * Oracle ya saca las unidades ocupadas de DISPONIBLE (9); las grúas siguen en
     * la simulación de grúa.
     */
    @Override
    public Set<Long> unidadesEnUso() {
        return servicioGrua.gruasEnUso();
    }

    @Override
    @Transactional
    public void finalizar(Long incidente, Long responsable, Finalizacion datos) {
        var inspeccion = inspeccionDe(incidente, responsable);
        String hallazgos = datos.hallazgos() == null ? "" : datos.hallazgos().trim();
        if (hallazgos.isEmpty() || hallazgos.length() > 2000) {
            throw new IllegalArgumentException("Escribe los hallazgos (máximo 2000 caracteres).");
        }
        String resultado = datos.resultado();
        if (resultado == null || !RESULTADOS.containsKey(resultado)) {
            throw new IllegalArgumentException("Selecciona el resultado de la inspección.");
        }
        boolean llevaTaller = Set.of("C", "D").contains(resultado);
        Long taller = llevaTaller ? datos.taller() : null;
        if (llevaTaller
                && (taller == null || talleres.disponibles(null).stream().noneMatch(t -> taller.equals(t.getId())))) {
            throw new IllegalArgumentException("Selecciona un taller activo.");
        }
        Long kilometrajeFinal = llegada(incidente).map(item -> item.kilometrajeFinal())
                .orElse(datos.kilometrajeFinal());
        if (kilometrajeFinal == null) {
            throw new IllegalArgumentException("Indica el kilometraje del odómetro al llegar.");
        }
        try {
            OraclePackageSupport.call(jdbc, "FIDE_FINALIZAR_INSPECCION_SP",
                    new SqlParameter("P_ID_INSPECCION", Types.NUMERIC),
                    new SqlParameter("P_HALLAZGOS", Types.VARCHAR),
                    new SqlParameter("P_ID_RESULTADO", Types.NUMERIC),
                    new SqlParameter("P_KILOMETRAJE_FINAL", Types.NUMERIC),
                    new SqlParameter("P_ID_TALLER", Types.NUMERIC))
                    .execute(new MapSqlParameterSource()
                            .addValue("P_ID_INSPECCION", inspeccion.id())
                            .addValue("P_HALLAZGOS", hallazgos)
                            .addValue("P_ID_RESULTADO", idResultado(resultado))
                            .addValue("P_KILOMETRAJE_FINAL", kilometrajeFinal)
                            .addValue("P_ID_TALLER", taller, Types.NUMERIC));
        } catch (DataAccessException error) {
            throw OraclePackageSupport.errorDeNegocio(error);
        } finally {
            asignaciones.olvidar();
        }
        LocalDateTime ahora = LocalDateTime.now(COSTA_RICA);
        var finalizada = new InspeccionFinalizada(incidente, hallazgos, resultado, taller, ahora.toLocalDate(),
                ahora.format(HORA), false);
        finalizadas.put(incidente, finalizada);
        historial.registrar(incidente, "FINALIZADO", "Resultado " + finalizada.etiquetaResultado()
                + (taller == null ? ""
                        : ". Taller: " + talleres.buscar(taller).map(t -> t.getNombreTaller()).orElse("#" + taller))
                + ". Hallazgos: " + hallazgos);
        if ("D".equals(resultado) && datos.solicitarGrua()) {
            servicioGrua.solicitar(incidente, taller);
        }
    }

    @Override
    public Optional<InspeccionFinalizada> finalizacion(Long incidente) {
        return Optional.ofNullable(finalizadas.get(incidente));
    }

    /*
     * La inspección vigente del incidente, de este técnico. Los incidentes del
     * flujo anterior no tienen inspección.
     */
    private AsignacionTecnicoRepository.Inspeccion inspeccionDe(Long incidente, Long responsable) {
        asignaciones.olvidar();
        return asignaciones.inspeccion(incidente)
                .filter(i -> i.tecnico().equals(responsable))
                .orElseThrow(() -> new IllegalArgumentException(
                        "Este incidente no tiene una inspección pendiente a tu nombre en Oracle."));
    }

    private long idResultado(String resultado) {
        Map<String, Long> porNombre = new HashMap<>();
        OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_RESULTADOS_INSPECCION_ACTIVAS_SP",
                OraclePackageSupport.cursor())
                .execute(OraclePackageSupport.parameters()))
                .forEach(fila -> {
                    if (fila.get("ID_RESULTADO") instanceof Number id && fila.get("NOMBRE_RESULTADO") != null) {
                        porNombre.put(fila.get("NOMBRE_RESULTADO").toString().trim().toUpperCase(), id.longValue());
                    }
                });
        Long id = porNombre.get(RESULTADOS.get(resultado));
        if (id == null) {
            throw new IllegalArgumentException(
                    "El resultado " + RESULTADOS.get(resultado) + " no está activo en Oracle.");
        }
        return id;
    }

    private String nombreUnidad(Long unidad) {
        return unidades.buscar(unidad).map(u -> u.getNombre()).orElse("Unidad #" + unidad);
    }
}
