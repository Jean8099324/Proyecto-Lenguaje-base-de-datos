package com.rescatevial.repository;

import com.rescatevial.domain.JefeTaller;
import com.rescatevial.domain.IncidenteTaller;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

@Repository
public class JefeTallerRepository {

    private final SimpleJdbcCall obtenerJefeTaller;
    private final SimpleJdbcCall consultarIncidentesTaller;
    private final SimpleJdbcCall recibirVehiculoTaller;
    private final SimpleJdbcCall iniciarDiagnosticoTaller;

    public JefeTallerRepository(JdbcTemplate jdbc) {

        // CONFIGURAR PROCEDIMIENTO ALMACENADO PARA OBTENER JEFE DE TALLER

        this.obtenerJefeTaller = new SimpleJdbcCall(jdbc)
                .withCatalogName(
                        OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName(
                        "FIDE_OBTENER_JEFE_TALLER_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter(
                                "P_ID_USUARIO", Types.NUMERIC),
                        new SqlOutParameter(
                                "P_RESULTADO", Types.REF_CURSOR,
                                (rs, row) -> new JefeTaller(
                                        rs.getLong("ID_TALLER"),
                                        rs.getString("NOMBRE_TALLER"),
                                        rs.getLong("ID_USUARIO"),
                                        rs.getString("NOMBRE"),
                                        rs.getString("PRIMER_APELLIDO"),
                                        rs.getString("SEGUNDO_APELLIDO"),
                                        rs.getString("USERNAME"))));

        // CONFIGURAR PROCEDIMIENTO ALMACENADO PARA CONSULTAR INCIDENTES

        this.consultarIncidentesTaller = new SimpleJdbcCall(jdbc)
                .withCatalogName(
                        OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName(
                        "FIDE_CONSULTAR_INCIDENTES_TALLER_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter(
                                "P_ID_USUARIO", Types.NUMERIC),
                        new SqlOutParameter(
                                "P_RESULTADO", Types.REF_CURSOR,
                                (rs, row) -> new IncidenteTaller(
                                        rs.getLong("ID_INCIDENTE"),
                                        rs.getLong("ID_VEHICULO"),
                                        rs.getString("PLACA"),
                                        rs.getDate("FECHA_REPORTE") == null
                                                ? null
                                                : rs.getDate("FECHA_REPORTE").toLocalDate(),
                                        rs.getString("HORA_REPORTE"),
                                        rs.getString("DETALLES_INCIDENTE"),
                                        rs.getLong("ID_TALLER"),
                                        rs.getString("NOMBRE_TALLER"),
                                        rs.getLong("ID_MECANICO_RESPONSABLE"),
                                        rs.getLong("ID_ESTADO"),
                                        rs.getString("NOMBRE_ESTADO"))));

        // CONFIGURAR PROCEDIMIENTO ALMACENADO PARA RECIBIR VEHICULO

        this.recibirVehiculoTaller = new SimpleJdbcCall(jdbc)
                .withCatalogName(
                        OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName(
                        "FIDE_RECIBIR_VEHICULO_TALLER_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter(
                                "P_ID_INCIDENTE", Types.NUMERIC),
                        new SqlParameter(
                                "P_ID_USUARIO", Types.NUMERIC));

        // CONFIGURAR PROCEDIMIENTO ALMACENADO PARA INICIAR DIAGNOSTICO

        this.iniciarDiagnosticoTaller = new SimpleJdbcCall(jdbc)
                .withCatalogName(
                        OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName(
                        "FIDE_INICIAR_DIAGNOSTICO_TALLER_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter(
                                "P_ID_INCIDENTE", Types.NUMERIC),
                        new SqlParameter(
                                "P_ID_USUARIO", Types.NUMERIC));
    }

    // CONSULTAR JEFE DE TALLER POR ID DE USUARIO

    @SuppressWarnings("unchecked")
    public Optional<JefeTaller> obtenerPorUsuario(Long idUsuario) {

        if (idUsuario == null || idUsuario <= 0) {
            return Optional.empty();
        }

        List<JefeTaller> resultado = (List<JefeTaller>) obtenerJefeTaller.execute(
                new MapSqlParameterSource(
                        "P_ID_USUARIO", idUsuario))
                .get("P_RESULTADO");

        if (resultado == null || resultado.isEmpty()) {
            return Optional.empty();
        }

        // EVITAR ASIGNACIONES AMBIGUAS DE TALLERES

        if (resultado.size() != 1) {
            throw new IllegalStateException(
                    "El usuario tiene una asignacion de taller ambigua.");
        }

        return Optional.of(resultado.get(0));
    }

    // CONSULTAR INCIDENTES ASIGNADOS AL JEFE DE TALLER

    @SuppressWarnings("unchecked")
    public List<IncidenteTaller> consultarIncidentes(Long idUsuario) {

        // VALIDAR IDENTIFICADOR DEL USUARIO

        if (idUsuario == null || idUsuario <= 0) {
            throw new IllegalArgumentException(
                    "El identificador del usuario no es valido.");
        }

        // EJECUTAR PROCEDIMIENTO ALMACENADO

        List<IncidenteTaller> resultado = (List<IncidenteTaller>) consultarIncidentesTaller.execute(
                new MapSqlParameterSource(
                        "P_ID_USUARIO", idUsuario))
                .get("P_RESULTADO");

        // VALIDAR RESULTADO DE LA CONSULTA

        if (resultado == null || resultado.isEmpty()) {
            return List.of();
        }

        // RETORNAR INCIDENTES EN EL ORDEN ESTABLECIDO POR ORACLE

        return resultado;
    }

    // VALIDAR IDENTIFICADORES PARA LAS OPERACIONES DEL TALLER

    private void validarIdentificadores(
            Long idIncidente,
            Long idUsuario) {

        if (idIncidente == null || idIncidente <= 0) {

            throw new IllegalArgumentException(
                    "El identificador del incidente no es valido.");
        }

        if (idUsuario == null || idUsuario <= 0) {

            throw new IllegalArgumentException(
                    "El identificador del usuario no es valido.");
        }
    }

    // REGISTRAR RECEPCION DEL VEHICULO EN EL TALLER

    public void recibirVehiculo(
            Long idIncidente,
            Long idUsuario) {

        // VALIDAR IDENTIFICADORES

        validarIdentificadores(idIncidente, idUsuario);

        // CONFIGURAR PARAMETROS DEL PROCEDIMIENTO ALMACENADO

        MapSqlParameterSource parametros = new MapSqlParameterSource()
                .addValue("P_ID_INCIDENTE", idIncidente)
                .addValue("P_ID_USUARIO", idUsuario);

        // EJECUTAR PROCEDIMIENTO ALMACENADO

        recibirVehiculoTaller.execute(parametros);
    }

    // INICIAR DIAGNOSTICO DEL VEHICULO RESPETANDO EL ORDEN FIFO

    public void iniciarDiagnostico(
            Long idIncidente,
            Long idUsuario) {

        // VALIDAR IDENTIFICADORES

        validarIdentificadores(idIncidente, idUsuario);

        // CONFIGURAR PARAMETROS DEL PROCEDIMIENTO ALMACENADO

        MapSqlParameterSource parametros = new MapSqlParameterSource()
                .addValue("P_ID_INCIDENTE", idIncidente)
                .addValue("P_ID_USUARIO", idUsuario);

        // EJECUTAR PROCEDIMIENTO ALMACENADO

        iniciarDiagnosticoTaller.execute(parametros);
    }
}