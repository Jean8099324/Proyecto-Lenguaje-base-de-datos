package com.rescatevial.repository;

import com.rescatevial.service.AsignacionTecnico;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Asignación incidente → técnico en Oracle (procedimientos propuestos en SCRIPTS SQL/IA). */
@Repository
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "false")
public class AsignacionTecnicoRepository implements AsignacionTecnico {
    private final JdbcTemplate jdbc;

    public AsignacionTecnicoRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void asignar(Long incidente, Long tecnico, Long taller, String observaciones, String asignadoPor) {
        OraclePackageSupport.call(jdbc, "FIDE_ASIGNAR_INSPECTOR_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_INSPECTOR", Types.NUMERIC),
                new SqlParameter("P_ID_TALLER", Types.NUMERIC),
                new SqlParameter("P_OBSERVACIONES", Types.VARCHAR))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_INSPECTOR", tecnico)
                        .addValue("P_ID_TALLER", taller)
                        .addValue("P_OBSERVACIONES", observaciones));
    }

    /* PENDIENTE (paso 2): leer con FIDE_OBTENER_COLA_INSPECTOR_SP. */
    @Override
    public Optional<Asignacion> asignacion(Long incidente) {
        return Optional.empty();
    }

    /* PENDIENTE (paso 2): leer con FIDE_OBTENER_COLA_INSPECTOR_SP. */
    @Override
    public List<Asignacion> asignacionesDe(Long tecnico) {
        return List.of();
    }

    /* En Oracle FIDE_REGISTRAR_SALIDA_UNIDAD_SP ya guarda FECHA_INICIO. */
    @Override
    public void marcarInicio(Long incidente) {
    }

    /* En Oracle FIDE_FINALIZAR_INSPECCION_SP ya guarda FECHA_FIN. */
    @Override
    public void marcarFin(Long incidente) {
    }
}
