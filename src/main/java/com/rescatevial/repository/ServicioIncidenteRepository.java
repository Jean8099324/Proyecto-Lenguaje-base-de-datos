package com.rescatevial.repository;

import java.math.BigDecimal;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.ConceptoServicio;
import com.rescatevial.domain.ServicioIncidente;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: REPOSITORIO PARA ADMINISTRAR
 * LOS CONCEPTOS DE COBRO Y LOS SERVICIOS
 * REGISTRADOS EN LOS INCIDENTES MEDIANTE
 * PROCEDIMIENTOS ALMACENADOS DE ORACLE.
 */

@Repository
public class ServicioIncidenteRepository {

    private final JdbcTemplate jdbcTemplate;

    // INYECCION DE DEPENDENCIAS
    public ServicioIncidenteRepository(
            JdbcTemplate jdbcTemplate) {

        this.jdbcTemplate = jdbcTemplate;
    }

    // ------------------------------------------ PROCEDIMIENTOS ORACLE

    // CONFIGURAR LA LLAMADA AL PAQUETE ORACLE
    private SimpleJdbcCall procedimiento(
            String nombreProcedimiento) {

        return new SimpleJdbcCall(jdbcTemplate)

                .withCatalogName(
                        OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)

                .withProcedureName(nombreProcedimiento)

                .withoutProcedureColumnMetaDataAccess();
    }

    // ------------------------------------------ CONCEPTOS DE COBRO

    // CONSULTAR TODOS LOS CONCEPTOS DE COBRO
    @Transactional(readOnly = true)
    public List<ConceptoServicio> listarConceptos() {

        SimpleJdbcCall call = procedimiento(
                "FIDE_OBTENER_CONCEPTOS_SERVICIO_SP")

                .declareParameters(

                        new SqlOutParameter(
                                "P_RESULTADO",
                                Types.REF_CURSOR,
                                (rs, rowNum) -> mapearConcepto(rs)));

        Map<String, Object> resultado = call.execute(
                new MapSqlParameterSource());

        return cursor(resultado);
    }

    // CONSULTAR LOS CONCEPTOS ACTIVOS
    @Transactional(readOnly = true)
    public List<ConceptoServicio> listarConceptosActivos() {

        return listarConceptos()

                .stream()

                .filter(conceptoServicio -> conceptoServicio.isDisponible())

                .toList();
    }

    // CONSULTAR UN CONCEPTO POR SU ID
    @Transactional(readOnly = true)
    public Optional<ConceptoServicio> buscarConceptoPorId(
            Long idConcepto) {

        validarIdentificador(
                idConcepto,
                "concepto");

        return listarConceptos()

                .stream()

                .filter(concepto -> idConcepto.equals(
                        concepto.getIdConcepto()))

                .findFirst();
    }

    // ------------------------------------------ SERVICIOS DE INCIDENTES

    // CONSULTAR LOS SERVICIOS DE UN INCIDENTE
    @Transactional(readOnly = true)
    public List<ServicioIncidente> listarPorIncidente(
            Long idIncidente) {

        validarIdentificador(
                idIncidente,
                "incidente");

        SimpleJdbcCall call = procedimiento(
                "FIDE_OBTENER_SERVICIOS_INCIDENTE_SP")

                .declareParameters(

                        new SqlParameter(
                                "P_ID_INCIDENTE",
                                Types.NUMERIC),

                        new SqlOutParameter(
                                "P_RESULTADO",
                                Types.REF_CURSOR,
                                (rs, rowNum) -> mapearServicio(rs)));

        MapSqlParameterSource parametros = new MapSqlParameterSource()

                .addValue(
                        "P_ID_INCIDENTE",
                        idIncidente,
                        Types.NUMERIC);

        Map<String, Object> resultado = call.execute(parametros);

        return cursor(resultado);
    }

    // CONSULTAR LOS SERVICIOS ACTIVOS DEL INCIDENTE
    @Transactional(readOnly = true)
    public List<ServicioIncidente> listarActivosPorIncidente(
            Long idIncidente) {

        return listarPorIncidente(idIncidente)

                .stream()

                .filter(servicioIncidente -> servicioIncidente.isActivo())

                .toList();
    }

    // CONSULTAR UN SERVICIO ESPECIFICO
    @Transactional(readOnly = true)
    public Optional<ServicioIncidente> buscarServicioPorId(
            Long idIncidente,
            Long idServicio) {

        validarIdentificador(
                idServicio,
                "servicio");

        return listarPorIncidente(idIncidente)

                .stream()

                .filter(servicio -> idServicio.equals(
                        servicio.getIdServicio()))

                .findFirst();
    }

    // CALCULAR EL TOTAL DE LOS SERVICIOS ACTIVOS
    @Transactional(readOnly = true)
    public BigDecimal obtenerTotalServicios(
            Long idIncidente) {

        return listarActivosPorIncidente(idIncidente)

                .stream()

                .map(servicioIncidente -> servicioIncidente.getSubtotal())

                .reduce(
                        BigDecimal.ZERO,
                        (acumulado, valor) -> acumulado.add(valor));
    }

    // ------------------------------------------ REGISTRO DE SERVICIOS

    // REGISTRAR UN SERVICIO ASOCIADO AL INCIDENTE
    @Transactional(propagation = Propagation.MANDATORY)
    public void insertar(
            ServicioIncidente servicio) {

        // VALIDAR QUE EL SERVICIO EXISTA
        if (servicio == null) {

            throw new IllegalArgumentException(
                    "Debe proporcionar los datos del servicio.");
        }

        // VALIDAR LOS DATOS DEL SERVICIO
        if (!servicio.isFacturable()) {

            throw new IllegalArgumentException(
                    "Los datos del servicio no son validos.");
        }

        // VALIDAR LA PRECISION DE LA CANTIDAD
        if (servicio.getCantidad()
                .stripTrailingZeros().scale() > 2

                || servicio.getCantidad().compareTo(
                        new BigDecimal("99999999.99")) > 0) {

            throw new IllegalArgumentException(
                    "La cantidad del servicio no es valida.");
        }

        // VALIDAR LA PRECISION DEL PRECIO
        if (servicio.getPrecioUnitarioAplicado()
                .stripTrailingZeros().scale() > 4

                || servicio.getPrecioUnitarioAplicado().compareTo(
                        new BigDecimal("999999.9999")) > 0) {

            throw new IllegalArgumentException(
                    "El precio unitario del servicio no es valido.");
        }

        // CONFIGURAR EL PROCEDIMIENTO ALMACENADO
        SimpleJdbcCall call = procedimiento(
                "FIDE_REGISTRAR_SERVICIO_INCIDENTE_SP")

                .declareParameters(

                        new SqlParameter(
                                "P_ID_INCIDENTE",
                                Types.NUMERIC),

                        new SqlParameter(
                                "P_ID_CONCEPTO",
                                Types.NUMERIC),

                        new SqlParameter(
                                "P_CANTIDAD",
                                Types.NUMERIC),

                        new SqlParameter(
                                "P_PRECIO_UNITARIO_APLICADO",
                                Types.NUMERIC),

                        new SqlParameter(
                                "P_ID_ESTADO",
                                Types.NUMERIC));

        // ASIGNAR LOS PARAMETROS DEL SERVICIO
        MapSqlParameterSource parametros = new MapSqlParameterSource()

                .addValue(
                        "P_ID_INCIDENTE",
                        servicio.getIdIncidente(),
                        Types.NUMERIC)

                .addValue(
                        "P_ID_CONCEPTO",
                        servicio.getIdConcepto(),
                        Types.NUMERIC)

                .addValue(
                        "P_CANTIDAD",
                        servicio.getCantidad(),
                        Types.NUMERIC)

                .addValue(
                        "P_PRECIO_UNITARIO_APLICADO",
                        servicio.getPrecioUnitarioAplicado(),
                        Types.NUMERIC)

                .addValue(
                        "P_ID_ESTADO",
                        servicio.getIdEstado(),
                        Types.NUMERIC);

        // EJECUTAR EL PROCEDIMIENTO ALMACENADO
        call.execute(parametros);
    }

    // ------------------------------------------ MAPEO DE CONCEPTOS

    // CONVERTIR LOS DATOS DE ORACLE A CONCEPTOS JAVA
    private static ConceptoServicio mapearConcepto(
            ResultSet rs) throws SQLException {

        ConceptoServicio concepto = new ConceptoServicio();

        concepto.setIdConcepto(
                obtenerLong(rs, "ID_CONCEPTO"));

        concepto.setNombreConcepto(
                rs.getString("NOMBRE_CONCEPTO"));

        concepto.setDescripcion(
                rs.getString("DESCRIPCION"));

        concepto.setPrecioUnitario(
                rs.getBigDecimal("PRECIO_BASE"));

        concepto.setIdEstado(
                obtenerLong(rs, "ID_ESTADO"));

        return concepto;
    }

    // ------------------------------------------ MAPEO DE SERVICIOS

    // CONVERTIR LOS DATOS DE ORACLE A SERVICIOS JAVA
    private static ServicioIncidente mapearServicio(
            ResultSet rs) throws SQLException {

        ServicioIncidente servicio = new ServicioIncidente();

        servicio.setIdServicio(
                obtenerLong(rs, "ID_SERVICIO_INCIDENTE"));

        servicio.setIdIncidente(
                obtenerLong(rs, "ID_INCIDENTE"));

        servicio.setIdConcepto(
                obtenerLong(rs, "ID_CONCEPTO"));

        servicio.setNombreConcepto(
                rs.getString("NOMBRE_CONCEPTO"));

        servicio.setDescripcion(
                rs.getString("DESCRIPCION"));

        servicio.setCantidad(
                rs.getBigDecimal("CANTIDAD"));

        servicio.setPrecioUnitarioAplicado(
                rs.getBigDecimal("PRECIO_UNITARIO_APLICADO"));

        servicio.setIdEstado(
                obtenerLong(rs, "ID_ESTADO"));

        return servicio;
    }

    // ------------------------------------------ METODOS AUXILIARES

    // OBTENER IDENTIFICADORES NUMERICOS DE ORACLE
    private static Long obtenerLong(
            ResultSet rs,
            String columna) throws SQLException {

        long valor = rs.getLong(columna);

        return rs.wasNull()
                ? null
                : valor;
    }

    // VALIDAR IDENTIFICADORES
    private static void validarIdentificador(
            Long id,
            String nombre) {

        if (id == null || id <= 0) {

            throw new IllegalArgumentException(
                    "El identificador de "
                            + nombre
                            + " no es valido.");
        }
    }

    // RECUPERAR LOS REGISTROS DEL CURSOR DE ORACLE
    @SuppressWarnings("unchecked")
    private static <T> List<T> cursor(
            Map<String, Object> resultado) {

        Object registros = resultado.get("P_RESULTADO");

        if (!(registros instanceof List<?>)) {

            throw new IllegalStateException(
                    "Oracle no devolvio un cursor valido.");
        }

        return (List<T>) registros;
    }
}