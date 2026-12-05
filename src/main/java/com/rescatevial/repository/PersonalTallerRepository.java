package com.rescatevial.repository;

import com.rescatevial.service.PersonalTaller;
import java.sql.Types;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Taller de personas y unidades usando los procedimientos propuestos en SCRIPTS SQL/IA. */
@Repository
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "false")
public class PersonalTallerRepository implements PersonalTaller {
    private final JdbcTemplate jdbc;

    public PersonalTallerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Optional<Long> tallerDeUsuario(Long usuario) {
        return Optional.ofNullable(usuarios().get(usuario));
    }

    @Override
    @Transactional
    public void asignarUsuario(Long usuario, Long taller) {
        asignar("FIDE_ASIGNAR_TALLER_USUARIO_SP", "P_ID_USUARIO", usuario, taller);
    }

    @Override
    public Optional<Long> tallerDeUnidad(Long unidad) {
        return Optional.ofNullable(unidades().get(unidad));
    }

    @Override
    @Transactional
    public void asignarUnidad(Long unidad, Long taller) {
        asignar("FIDE_ASIGNAR_TALLER_UNIDAD_SP", "P_ID_UNIDAD", unidad, taller);
    }

    @Override
    public Map<Long, Long> usuarios() {
        return leer("FIDE_OBTENER_TALLERES_USUARIOS_SP", "ID_USUARIO");
    }

    @Override
    public Map<Long, Long> unidades() {
        return leer("FIDE_OBTENER_TALLERES_UNIDADES_SP", "ID_UNIDAD");
    }

    private void asignar(String procedimiento, String parametro, Long id, Long taller) {
        OraclePackageSupport.call(jdbc, procedimiento,
                new SqlParameter(parametro, Types.NUMERIC),
                new SqlParameter("P_ID_TALLER", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue(parametro, id)
                        .addValue("P_ID_TALLER", taller));
    }

    private Map<Long, Long> leer(String procedimiento, String columna) {
        Map<Long, Long> mapa = new HashMap<>();
        OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, procedimiento, OraclePackageSupport.cursor())
                .execute(OraclePackageSupport.parameters()))
                .forEach(fila -> {
                    Object id = fila.get(columna);
                    Object taller = fila.get("ID_TALLER");
                    if (id instanceof Number i && taller instanceof Number t) {
                        mapa.put(i.longValue(), t.longValue());
                    }
                });
        return mapa;
    }
}
