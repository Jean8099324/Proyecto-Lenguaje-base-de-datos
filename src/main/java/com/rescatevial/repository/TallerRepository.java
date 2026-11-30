package com.rescatevial.repository;

import static com.rescatevial.repository.OraclePackageSupport.call;
import static com.rescatevial.repository.OraclePackageSupport.cursor;
import static com.rescatevial.repository.OraclePackageSupport.rows;

import com.rescatevial.domain.Taller;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;

/** Acceso a talleres exclusivamente mediante los procedimientos del paquete. */
@Repository
public class TallerRepository {
    private final JdbcTemplate jdbc;

    public TallerRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<Taller> findAll() {
        return listar("FIDE_OBTENER_TALLERES_SP", new MapSqlParameterSource());
    }

    public Optional<Taller> findById(Long id) {
        Optional<Taller> taller = listar("FIDE_OBTENER_TALLERES_POR_ID_TALLER_SP",
                new MapSqlParameterSource("P_ID_TALLER", id),
                new SqlParameter("P_ID_TALLER", Types.NUMERIC)).stream().findFirst();
        taller.ifPresent(this::resolverIdentificadores);
        return taller;
    }

    public void save(Taller t) {
        boolean nuevo = t.getId() == null;
        var params = new MapSqlParameterSource();
        var llamada = call(jdbc, nuevo ? "FIDE_INSERTAR_TALLER_SP" : "FIDE_ACTUALIZAR_TALLER_SP");
        if (!nuevo) {
            llamada.declareParameters(new SqlParameter("P_ID_TALLER", Types.NUMERIC));
            params.addValue("P_ID_TALLER", t.getId(), Types.NUMERIC);
        }
        llamada.declareParameters(new SqlParameter("P_NOMBRE_TALLER", Types.VARCHAR),
                new SqlParameter("P_HORARIO_TALLER", Types.VARCHAR),
                new SqlParameter("P_OTRAS_SENAS", Types.VARCHAR),
                new SqlParameter("P_ID_PROVINCIA", Types.NUMERIC),
                new SqlParameter("P_ID_CANTON", Types.NUMERIC),
                new SqlParameter("P_ID_DISTRITO", Types.NUMERIC),
                new SqlParameter("P_ID_ESTADO", Types.NUMERIC));
        llamada.execute(params.addValue("P_NOMBRE_TALLER", t.getNombreTaller().trim(), Types.VARCHAR)
                .addValue("P_HORARIO_TALLER", t.getHorarioTaller(), Types.VARCHAR)
                .addValue("P_OTRAS_SENAS", t.getOtrasSenas(), Types.VARCHAR)
                .addValue("P_ID_PROVINCIA", t.getIdProvincia(), Types.NUMERIC)
                .addValue("P_ID_CANTON", t.getIdCanton(), Types.NUMERIC)
                .addValue("P_ID_DISTRITO", t.getIdDistrito(), Types.NUMERIC)
                .addValue("P_ID_ESTADO", t.getIdEstado(), Types.NUMERIC));
    }

    public void deactivate(Long id) {
        call(jdbc, "FIDE_ELIMINAR_TALLER_SP", new SqlParameter("P_ID_TALLER", Types.NUMERIC))
                .execute(new MapSqlParameterSource("P_ID_TALLER", id));
    }

    static Taller mapListado(ResultSet rs) throws SQLException {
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

    @SuppressWarnings("unchecked")
    private List<Taller> listar(String procedimiento, MapSqlParameterSource params, SqlParameter... entrada) {
        var llamada = call(jdbc, procedimiento, entrada).declareParameters(
                new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR, (rs, fila) -> mapListado(rs)));
        Object resultado = llamada.execute(params).get("P_RESULTADO");
        if (!(resultado instanceof List<?>)) {
            throw new IllegalStateException("No se pudo consultar el catálogo de talleres.");
        }
        return (List<Taller>) resultado;
    }

    /**
     * El procedimiento por ID devuelve nombres; el formulario de edición necesita los
     * identificadores. Se obtienen de los catálogos del paquete, encadenando provincia,
     * cantón y distrito para que nombres repetidos en otras provincias no se confundan.
     */
    private void resolverIdentificadores(Taller t) {
        t.setIdProvincia(buscarId(consultar("FIDE_OBTENER_PROVINCIAS_SP", null, null),
                "ID_PROVINCIA", "NOMBRE_PROVINCIA", t.getNombreProvincia()));
        if (t.getIdProvincia() != null) {
            t.setIdCanton(buscarId(consultar("FIDE_OBTENER_CANTONES_POR_PROVINCIA_SP",
                    "P_ID_PROVINCIA", t.getIdProvincia()), "ID_CANTON", "NOMBRE_CANTON", t.getNombreCanton()));
        }
        if (t.getIdCanton() != null) {
            t.setIdDistrito(buscarId(consultar("FIDE_OBTENER_DISTRITOS_POR_CANTON_SP",
                    "P_ID_CANTON", t.getIdCanton()), "ID_DISTRITO", "NOMBRE_DISTRITO", t.getNombreDistrito()));
        }
        t.setIdEstado(buscarId(consultar("FIDE_OBTENER_ESTADOS_SP", null, null),
                "ID_ESTADO", "NOMBRE_ESTADO", t.getNombreEstado()));
    }

    private List<Map<String, Object>> consultar(String procedimiento, String parametro, Long valor) {
        var params = new MapSqlParameterSource();
        var llamada = parametro == null
                ? call(jdbc, procedimiento, cursor())
                : call(jdbc, procedimiento, new SqlParameter(parametro, Types.NUMERIC), cursor());
        if (parametro != null) params.addValue(parametro, valor, Types.NUMERIC);
        return rows(llamada.execute(params));
    }

    static Long buscarId(List<Map<String, Object>> filas, String columnaId, String columnaNombre, String nombre) {
        if (nombre == null) return null;
        String buscado = nombre.trim();
        return filas.stream()
                .filter(fila -> fila.get(columnaNombre) != null
                        && buscado.equalsIgnoreCase(fila.get(columnaNombre).toString().trim()))
                .map(fila -> ((Number) fila.get(columnaId)).longValue())
                .findFirst()
                .orElse(null);
    }
}
