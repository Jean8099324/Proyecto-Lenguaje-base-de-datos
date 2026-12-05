package com.rescatevial.repository;

import com.rescatevial.service.TecnicoAtencion;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Acciones del técnico sobre su asignación, usando el paquete Oracle del proyecto. */
@Repository
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "false")
public class TecnicoAtencionRepository implements TecnicoAtencion {
    private final JdbcTemplate jdbc;

    public TecnicoAtencionRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    @Transactional
    public void registrarSalida(Long incidente, Long responsable, Long unidad, Long kilometrajeInicial) {
        OraclePackageSupport.call(jdbc, "FIDE_REGISTRAR_SALIDA_UNIDAD_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_RESPONSABLE", Types.NUMERIC),
                new SqlParameter("P_ID_UNIDAD", Types.NUMERIC),
                new SqlParameter("P_KILOMETRAJE_INICIAL", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_RESPONSABLE", responsable)
                        .addValue("P_ID_UNIDAD", unidad)
                        .addValue("P_KILOMETRAJE_INICIAL", kilometrajeInicial));
    }

    @Override
    @Transactional
    public void registrarLlegada(Long incidente, Long responsable, Long kilometrajeFinal) {
        OraclePackageSupport.call(jdbc, "FIDE_REGISTRAR_LLEGADA_UNIDAD_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_RESPONSABLE", Types.NUMERIC),
                new SqlParameter("P_KILOMETRAJE_FINAL", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_RESPONSABLE", responsable)
                        .addValue("P_KILOMETRAJE_FINAL", kilometrajeFinal));
    }

    /* PENDIENTE: leer la llegada del historial cuando exista FIDE_OBTENER_DETALLE_ASIGNACION_SP. */
    @Override
    public Optional<LlegadaUnidad> llegada(Long incidente) {
        return Optional.empty();
    }

    /* PENDIENTE: leer la salida del historial cuando exista FIDE_OBTENER_DETALLE_ASIGNACION_SP. */
    @Override
    public Optional<SalidaUnidad> salida(Long incidente) {
        return Optional.empty();
    }

    /* PENDIENTE: llamar FIDE_OBTENER_ULTIMA_UNIDAD_INSPECTOR_FN cuando exista en Oracle. */
    @Override
    public Optional<Long> ultimaUnidad(Long responsable) {
        return Optional.empty();
    }

    /* En Oracle la unidad ocupada ya no aparece como DISPONIBLE (9). */
    @Override
    public Set<Long> unidadesEnUso() {
        return Set.of();
    }

    @Override
    @Transactional
    public void finalizar(Long incidente, Long responsable, Finalizacion datos) {
        OraclePackageSupport.call(jdbc, "FIDE_FINALIZAR_INSPECCION_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_INSPECTOR", Types.NUMERIC),
                new SqlParameter("P_HALLAZGOS", Types.VARCHAR),
                new SqlParameter("P_RESULTADO", Types.VARCHAR),
                new SqlParameter("P_ID_TALLER", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_INSPECTOR", responsable)
                        .addValue("P_HALLAZGOS", datos.hallazgos())
                        .addValue("P_RESULTADO", datos.resultado())
                        .addValue("P_ID_TALLER", datos.taller()));
    }

    /* PENDIENTE: leer RESULTADO y HALLAZGOS de FIDE_INSPECCIONES_TB con FIDE_OBTENER_DETALLE_ASIGNACION_SP. */
    @Override
    public Optional<InspeccionFinalizada> finalizacion(Long incidente) {
        return Optional.empty();
    }
}
