package com.rescatevial.repository;

import com.rescatevial.domain.Usuario;
import com.rescatevial.service.AsignacionTecnico;
import com.rescatevial.service.HistorialIncidente;
import com.rescatevial.service.UsuarioService;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Asignación incidente → técnico en Oracle (FIDE_INSPECCIONES_TB).
 * Escribe con FIDE_ASIGNAR_INSPECTOR_SP (incidente 3 → 4) y lee con FIDE_OBTENER_INSPECCIONES_INSPECTOR_SP,
 * que devuelve las inspecciones vigentes (sin FECHA_FIN) de un técnico en orden de atención.
 * Se activa con rescatevial.inspecciones.real=true.
 */
@Repository
@ConditionalOnProperty(name = "rescatevial.inspecciones.real", havingValue = "true")
public class AsignacionTecnicoRepository implements AsignacionTecnico {
    private static final ZoneId COSTA_RICA = ZoneId.of("America/Costa_Rica");
    private static final long ESTADO_ASIGNADO = 4L;
    /* Despacho pregunta por cada incidente: las inspecciones de todos los técnicos (~200 ms cada uno en Oracle) se
     * leen una vez cada 15 s. Con menos, la caché vencía a mitad de la página y se releía todo varias veces.
     * Lo hecho desde la aplicación la limpia al instante (olvidar); 15 s solo afecta cambios hechos fuera de ella. */
    private static final long VIGENCIA_CACHE_MS = 15000;

    private final JdbcTemplate jdbc;
    private final UsuarioService usuarios;
    private final HistorialIncidente historial;
    private final TransactionTemplate unaConexion;
    private volatile Map<Long, Inspeccion> cache;
    private volatile long cacheHasta;

    /**
     * Inspección vigente tal como la guarda Oracle. unidad/historial: la unidad que escogió el técnico y su viaje
     * en FIDE_HISTORIALES_UNIDADES_TB; inicio: FECHA_INICIO (inicio de la inspección en el sitio).
     */
    public record Inspeccion(long id, Long incidente, Long tecnico, LocalDateTime fechaAsignacion, String observaciones,
            Long unidad, Long historial, LocalDateTime inicio, Long estadoIncidente) {

        Asignacion comoAsignacion() {
            // Para la aplicación "iniciar" es salir hacia el incidente (estado 4 → 5). Oracle no guarda esa hora en la
            // inspección: si ya salió y aún no inicia la inspección, se usa la de asignación solo para marcarlo en atención.
            LocalDateTime salio = Long.valueOf(ESTADO_ASIGNADO).equals(estadoIncidente) ? null
                    : inicio != null ? inicio : fechaAsignacion;
            return new Asignacion(id, incidente, tecnico, null, fechaAsignacion, salio, null, observaciones, null, false);
        }
    }

    public AsignacionTecnicoRepository(JdbcTemplate jdbc, UsuarioService usuarios, HistorialIncidente historial,
                                       PlatformTransactionManager transacciones) {
        this.jdbc = jdbc;
        this.usuarios = usuarios;
        this.historial = historial;
        this.unaConexion = new TransactionTemplate(transacciones);
        this.unaConexion.setReadOnly(true);
    }

    /* taller: Oracle toma el taller del técnico de FIDE_PERSONAL_TB; el elegido en Despacho no se guarda. */
    @Override
    @Transactional
    public void asignar(Long incidente, Long tecnico, Long taller, String observaciones, String asignadoPor) {
        if (incidente == null || tecnico == null) {
            throw new IllegalArgumentException("Seleccione un incidente y un técnico válidos.");
        }
        String texto = observaciones == null || observaciones.isBlank() ? null : observaciones.trim();
        try {
            OraclePackageSupport.call(jdbc, "FIDE_ASIGNAR_INSPECTOR_SP",
                    new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                    new SqlParameter("P_ID_INSPECTOR", Types.NUMERIC),
                    new SqlParameter("P_OBSERVACIONES_DESPACHO", Types.VARCHAR))
                    .execute(new MapSqlParameterSource()
                            .addValue("P_ID_INCIDENTE", incidente)
                            .addValue("P_ID_INSPECTOR", tecnico)
                            .addValue("P_OBSERVACIONES_DESPACHO", texto));
        } catch (DataAccessException error) {
            throw OraclePackageSupport.errorDeNegocio(error);
        } finally {
            olvidar();
        }
        historial.registrar(incidente, "ASIGNADO", "Asignado a " + nombre(tecnico)
                + (texto == null ? "." : ". Indicaciones: " + texto));
    }

    @Override
    public Optional<Asignacion> asignacion(Long incidente) {
        return inspeccion(incidente).map(Inspeccion::comoAsignacion);
    }

    @Override
    public List<Asignacion> asignacionesDe(Long tecnico) {
        return todas().values().stream()
                .filter(i -> i.tecnico().equals(tecnico))
                .sorted(Comparator.comparing(Inspeccion::fechaAsignacion).thenComparingLong(Inspeccion::id))
                .map(Inspeccion::comoAsignacion)
                .toList();
    }

    /* En Oracle lo registra FIDE_INICIAR_DESPLAZAMIENTO_SP. */
    @Override
    public void marcarInicio(Long incidente) {
        olvidar();
    }

    /* En Oracle lo registra FIDE_FINALIZAR_INSPECCION_SP (FECHA_FIN). */
    @Override
    public void marcarFin(Long incidente) {
        olvidar();
    }

    /** Inspección vigente del incidente (sin finalizar), si la hay. */
    public Optional<Inspeccion> inspeccion(Long incidente) {
        return incidente == null ? Optional.empty() : Optional.ofNullable(todas().get(incidente));
    }

    /** Lo hecho por el técnico cambia las inspecciones: la siguiente lectura va a Oracle. */
    public void olvidar() {
        cache = null;
    }

    private Map<Long, Inspeccion> todas() {
        Map<Long, Inspeccion> actual = cache;
        if (actual != null && System.currentTimeMillis() < cacheHasta) {
            return actual;
        }
        // Una sola conexión para todos los técnicos: cada conexión nueva suma viajes a Oracle (auditoría).
        Map<Long, Inspeccion> nuevo = unaConexion.execute(estado -> {
            Map<Long, Inspeccion> leidas = new HashMap<>();
            for (Usuario tecnico : usuarios.tecnicosActivos()) {
                for (Inspeccion i : deTecnico(tecnico.getId())) {
                    leidas.put(i.incidente(), i);
                }
            }
            return leidas;
        });
        cache = nuevo;
        cacheHasta = System.currentTimeMillis() + VIGENCIA_CACHE_MS;
        return nuevo;
    }

    private List<Inspeccion> deTecnico(Long tecnico) {
        List<Inspeccion> lista = new ArrayList<>();
        OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_INSPECCIONES_INSPECTOR_SP",
                        new SqlParameter("P_ID_INSPECTOR", Types.NUMERIC),
                        OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource().addValue("P_ID_INSPECTOR", tecnico)))
                .forEach(fila -> lista.add(new Inspeccion(
                        numero(fila.get("ID_INSPECCION")),
                        numeroONulo(fila.get("ID_INCIDENTE")),
                        tecnico,
                        fecha(fila.get("FECHA_ASIGNACION")),
                        fila.get("OBSERVACIONES_DESPACHO") == null ? null : fila.get("OBSERVACIONES_DESPACHO").toString(),
                        numeroONulo(fila.get("ID_UNIDAD")),
                        numeroONulo(fila.get("ID_HISTORIAL")),
                        fecha(fila.get("FECHA_INICIO")),
                        numeroONulo(fila.get("ID_ESTADO")))));
        return lista;
    }

    private String nombre(Long tecnico) {
        return usuarios.getUsuarioPorId(tecnico)
                .map(u -> (u.getNombre() + " " + (u.getPrimerApellido() == null ? "" : u.getPrimerApellido())).trim())
                .orElse("técnico #" + tecnico);
    }

    private static long numero(Object valor) {
        return valor instanceof Number n ? n.longValue() : 0L;
    }

    private static Long numeroONulo(Object valor) {
        return valor instanceof Number n ? n.longValue() : null;
    }

    /* Las columnas son TIMESTAMP WITH TIME ZONE: se muestran en hora de Costa Rica. */
    private static LocalDateTime fecha(Object valor) {
        if (valor instanceof Timestamp t) return LocalDateTime.ofInstant(t.toInstant(), COSTA_RICA);
        if (valor instanceof java.time.OffsetDateTime o) return o.atZoneSameInstant(COSTA_RICA).toLocalDateTime();
        if (valor instanceof LocalDateTime l) return l;
        return null;
    }
}
