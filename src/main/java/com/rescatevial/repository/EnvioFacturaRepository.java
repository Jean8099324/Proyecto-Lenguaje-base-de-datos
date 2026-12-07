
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
 * MODULO DE ENVIO DE FACTURAS
 *
 * DESCRIPCION:
 * REPOSITORIO ENCARGADO DE GESTIONAR
 * LOS ENVIOS DE FACTURAS MEDIANTE
 * LOS PROCEDIMIENTOS ALMACENADOS
 * DEL PAQUETE DE ORACLE.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Repository
@Transactional(propagation = Propagation.MANDATORY)
public class EnvioFacturaRepository {

        private final JdbcTemplate jdbc;

        public EnvioFacturaRepository(JdbcTemplate jdbc) {

                this.jdbc = jdbc;
        }

        /*
         * INSERTAR ENVIO DE FACTURA
         *
         * ESTADO INICIAL:
         * 106 - ENVIO PENDIENTE
         */

        public Long insertar(
                        Long idTransaccion,
                        String correoDestino,
                        String asunto,
                        String nombreArchivo) {

                var call = OraclePackageSupport.call(
                                jdbc,
                                "FIDE_INSERTAR_ENVIO_FACTURA_SP",

                                new SqlParameter(
                                                "P_ID_TRANSACCION",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_CORREO_DESTINO",
                                                Types.VARCHAR),

                                new SqlParameter(
                                                "P_ASUNTO",
                                                Types.VARCHAR),

                                new SqlParameter(
                                                "P_NOMBRE_ARCHIVO",
                                                Types.VARCHAR),

                                new SqlOutParameter(
                                                "P_ID_ENVIO",
                                                Types.NUMERIC));

                Map<String, Object> resultado = call.execute(

                                OraclePackageSupport.parameters()

                                                .addValue(
                                                                "P_ID_TRANSACCION",
                                                                idTransaccion,
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_CORREO_DESTINO",
                                                                correoDestino,
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_ASUNTO",
                                                                asunto,
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_NOMBRE_ARCHIVO",
                                                                nombreArchivo,
                                                                Types.VARCHAR));

                // RECUPERAR IDENTIFICADOR GENERADO POR ORACLE

                Object resultadoId = resultado.get(
                                "P_ID_ENVIO");

                if (!(resultadoId instanceof Number numero)) {

                        throw new IllegalStateException(
                                        "Oracle no devolvio el identificador "
                                                        + "del envio de factura.");
                }

                Long idEnvio = new BigDecimal(
                                numero.toString()).longValueExact();

                if (idEnvio <= 0) {

                        throw new IllegalStateException(
                                        "El identificador del envio "
                                                        + "no es valido.");
                }

                return idEnvio;
        }

        /*
         * PROCESAR ENVIO DE FACTURA
         *
         * ESTADO ANTERIOR:
         * 106 - ENVIO PENDIENTE
         *
         * ESTADO NUEVO:
         * 107 - ENVIO EN PROCESO
         *
         * ORACLE INCREMENTA LA CANTIDAD
         * DE INTENTOS DEL ENVIO.
         */

        public void procesar(Long idEnvio) {

                var call = OraclePackageSupport.call(
                                jdbc,
                                "FIDE_PROCESAR_ENVIO_FACTURA_SP",

                                new SqlParameter(
                                                "P_ID_ENVIO",
                                                Types.NUMERIC));

                call.execute(

                                OraclePackageSupport.parameters()

                                                .addValue(
                                                                "P_ID_ENVIO",
                                                                idEnvio,
                                                                Types.NUMERIC));
        }

        /*
         * CONFIRMAR ENVIO DE FACTURA
         *
         * ESTADO ANTERIOR:
         * 107 - ENVIO EN PROCESO
         *
         * ESTADO NUEVO:
         * 108 - ENVIO EXITOSO
         *
         * ORACLE REGISTRA LA FECHA
         * DEL ENVIO Y LIMPIA EL ERROR.
         */

        public void confirmar(Long idEnvio) {

                var call = OraclePackageSupport.call(
                                jdbc,
                                "FIDE_CONFIRMAR_ENVIO_FACTURA_SP",

                                new SqlParameter(
                                                "P_ID_ENVIO",
                                                Types.NUMERIC));

                call.execute(

                                OraclePackageSupport.parameters()

                                                .addValue(
                                                                "P_ID_ENVIO",
                                                                idEnvio,
                                                                Types.NUMERIC));
        }

        /*
         * REGISTRAR ENVIO FALLIDO
         *
         * ESTADO ANTERIOR:
         * 107 - ENVIO EN PROCESO
         *
         * ESTADO NUEVO:
         * 109 - ENVIO FALLIDO
         *
         * ORACLE REGISTRA EL MENSAJE
         * DE ERROR DEL ENVIO.
         */

        public void fallar(
                        Long idEnvio,
                        String mensajeError) {

                var call = OraclePackageSupport.call(
                                jdbc,
                                "FIDE_FALLAR_ENVIO_FACTURA_SP",

                                new SqlParameter(
                                                "P_ID_ENVIO",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_MENSAJE_ERROR",
                                                Types.VARCHAR));

                call.execute(

                                OraclePackageSupport.parameters()

                                                .addValue(
                                                                "P_ID_ENVIO",
                                                                idEnvio,
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_MENSAJE_ERROR",
                                                                mensajeError,
                                                                Types.VARCHAR));
        }

        /*
         * REINTENTAR ENVIO DE FACTURA
         *
         * ESTADO ANTERIOR:
         * 109 - ENVIO FALLIDO
         *
         * ESTADO NUEVO:
         * 106 - ENVIO PENDIENTE
         *
         * CONSERVA EL MISMO IDENTIFICADOR
         * Y LA CANTIDAD DE INTENTOS.
         */

        public void reintentar(Long idEnvio) {

                var call = OraclePackageSupport.call(
                                jdbc,
                                "FIDE_REINTENTAR_ENVIO_FACTURA_SP",

                                new SqlParameter(
                                                "P_ID_ENVIO",
                                                Types.NUMERIC));

                call.execute(

                                OraclePackageSupport.parameters()

                                                .addValue(
                                                                "P_ID_ENVIO",
                                                                idEnvio,
                                                                Types.NUMERIC));
        }
}
