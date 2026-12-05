
package com.rescatevial.repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.Map;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/*
 * MODULO DE TRANSACCIONES DE PAGO
 *
 * DESCRIPCION:
 * REPOSITORIO ENCARGADO DE GESTIONAR
 * LAS TRANSACCIONES DE PAGO MEDIANTE
 * LOS PROCEDIMIENTOS ALMACENADOS
 * DEL PAQUETE DE ORACLE.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class TransaccionPagoRepository {

    private final JdbcTemplate jdbc;

    public TransaccionPagoRepository(JdbcTemplate jdbc) {

        this.jdbc = jdbc;
    }

    /*
     * INSERTAR TRANSACCION DE PAGO
     *
     * ESTADO INICIAL:
     * 101 - PAGO PENDIENTE
     */

    public Long insertar(
            Long idFactura,
            Long idMetodoPago,
            Long idUsuario,
            BigDecimal monto,
            String referencia,
            String banco,
            String claveOperacion,
            String esSimulado,
            String observaciones) {

        var call = OraclePackageSupport.call(
                jdbc,
                "FIDE_INSERTAR_TRANSACCION_SP",

                new SqlParameter(
                        "P_ID_FACTURA", Types.NUMERIC),

                new SqlParameter(
                        "P_ID_METODO_PAGO", Types.NUMERIC),

                new SqlParameter(
                        "P_ID_USUARIO", Types.NUMERIC),

                new SqlParameter(
                        "P_MONTO", Types.NUMERIC),

                new SqlParameter(
                        "P_REFERENCIA", Types.VARCHAR),

                new SqlParameter(
                        "P_BANCO", Types.VARCHAR),

                new SqlParameter(
                        "P_CLAVE_OPERACION", Types.VARCHAR),

                new SqlParameter(
                        "P_ES_SIMULADO", Types.CHAR),

                new SqlParameter(
                        "P_OBSERVACIONES", Types.VARCHAR),

                new SqlOutParameter(
                        "P_ID_TRANSACCION", Types.NUMERIC));

        Map<String, Object> resultado = call.execute(

                OraclePackageSupport.parameters()

                        .addValue(
                                "P_ID_FACTURA",
                                idFactura,
                                Types.NUMERIC)

                        .addValue(
                                "P_ID_METODO_PAGO",
                                idMetodoPago,
                                Types.NUMERIC)

                        .addValue(
                                "P_ID_USUARIO",
                                idUsuario,
                                Types.NUMERIC)

                        .addValue(
                                "P_MONTO",
                                monto,
                                Types.NUMERIC)

                        .addValue(
                                "P_REFERENCIA",
                                referencia,
                                Types.VARCHAR)

                        .addValue(
                                "P_BANCO",
                                banco,
                                Types.VARCHAR)

                        .addValue(
                                "P_CLAVE_OPERACION",
                                claveOperacion,
                                Types.VARCHAR)

                        .addValue(
                                "P_ES_SIMULADO",
                                esSimulado,
                                Types.CHAR)

                        .addValue(
                                "P_OBSERVACIONES",
                                observaciones,
                                Types.VARCHAR));

        // RECUPERAR IDENTIFICADOR GENERADO POR ORACLE

        Object resultadoId = resultado.get(
                "P_ID_TRANSACCION");

        if (!(resultadoId instanceof Number numero)) {

            throw new IllegalStateException(
                    "Oracle no devolvio el identificador "
                            + "de la transaccion.");
        }

        Long idTransaccion = new BigDecimal(
                numero.toString()).longValueExact();

        if (idTransaccion <= 0) {

            throw new IllegalStateException(
                    "El identificador de la transaccion "
                            + "no es valido.");
        }

        return idTransaccion;
    }

    /*
     * VERIFICAR TRANSACCION
     *
     * ESTADO ANTERIOR:
     * 101 - PAGO PENDIENTE
     *
     * ESTADO NUEVO:
     * 102 - PAGO EN VERIFICACION
     */

    public void verificar(Long idTransaccion) {

        var call = OraclePackageSupport.call(
                jdbc,
                "FIDE_VERIFICAR_TRANSACCION_SP",

                new SqlParameter(
                        "P_ID_TRANSACCION",
                        Types.NUMERIC));

        call.execute(

                OraclePackageSupport.parameters()

                        .addValue(
                                "P_ID_TRANSACCION",
                                idTransaccion,
                                Types.NUMERIC));
    }

    /*
     * APROBAR TRANSACCION
     *
     * ESTADO ANTERIOR:
     * 102 - PAGO EN VERIFICACION
     *
     * ESTADO NUEVO:
     * 103 - PAGO APROBADO
     *
     * ORACLE REGISTRA EL PAGO Y
     * ACTUALIZA EL ESTADO DE LA FACTURA.
     */

    public void aprobar(
            Long idTransaccion,
            Long idUsuarioConfirma,
            String codigoAutorizacion,
            String observaciones) {

        var call = OraclePackageSupport.call(
                jdbc,
                "FIDE_APROBAR_TRANSACCION_SP",

                new SqlParameter(
                        "P_ID_TRANSACCION",
                        Types.NUMERIC),

                new SqlParameter(
                        "P_ID_USUARIO_CONFIRMA",
                        Types.NUMERIC),

                new SqlParameter(
                        "P_CODIGO_AUTORIZACION",
                        Types.VARCHAR),

                new SqlParameter(
                        "P_OBSERVACIONES",
                        Types.VARCHAR));

        call.execute(

                OraclePackageSupport.parameters()

                        .addValue(
                                "P_ID_TRANSACCION",
                                idTransaccion,
                                Types.NUMERIC)

                        .addValue(
                                "P_ID_USUARIO_CONFIRMA",
                                idUsuarioConfirma,
                                Types.NUMERIC)

                        .addValue(
                                "P_CODIGO_AUTORIZACION",
                                codigoAutorizacion,
                                Types.VARCHAR)

                        .addValue(
                                "P_OBSERVACIONES",
                                observaciones,
                                Types.VARCHAR));
    }

    /*
     * RECHAZAR TRANSACCION
     *
     * ESTADO ANTERIOR:
     * 102 - PAGO EN VERIFICACION
     *
     * ESTADO NUEVO:
     * 104 - PAGO RECHAZADO
     */

    public void rechazar(
            Long idTransaccion,
            Long idUsuarioConfirma,
            String observaciones) {

        var call = OraclePackageSupport.call(
                jdbc,
                "FIDE_RECHAZAR_TRANSACCION_SP",

                new SqlParameter(
                        "P_ID_TRANSACCION",
                        Types.NUMERIC),

                new SqlParameter(
                        "P_ID_USUARIO_CONFIRMA",
                        Types.NUMERIC),

                new SqlParameter(
                        "P_OBSERVACIONES",
                        Types.VARCHAR));

        call.execute(

                OraclePackageSupport.parameters()

                        .addValue(
                                "P_ID_TRANSACCION",
                                idTransaccion,
                                Types.NUMERIC)

                        .addValue(
                                "P_ID_USUARIO_CONFIRMA",
                                idUsuarioConfirma,
                                Types.NUMERIC)

                        .addValue(
                                "P_OBSERVACIONES",
                                observaciones,
                                Types.VARCHAR));
    }

    /*
     * CANCELAR TRANSACCION
     *
     * ESTADOS ANTERIORES:
     * 101 - PAGO PENDIENTE
     * 102 - PAGO EN VERIFICACION
     *
     * ESTADO NUEVO:
     * 105 - PAGO CANCELADO
     */

    public void cancelar(
            Long idTransaccion,
            Long idUsuarioCancela,
            String observaciones) {

        var call = OraclePackageSupport.call(
                jdbc,
                "FIDE_CANCELAR_TRANSACCION_SP",

                new SqlParameter(
                        "P_ID_TRANSACCION",
                        Types.NUMERIC),

                new SqlParameter(
                        "P_ID_USUARIO_CANCELA",
                        Types.NUMERIC),

                new SqlParameter(
                        "P_OBSERVACIONES",
                        Types.VARCHAR));

        call.execute(

                OraclePackageSupport.parameters()

                        .addValue(
                                "P_ID_TRANSACCION",
                                idTransaccion,
                                Types.NUMERIC)

                        .addValue(
                                "P_ID_USUARIO_CANCELA",
                                idUsuarioCancela,
                                Types.NUMERIC)

                        .addValue(
                                "P_OBSERVACIONES",
                                observaciones,
                                Types.VARCHAR));
    }
}
