package com.rescatevial.repository;

import com.rescatevial.domain.Poliza;
import java.sql.Date;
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
public class PolizaRepository {
    private final JdbcTemplate jdbc;

    public PolizaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private SimpleJdbcCall procedimiento(String nombre) {
        return new SimpleJdbcCall(jdbc).withProcedureName(nombre)
                .withoutProcedureColumnMetaDataAccess();
    }

    private static Poliza convertir(ResultSet rs, int fila) throws SQLException {
        Poliza p = new Poliza();
        p.setId(rs.getLong("ID_POLIZA"));
        p.setIdAseguradora(rs.getLong("ID_ASEGURADORA"));
        p.setIdVehiculo(rs.getLong("ID_VEHICULO"));
        p.setNumeroPoliza(rs.getString("NUMERO_POLIZA"));
        p.setNombreAseguradora(rs.getString("NOMBRE_ASEGURADORA"));
        p.setPlaca(rs.getString("PLACA"));
        p.setTipoCobertura(rs.getString("TIPO_COBERTURA"));
        p.setDescripcionCobertura(rs.getString("DESCRIPCION_COBERTURA"));
        Date inicio = rs.getDate("FECHA_INICIO");
        Date fin = rs.getDate("FECHA_VENCIMIENTO");
        if (inicio != null) p.setFechaInicio(inicio.toLocalDate());
        if (fin != null) p.setFechaVencimiento(fin.toLocalDate());
        p.setEstado(rs.getString("ESTADO"));
        return p;
    }

    @SuppressWarnings("unchecked")
    public List<Poliza> listar() {
        Map<String, Object> salida = procedimiento("FIDE_LISTAR_POLIZAS_SP")
                .declareParameters(new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                        PolizaRepository::convertir))
                .execute(new MapSqlParameterSource());
        return (List<Poliza>) salida.get("P_RESULTADO");
    }

    public Optional<Poliza> buscar(Long id) {
        return listar().stream().filter(p -> id.equals(p.getId())).findFirst();
    }

    public void insertar(Poliza p) {
        new SimpleJdbcCall(jdbc).withCatalogName("FIDE_SEGUROS_PCK")
                .withProcedureName("FIDE_INSERTAR_POLIZA_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_ID_ASEGURADORA", Types.NUMERIC),
                        new SqlParameter("P_ID_VEHICULO", Types.NUMERIC),
                        new SqlParameter("P_NUMERO_POLIZA", Types.VARCHAR),
                        new SqlParameter("P_TIPO_COBERTURA", Types.VARCHAR),
                        new SqlParameter("P_DESCRIPCION_COBERTURA", Types.VARCHAR),
                        new SqlParameter("P_FECHA_INICIO", Types.DATE),
                        new SqlParameter("P_FECHA_VENCIMIENTO", Types.DATE),
                        new SqlParameter("P_ESTADO", Types.VARCHAR))
                .execute(parametros(p, false));
    }

    public void actualizar(Poliza p) {
        procedimiento("FIDE_ACTUALIZAR_POLIZA_SP")
                .declareParameters(
                        new SqlParameter("P_ID_POLIZA", Types.NUMERIC),
                        new SqlParameter("P_ID_ASEGURADORA", Types.NUMERIC),
                        new SqlParameter("P_ID_VEHICULO", Types.NUMERIC),
                        new SqlParameter("P_NUMERO_POLIZA", Types.VARCHAR),
                        new SqlParameter("P_TIPO_COBERTURA", Types.VARCHAR),
                        new SqlParameter("P_DESCRIPCION_COBERTURA", Types.VARCHAR),
                        new SqlParameter("P_FECHA_INICIO", Types.DATE),
                        new SqlParameter("P_FECHA_VENCIMIENTO", Types.DATE),
                        new SqlParameter("P_ESTADO", Types.VARCHAR))
                .execute(parametros(p, true));
    }

    private static MapSqlParameterSource parametros(Poliza p, boolean incluirId) {
        MapSqlParameterSource valores = new MapSqlParameterSource();
        if (incluirId) valores.addValue("P_ID_POLIZA", p.getId(), Types.NUMERIC);
        return valores
                .addValue("P_ID_ASEGURADORA", p.getIdAseguradora(), Types.NUMERIC)
                .addValue("P_ID_VEHICULO", p.getIdVehiculo(), Types.NUMERIC)
                .addValue("P_NUMERO_POLIZA", p.getNumeroPoliza().trim(), Types.VARCHAR)
                .addValue("P_TIPO_COBERTURA", p.getTipoCobertura(), Types.VARCHAR)
                .addValue("P_DESCRIPCION_COBERTURA", p.getDescripcionCobertura(), Types.VARCHAR)
                .addValue("P_FECHA_INICIO", Date.valueOf(p.getFechaInicio()), Types.DATE)
                .addValue("P_FECHA_VENCIMIENTO", Date.valueOf(p.getFechaVencimiento()), Types.DATE)
                .addValue("P_ESTADO", p.getEstado(), Types.VARCHAR);
    }

    public void desactivar(Long id) {
        procedimiento("FIDE_DESACTIVAR_POLIZA_SP")
                .declareParameters(new SqlParameter("P_ID_POLIZA", Types.NUMERIC))
                .execute(new MapSqlParameterSource("P_ID_POLIZA", id));
    }
}
