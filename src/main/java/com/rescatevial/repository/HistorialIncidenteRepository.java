package com.rescatevial.repository;

import com.rescatevial.service.HistorialIncidente;
import java.sql.Timestamp;
import java.sql.Types;
import java.util.List;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;

/**
 * Historial de eventos en Oracle. Los eventos los agregan los propios procedimientos del módulo
 * (FIDE_ASIGNAR_INSPECTOR_SP, FIDE_REGISTRAR_SALIDA_UNIDAD_SP...), por eso registrar no hace nada aquí.
 * PENDIENTE: para que USUARIO_APLICACION sea el usuario real, la conexión debe llamar
 * DBMS_SESSION.SET_IDENTIFIER con el username antes de cada operación.
 */
@Repository
@ConditionalOnProperty(name = "rescatevial.historial.real", havingValue = "true")
public class HistorialIncidenteRepository implements HistorialIncidente {
    private final JdbcTemplate jdbc;

    public HistorialIncidenteRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void registrar(Long incidente, String tipo, String detalle) {
    }

    @Override
    public List<Evento> eventos(Long incidente) {
        return OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_EVENTOS_INCIDENTE_SP",
                        new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC), OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource("P_ID_INCIDENTE", incidente)))
                .stream()
                .map(fila -> new Evento(
                        fila.get("FECHA_EVENTO") instanceof Timestamp fecha ? fecha.toLocalDateTime() : null,
                        String.valueOf(fila.get("TIPO_EVENTO")).trim(),
                        (String) fila.get("DETALLE_EVENTO"),
                        (String) fila.get("USUARIO_APLICACION"),
                        false))
                .toList();
    }
}
