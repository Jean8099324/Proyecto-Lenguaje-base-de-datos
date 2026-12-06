package com.rescatevial.repository;

import java.sql.Date;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Módulo 13: SOLO CONSULTAS. Todas las lecturas usan FIDE_HISTORIAL_PCK en Oracle. */
@Repository
@Transactional(readOnly = true)
public class HistorialConsultaRepository {
    private static final String PAQUETE = "FIDE_HISTORIAL_PCK";
    private final JdbcTemplate jdbc;

    public HistorialConsultaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record Pagina(List<Map<String, Object>> incidentes, int total, int actual, int paginas) {}

    public Pagina buscar(String busqueda, String estado, LocalDate desde, LocalDate hasta, int pagina) {
        int numero = Math.max(1, pagina);
        int tamanio = 10;
        var salida = llamada("FIDE_HIST_LISTAR_SP",
                new SqlParameter("P_BUSQUEDA", Types.VARCHAR),
                new SqlParameter("P_ESTADO", Types.VARCHAR),
                new SqlParameter("P_DESDE", Types.DATE),
                new SqlParameter("P_HASTA", Types.DATE),
                new SqlParameter("P_PAGINA", Types.NUMERIC),
                new SqlParameter("P_TAMANIO", Types.NUMERIC),
                new SqlOutParameter("P_TOTAL", Types.NUMERIC),
                OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource()
                        .addValue("P_BUSQUEDA", limpio(busqueda))
                        .addValue("P_ESTADO", limpio(estado))
                        .addValue("P_DESDE", fecha(desde), Types.DATE)
                        .addValue("P_HASTA", fecha(hasta), Types.DATE)
                        .addValue("P_PAGINA", numero)
                        .addValue("P_TAMANIO", tamanio));
        int total = salida.get("P_TOTAL") instanceof Number n ? n.intValue() : 0;
        int paginas = Math.max(1, (total + tamanio - 1) / tamanio);
        return new Pagina(OraclePackageSupport.rows(salida), total, numero, paginas);
    }

    public Map<String, Object> detalle(long incidente) {
        return consulta("FIDE_HIST_DETALLE_SP", incidente).stream().findFirst().orElse(null);
    }

    public List<Map<String, Object>> eventos(long id) { return consulta("FIDE_HIST_EVENTOS_SP", id); }
    public List<Map<String, Object>> recursos(long id) { return consulta("FIDE_HIST_RECURSOS_SP", id); }
    public List<Map<String, Object>> servicios(long id) { return consulta("FIDE_HIST_SERVICIOS_SP", id); }
    public List<Map<String, Object>> reparaciones(long id) { return consulta("FIDE_HIST_REPARACIONES_SP", id); }
    public List<Map<String, Object>> repuestos(long id) { return consulta("FIDE_HIST_REPUESTOS_SP", id); }
    public List<Map<String, Object>> movimientos(long id) { return consulta("FIDE_HIST_MOVIMIENTOS_SP", id); }
    public List<Map<String, Object>> evidencias(long id) { return consulta("FIDE_HIST_EVIDENCIAS_SP", id); }
    public List<Map<String, Object>> proformas(long id) { return consulta("FIDE_HIST_PROFORMAS_SP", id); }
    public List<Map<String, Object>> facturas(long id) { return consulta("FIDE_HIST_FACTURAS_SP", id); }
    public List<Map<String, Object>> pagos(long id) { return consulta("FIDE_HIST_PAGOS_SP", id); }
    public List<Map<String, Object>> transacciones(long id) { return consulta("FIDE_HIST_TRANSACCIONES_SP", id); }

    private List<Map<String, Object>> consulta(String procedimiento, long id) {
        if (id <= 0) throw new IllegalArgumentException("Incidente inválido.");
        return OraclePackageSupport.rows(llamada(procedimiento,
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC), OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource("P_ID_INCIDENTE", id)));
    }

    private SimpleJdbcCall llamada(String procedimiento, SqlParameter... parametros) {
        return new SimpleJdbcCall(jdbc)
                .withCatalogName(PAQUETE)
                .withProcedureName(procedimiento)
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(parametros);
    }

    private static Date fecha(LocalDate value) { return value == null ? null : Date.valueOf(value); }
    private static String limpio(String value) {
        if (value == null || value.isBlank()) return null;
        return value.trim().substring(0, Math.min(100, value.trim().length()));
    }
}
