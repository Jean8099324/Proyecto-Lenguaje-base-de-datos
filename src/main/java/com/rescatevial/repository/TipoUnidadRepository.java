package com.rescatevial.repository;

import static com.rescatevial.repository.OraclePackageSupport.call;

import com.rescatevial.domain.OpcionVehiculo;
import java.sql.Types;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.stereotype.Repository;

@Repository
public class TipoUnidadRepository {
    private final JdbcTemplate jdbc;

    public TipoUnidadRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @SuppressWarnings("unchecked")
    public List<OpcionVehiculo> findAll() {
        var llamada = call(jdbc, "FIDE_OBTENER_TIPOS_UNIDADES_SP",
                new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR, (rs, fila) -> {
                    var opcion = new OpcionVehiculo();
                    opcion.setId(rs.getLong("ID_TIPO_UNIDAD"));
                    opcion.setNombre(rs.getString("NOMBRE_TIPO_UNIDAD"));
                    opcion.setEstadoId(rs.getLong("ID_ESTADO"));
                    return opcion;
                }));
        return (List<OpcionVehiculo>) llamada.execute().get("P_RESULTADO");
    }
}
