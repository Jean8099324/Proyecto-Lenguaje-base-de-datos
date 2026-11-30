package com.rescatevial.repository;

import com.rescatevial.domain.Aseguradora;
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
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

@Repository
public class AseguradoraRepository {
    private final JdbcTemplate jdbc;

    public AseguradoraRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private SimpleJdbcCall procedimiento(String nombre) {
        return new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName(nombre)
                .withoutProcedureColumnMetaDataAccess();
    }

    private static Aseguradora convertir(ResultSet rs, int fila) throws SQLException {
        Aseguradora a = new Aseguradora();
        a.setId(rs.getLong("ID_ASEGURADORA"));
        a.setNombreAseguradora(rs.getString("NOMBRE_ASEGURADORA"));
        a.setTelefono(rs.getString("TELEFONO"));
        a.setCorreo(rs.getString("CORREO"));
        a.setDescripcion(rs.getString("DESCRIPCION"));
        a.setEstado(rs.getString("ESTADO"));
        a.setCreadoPor(rs.getString("CREADO_POR"));
        return a;
    }

    @SuppressWarnings("unchecked")
    public List<Aseguradora> listar() {
        Map<String, Object> salida = procedimiento("FIDE_LISTAR_ASEGURADORAS_SP")
                .declareParameters(new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                        AseguradoraRepository::convertir))
                .execute(new MapSqlParameterSource());
        return (List<Aseguradora>) salida.get("P_RESULTADO");
    }

    public Optional<Aseguradora> buscar(Long id) {
        return listar().stream().filter(a -> id.equals(a.getId())).findFirst();
    }

    public void insertar(Aseguradora a) {
        procedimiento("FIDE_INSERTAR_ASEGURADORAS_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_NOMBRE_ASEGURADORA", Types.VARCHAR),
                        new SqlParameter("P_TELEFONO", Types.VARCHAR),
                        new SqlParameter("P_CORREO", Types.VARCHAR),
                        new SqlParameter("P_DESCRIPCION", Types.VARCHAR),
                        new SqlParameter("P_ESTADO", Types.VARCHAR))
                .execute(new MapSqlParameterSource()
                        .addValue("P_NOMBRE_ASEGURADORA", a.getNombreAseguradora().trim())
                        .addValue("P_TELEFONO", a.getTelefono())
                        .addValue("P_CORREO", a.getCorreo())
                        .addValue("P_DESCRIPCION", a.getDescripcion())
                        .addValue("P_ESTADO", a.getEstado()));
    }

    public void actualizar(Aseguradora a) {
        procedimiento("FIDE_ACTUALIZAR_ASEGURADORAS_SP")
                .declareParameters(
                        new SqlParameter("P_ID_ASEGURADORA", Types.NUMERIC),
                        new SqlParameter("P_NOMBRE_ASEGURADORA", Types.VARCHAR),
                        new SqlParameter("P_TELEFONO", Types.VARCHAR),
                        new SqlParameter("P_CORREO", Types.VARCHAR),
                        new SqlParameter("P_DESCRIPCION", Types.VARCHAR),
                        new SqlParameter("P_ESTADO", Types.VARCHAR))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_ASEGURADORA", a.getId())
                        .addValue("P_NOMBRE_ASEGURADORA", a.getNombreAseguradora().trim())
                        .addValue("P_TELEFONO", a.getTelefono())
                        .addValue("P_CORREO", a.getCorreo())
                        .addValue("P_DESCRIPCION", a.getDescripcion())
                        .addValue("P_ESTADO", a.getEstado()));
    }

    public void desactivar(Long id) {
        procedimiento("FIDE_DESACTIVAR_ASEGURADORAS_SP")
                .declareParameters(new SqlParameter("P_ID_ASEGURADORA", Types.NUMERIC))
                .execute(new MapSqlParameterSource("P_ID_ASEGURADORA", id));
    }
}
