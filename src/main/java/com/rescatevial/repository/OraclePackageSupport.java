package com.rescatevial.repository;

import java.sql.Types;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.ColumnMapRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;

final class OraclePackageSupport {
    /** Paquete PL/SQL de la base de datos: todo acceso a datos pasa por sus procedimientos. */
    static final String PAQUETE_ORACLE_RESCATE_VIAL = "FIDE_PROYECTO_FINAL_RESCATE_VIAL_CR_PCK";

    private OraclePackageSupport() {
    }

    static SimpleJdbcCall call(JdbcTemplate jdbc, String procedure, SqlParameter... parameters) {
        return new SimpleJdbcCall(jdbc)
                .withCatalogName(PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName(procedure)
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(parameters);
    }

    static SqlOutParameter cursor() {
        return new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR, new ColumnMapRowMapper());
    }

    @SuppressWarnings("unchecked")
    static List<Map<String, Object>> rows(Map<String, Object> result) {
        Object cursor = result.get("P_RESULTADO");
        return cursor instanceof List<?> ? (List<Map<String, Object>>) cursor : Collections.emptyList();
    }

    static MapSqlParameterSource parameters() {
        return new MapSqlParameterSource();
    }

    /**
     * Error de regla del paquete (RAISE_APPLICATION_ERROR -20000…-20999) como mensaje para la persona, p. ej.
     * "ORA-20802: EL INCIDENTE DEBE DE ESTAR REPORTADO" → "El incidente debe de estar reportado.".
     * Otros errores de Oracle se devuelven tal cual.
     */
    static RuntimeException errorDeNegocio(org.springframework.dao.DataAccessException error) {
        Throwable causa = error;
        while (causa != null) {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("ORA-20\\d{3}: ([^\\n]+)")
                    .matcher(String.valueOf(causa.getMessage()));
            if (m.find()) {
                String texto = m.group(1).trim().toLowerCase(java.util.Locale.ROOT);
                texto = Character.toUpperCase(texto.charAt(0)) + texto.substring(1);
                return new IllegalArgumentException(texto.endsWith(".") ? texto : texto + ".", error);
            }
            causa = causa.getCause();
        }
        return error;
    }
}
