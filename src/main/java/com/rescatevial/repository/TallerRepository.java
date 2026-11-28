package com.rescatevial.repository;

import com.rescatevial.domain.Taller;
import java.sql.Types;
import java.util.*;
import org.springframework.jdbc.core.*;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

@Repository
public class TallerRepository {
    private final JdbcTemplate jdbc;
    public TallerRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    private SimpleJdbcCall call(String name) {
        return new SimpleJdbcCall(jdbc).withCatalogName("FIDE_PROYECTO_FINAL_RESCATE_VIAL_CR_PCK")
                .withProcedureName(name).withoutProcedureColumnMetaDataAccess();
    }

    public List<Taller> findAll() {
        return read(call("FIDE_OBTENER_TALLERES_SP"), new MapSqlParameterSource());
    }

    public Optional<Taller> findById(Long id) {
        var taller = read(call("FIDE_OBTENER_TALLERES_POR_ID_TALLER_SP")
                .declareParameters(new SqlParameter("P_ID_TALLER", Types.NUMERIC)),
                new MapSqlParameterSource("P_ID_TALLER", id)).stream().findFirst();
        taller.ifPresent(t -> {
            // El cursor devuelve nombres; los identificadores se necesitan solo para editar.
            var ids = jdbc.queryForMap("SELECT ID_PROVINCIA, ID_CANTON, ID_DISTRITO, ID_ESTADO "
                    + "FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_TALLERES_TB WHERE ID_TALLER = ?", id);
            t.setIdProvincia(((Number) ids.get("ID_PROVINCIA")).longValue());
            t.setIdCanton(((Number) ids.get("ID_CANTON")).longValue());
            t.setIdDistrito(((Number) ids.get("ID_DISTRITO")).longValue());
            t.setIdEstado(((Number) ids.get("ID_ESTADO")).longValue());
        });
        return taller;
    }

    @SuppressWarnings("unchecked")
    private List<Taller> read(SimpleJdbcCall call, MapSqlParameterSource params) {
        var result = call.declareParameters(new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                (rs, row) -> mapListado(rs))).execute(params);
        if (!(result.get("P_RESULTADO") instanceof List<?>))
            throw new IllegalStateException("No se pudo consultar el catálogo de talleres.");
        return (List<Taller>) result.get("P_RESULTADO");
    }

    static Taller mapListado(java.sql.ResultSet rs) throws java.sql.SQLException {
        Taller t = new Taller();
        t.setId(rs.getLong("ID_TALLER"));
        t.setNombreTaller(rs.getString("NOMBRE_TALLER"));
        t.setHorarioTaller(rs.getString("HORARIO_TALLER"));
        t.setOtrasSenas(rs.getString("OTRAS_SENAS"));
        t.setIdEstado(null);
        t.setNombreProvincia(rs.getString("NOMBRE_PROVINCIA"));
        t.setNombreCanton(rs.getString("NOMBRE_CANTON"));
        t.setNombreDistrito(rs.getString("NOMBRE_DISTRITO"));
        t.setNombreEstado(rs.getString("NOMBRE_ESTADO"));
        return t;
    }

    public void save(Taller t) {
        boolean nuevo = t.getId() == null;
        var call = call(nuevo ? "FIDE_INSERTAR_TALLER_SP" : "FIDE_ACTUALIZAR_TALLER_SP");
        var params = new MapSqlParameterSource();
        if (!nuevo) {
            call.declareParameters(new SqlParameter("P_ID_TALLER", Types.NUMERIC));
            params.addValue("P_ID_TALLER", t.getId(), Types.NUMERIC);
        }
        call.declareParameters(new SqlParameter("P_NOMBRE_TALLER", Types.VARCHAR),
                new SqlParameter("P_HORARIO_TALLER", Types.VARCHAR),
                new SqlParameter("P_OTRAS_SENAS", Types.VARCHAR),
                new SqlParameter("P_ID_PROVINCIA", Types.NUMERIC),
                new SqlParameter("P_ID_CANTON", Types.NUMERIC),
                new SqlParameter("P_ID_DISTRITO", Types.NUMERIC),
                new SqlParameter("P_ID_ESTADO", Types.NUMERIC));
        call.execute(params.addValue("P_NOMBRE_TALLER", t.getNombreTaller().trim(), Types.VARCHAR)
                .addValue("P_HORARIO_TALLER", t.getHorarioTaller(), Types.VARCHAR)
                .addValue("P_OTRAS_SENAS", t.getOtrasSenas(), Types.VARCHAR)
                .addValue("P_ID_PROVINCIA", t.getIdProvincia(), Types.NUMERIC)
                .addValue("P_ID_CANTON", t.getIdCanton(), Types.NUMERIC)
                .addValue("P_ID_DISTRITO", t.getIdDistrito(), Types.NUMERIC)
                .addValue("P_ID_ESTADO", t.getIdEstado(), Types.NUMERIC));
    }

    public void deactivate(Long id) {
        call("FIDE_ELIMINAR_TALLER_SP").declareParameters(new SqlParameter("P_ID_TALLER", Types.NUMERIC))
                .execute(new MapSqlParameterSource("P_ID_TALLER", id));
    }
}
