package com.rescatevial.repository;

import com.rescatevial.domain.EvidenciaIncidente;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

@Repository
public class EvidenciaRepository {
    private static final ZoneId ZONA_COSTA_RICA = ZoneId.of("America/Costa_Rica");
    private static final DateTimeFormatter FECHA_FORMATO = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

    private final JdbcTemplate jdbc;

    public EvidenciaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long siguienteId(Long idIncidente) {
        var call = new SimpleJdbcCall(jdbc).withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_SIGUIENTE_ID_EVIDENCIA_INCIDENTE_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                        new SqlOutParameter("P_ID_EVIDENCIA", Types.NUMERIC));
        Map<String, Object> resultado = call.execute(new MapSqlParameterSource("P_ID_INCIDENTE", idIncidente));
        Number id = (Number) resultado.get("P_ID_EVIDENCIA");
        if (id == null) throw new IllegalStateException("Oracle no devolvió el siguiente ID de evidencia.");
        return id.longValue();
    }

    public void insertar(Long idIncidente, Long idEvidencia, String codigoAppwrite,
                         String nombreOriginal, String tipoMime, long tamanioBytes, long idEstado) {
        var call = new SimpleJdbcCall(jdbc).withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_INSERTAR_EVIDENCIA_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                        new SqlParameter("P_ID_EVIDENCIA", Types.NUMERIC),
                        new SqlParameter("P_CODIGO_APPWRITE", Types.VARCHAR),
                        new SqlParameter("P_NOMBRE_ARCHIVO_ORIGINAL", Types.VARCHAR),
                        new SqlParameter("P_TIPO_MIME", Types.VARCHAR),
                        new SqlParameter("P_TAMANIO_BYTES", Types.NUMERIC),
                        new SqlParameter("P_ID_ESTADO", Types.NUMERIC));
        call.execute(new MapSqlParameterSource()
                .addValue("P_ID_INCIDENTE", idIncidente, Types.NUMERIC)
                .addValue("P_ID_EVIDENCIA", idEvidencia, Types.NUMERIC)
                .addValue("P_CODIGO_APPWRITE", codigoAppwrite, Types.VARCHAR)
                .addValue("P_NOMBRE_ARCHIVO_ORIGINAL", nombreOriginal, Types.VARCHAR)
                .addValue("P_TIPO_MIME", tipoMime, Types.VARCHAR)
                .addValue("P_TAMANIO_BYTES", tamanioBytes, Types.NUMERIC)
                .addValue("P_ID_ESTADO", idEstado, Types.NUMERIC));
    }

    public List<EvidenciaIncidente> listarActivas(Long idIncidente) {
        var call = new SimpleJdbcCall(jdbc).withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_EVIDENCIAS_ACTIVAS_POR_ID_INCIDENTE_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR, (rs, row) -> {
                            Timestamp fecha = rs.getTimestamp("FECHA_CARGA");
                            long tamanio = rs.getLong("TAMANIO_BYTES");
                            return new EvidenciaIncidente(
                                    rs.getLong("ID_INCIDENTE"),
                                    rs.getLong("ID_EVIDENCIA"),
                                    rs.getString("CODIGO_APPWRITE"),
                                    rs.getString("NOMBRE_ARCHIVO_ORIGINAL"),
                                    rs.getString("TIPO_MIME"),
                                    rs.wasNull() ? null : tamanio,
                                    fecha == null ? "" : fecha.toInstant().atZone(ZONA_COSTA_RICA).format(FECHA_FORMATO),
                                    rs.getString("NOMBRE_ESTADO"));
                        }));
        Map<String, Object> resultado = call.execute(new MapSqlParameterSource("P_ID_INCIDENTE", idIncidente));
        @SuppressWarnings("unchecked")
        List<EvidenciaIncidente> filas = (List<EvidenciaIncidente>) resultado.get("P_RESULTADO");
        return filas == null ? List.of() : filas;
    }

    public void desactivar(Long idIncidente, Long idEvidencia) {
        var call = new SimpleJdbcCall(jdbc).withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_ELIMINAR_EVIDENCIA_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                        new SqlParameter("P_ID_EVIDENCIA", Types.NUMERIC));
        call.execute(new MapSqlParameterSource()
                .addValue("P_ID_INCIDENTE", idIncidente, Types.NUMERIC)
                .addValue("P_ID_EVIDENCIA", idEvidencia, Types.NUMERIC));
    }
}
