package com.rescatevial.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.MetodoPago;
import com.rescatevial.domain.Pago;

/*
 * MODULO DE PAGOS
 *
 * DESCRIPCION:
 * REPOSITORIO ENCARGADO DE GESTIONAR
 * LOS PAGOS Y METODOS DE PAGO
 * MEDIANTE LOS PROCEDIMIENTOS
 * ALMACENADOS DE ORACLE.
 *
 * INCLUYE CONSULTA Y BLOQUEO
 * DE FACTURAS PARA GARANTIZAR
 * LA INTEGRIDAD DE LOS PAGOS.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Repository
public class PagoRepository {

        private final JdbcTemplate jdbc;

        public PagoRepository(JdbcTemplate jdbc) {

                this.jdbc = jdbc;
        }

        /*
         * DATOS DE FACTURA
         *
         * DESCRIPCION:
         * ALMACENA EL TOTAL Y EL ESTADO
         * DE LA FACTURA CONSULTADA.
         */
        public record DatosFactura(
                        BigDecimal total,
                        Long idEstado) {
        }

        /*
         * CONFIGURAR PROCEDIMIENTO ALMACENADO
         */
        private SimpleJdbcCall procedimiento(String nombre) {

                return new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(nombre)
                                .withoutProcedureColumnMetaDataAccess();
        }

        /*
         * CONSULTAR FACTURA POR ID
         *
         * DESCRIPCION:
         * OBTIENE EL TOTAL Y EL ESTADO
         * DE UNA FACTURA MEDIANTE EL
         * PROCEDIMIENTO ALMACENADO.
         *
         * NO REALIZA BLOQUEOS SOBRE
         * EL REGISTRO CONSULTADO.
         */
        public DatosFactura consultarFactura(
                        Long idFactura) {

                // VALIDAR IDENTIFICADOR
                validarIdFactura(idFactura);

                var call = procedimiento(
                                "FIDE_OBTENER_FACTURA_POR_ID_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_FACTURA",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearDatosFactura(rs)));

                Map<String, Object> resultado = call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_FACTURA",
                                                                idFactura,
                                                                Types.NUMERIC));

                List<DatosFactura> facturas = cursor(resultado);

                // VALIDAR EXISTENCIA DE FACTURA
                if (facturas.isEmpty()) {

                        throw new IllegalArgumentException(
                                        "La factura indicada no existe.");
                }

                // VALIDAR RESULTADO UNICO
                if (facturas.size() != 1) {

                        throw new IllegalStateException(
                                        "Oracle devolvio mas de una factura "
                                                        + "para el identificador indicado.");
                }

                DatosFactura factura = facturas.get(0);

                // VALIDAR DATOS DEVUELTOS
                if (factura.total() == null
                                || factura.idEstado() == null) {

                        throw new IllegalStateException(
                                        "La factura contiene datos incompletos.");
                }

                return factura;
        }

        /*
         * BLOQUEAR FACTURA POR ID
         *
         * DESCRIPCION:
         * EJECUTA EL PROCEDIMIENTO
         * ALMACENADO QUE BLOQUEA
         * LA FACTURA MEDIANTE FOR UPDATE.
         *
         * EVITA QUE DOS OPERACIONES
         * DE PAGO MODIFIQUEN LA MISMA
         * FACTURA SIMULTANEAMENTE.
         *
         * EL BLOQUEO SE MANTIENE HASTA
         * FINALIZAR LA TRANSACCION.
         */
        @Transactional(propagation = Propagation.MANDATORY)
        public DatosFactura bloquearFactura(
                        Long idFactura) {

                // VALIDAR IDENTIFICADOR
                validarIdFactura(idFactura);

                /*
                 * CONFIGURAR PROCEDIMIENTO
                 * ALMACENADO DE BLOQUEO.
                 */
                var call = procedimiento(
                                "FIDE_BLOQUEAR_FACTURA_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_FACTURA",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_TOTAL_FACTURA",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC));

                /*
                 * EJECUTAR PROCEDIMIENTO
                 * ALMACENADO.
                 */
                Map<String, Object> resultado = call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_FACTURA",
                                                                idFactura,
                                                                Types.NUMERIC));

                /*
                 * RECUPERAR TOTAL Y ESTADO
                 * MEDIANTE PARAMETROS OUT.
                 */
                Object totalResultado = resultado.get(
                                "P_TOTAL_FACTURA");

                Object estadoResultado = resultado.get(
                                "P_ID_ESTADO");

                // VALIDAR TOTAL DEVUELTO
                if (!(totalResultado instanceof Number totalNumero)) {

                        throw new IllegalStateException(
                                        "Oracle no devolvio el total de la factura.");
                }

                // VALIDAR ESTADO DEVUELTO
                if (!(estadoResultado instanceof Number estadoNumero)) {

                        throw new IllegalStateException(
                                        "Oracle no devolvio el estado de la factura.");
                }

                BigDecimal totalFactura;
                Long idEstado;

                /*
                 * CONVERTIR LOS VALORES
                 * SIN PERDER PRECISION.
                 */
                try {

                        totalFactura = new BigDecimal(
                                        totalNumero.toString());

                        idEstado = new BigDecimal(
                                        estadoNumero.toString()).longValueExact();

                } catch (ArithmeticException | NumberFormatException ex) {

                        throw new IllegalStateException(
                                        "Oracle devolvio datos no validos "
                                                        + "para la factura.",
                                        ex);
                }

                // VALIDAR TOTAL DE FACTURA
                if (totalFactura.signum() < 0) {

                        throw new IllegalStateException(
                                        "El total de la factura no es valido.");
                }

                // VALIDAR ESTADO DE FACTURA
                if (idEstado <= 0) {

                        throw new IllegalStateException(
                                        "El estado de la factura no es valido.");
                }

                // RETORNAR DATOS DE FACTURA BLOQUEADA
                return new DatosFactura(
                                totalFactura,
                                idEstado);
        }

        /*
         * VALIDAR IDENTIFICADOR DE FACTURA
         */
        private static void validarIdFactura(
                        Long idFactura) {

                if (idFactura == null
                                || idFactura <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador de la factura no es valido.");
                }
        }

        /*
         * MAPEAR DATOS DE FACTURA
         *
         * DESCRIPCION:
         * CONVIERTE EL TOTAL Y EL ESTADO
         * DEL CURSOR DE ORACLE EN UN
         * OBJETO DATOSFACTURA.
         */
        private static DatosFactura mapearDatosFactura(
                        ResultSet rs)
                        throws SQLException {

                BigDecimal total = rs.getBigDecimal(
                                "TOTAL_FACTURA");

                Long idEstado = obtenerLong(
                                rs,
                                "ID_ESTADO");

                return new DatosFactura(
                                total,
                                idEstado);
        }

        /*
         * LISTAR TODOS LOS PAGOS
         */
        public List<Pago> listar() {

                var call = procedimiento(
                                "FIDE_OBTENER_PAGOS_SP")
                                .declareParameters(

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearPago(rs)));

                List<Pago> pagos = cursor(
                                call.execute(
                                                new MapSqlParameterSource()));

                List<MetodoPago> metodos = listarMetodosPago();

                // ASIGNAR NOMBRES DE METODOS DE PAGO
                for (Pago pago : pagos) {

                        asignarMetodoPago(pago, metodos);
                }

                return pagos;
        }

        /*
         * CONSULTAR PAGO POR IDENTIFICADOR
         *
         * DESCRIPCION:
         * UTILIZA LA LLAVE COMPUESTA
         * ID_FACTURA E ID_PAGO.
         */
        public Optional<Pago> buscarPorId(
                        Long idFactura,
                        Long idPago) {

                var call = procedimiento(
                                "FIDE_OBTENER_PAGO_POR_ID_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_FACTURA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_PAGO",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearPago(rs)));

                Map<String, Object> resultado = call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_FACTURA",
                                                                idFactura,
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_PAGO",
                                                                idPago,
                                                                Types.NUMERIC));

                Optional<Pago> pago = PagoRepository.<Pago>cursor(resultado)
                                .stream()
                                .findFirst();

                pago.ifPresent(p -> asignarMetodoPago(
                                p,
                                listarMetodosPago()));

                return pago;
        }

        /*
         * CONSULTAR PAGOS POR FACTURA
         *
         * DESCRIPCION:
         * INCLUYE PAGOS ACTIVOS E INACTIVOS
         * PARA CONSERVAR EL HISTORIAL.
         */
        public List<Pago> listarPorFactura(
                        Long idFactura) {

                return listar().stream()
                                .filter(pago -> Objects.equals(
                                                pago.getIdFactura(),
                                                idFactura))
                                .toList();
        }

        /*
         * CONSULTAR PAGOS ACTIVOS POR FACTURA
         */
        public List<Pago> listarActivosPorFactura(
                        Long idFactura) {

                return listarPorFactura(idFactura)
                                .stream()
                                .filter(pago -> pago.isActivo())
                                .toList();
        }

        /*
         * CALCULAR TOTAL PAGADO
         *
         * DESCRIPCION:
         * SUMA UNICAMENTE LOS PAGOS
         * QUE SE ENCUENTRAN ACTIVOS.
         */
        public BigDecimal obtenerTotalPagado(
                        Long idFactura) {

                return listarActivosPorFactura(idFactura)
                                .stream()
                                .map(pago -> pago.getMontoAportado())
                                .reduce(
                                                BigDecimal.ZERO,
                                                (acumulado, valor) -> acumulado.add(valor));
        }

        /*
         * REGISTRAR PAGO
         *
         * DESCRIPCION:
         * ORACLE GENERA EL ID DEL PAGO
         * Y VALIDA EL SALDO DE LA FACTURA.
         *
         * SI EL SALDO LLEGA A CERO,
         * ORACLE ACTUALIZA LA FACTURA
         * AL ESTADO PAGADA.
         */
        @Transactional(propagation = Propagation.MANDATORY)
        public void insertar(Pago pago) {

                var call = procedimiento(
                                "FIDE_INSERTAR_PAGOS_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_FACTURA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_PAGO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_FECHA_PAGO",
                                                                Types.DATE),

                                                new SqlParameter(
                                                                "P_HORA_PAGO",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_MONTO_APORTADO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_METODO_PAGO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC));

                /*
                 * EL ID DEL PAGO ES GENERADO
                 * POR LA SECUENCIA DE ORACLE.
                 */
                call.execute(
                                parametrosPago(pago, null));
        }

        /*
         * MODIFICAR PAGO
         *
         * DESCRIPCION:
         * PERMITE CORREGIR UN PAGO
         * REGISTRADO PREVIAMENTE.
         *
         * ORACLE RECALCULA EL SALDO
         * Y EL ESTADO DE LA FACTURA.
         *
         * OPERACION RESERVADA A PERSONAL
         * DEBIDAMENTE AUTORIZADO.
         */
        @Transactional(propagation = Propagation.MANDATORY)
        public void modificar(Pago pago) {

                var call = procedimiento(
                                "FIDE_MODIFICAR_PAGOS_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_FACTURA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_PAGO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_FECHA_PAGO",
                                                                Types.DATE),

                                                new SqlParameter(
                                                                "P_HORA_PAGO",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_MONTO_APORTADO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_METODO_PAGO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC));

                call.execute(
                                parametrosPago(
                                                pago,
                                                pago.getIdPago()));
        }

        /*
         * ANULAR PAGO
         *
         * DESCRIPCION:
         * REALIZA UNA ELIMINACION LOGICA.
         *
         * EL PAGO PASA A ESTADO INACTIVO
         * Y ORACLE RECALCULA EL SALDO.
         *
         * OPERACION RESERVADA A PERSONAL
         * DEBIDAMENTE AUTORIZADO.
         */
        @Transactional(propagation = Propagation.MANDATORY)
        public void anular(
                        Long idFactura,
                        Long idPago) {

                var call = procedimiento(
                                "FIDE_ELIMINAR_PAGOS_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_FACTURA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_PAGO",
                                                                Types.NUMERIC));

                call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_FACTURA",
                                                                idFactura,
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_PAGO",
                                                                idPago,
                                                                Types.NUMERIC));
        }

        /*
         * LISTAR TODOS LOS METODOS DE PAGO
         */
        public List<MetodoPago> listarMetodosPago() {

                var call = procedimiento(
                                "FIDE_OBTENER_METODOS_PAGO_SP")
                                .declareParameters(

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearMetodoPago(rs)));

                return cursor(
                                call.execute(
                                                new MapSqlParameterSource()));
        }

        /*
         * LISTAR METODOS DE PAGO ACTIVOS
         *
         * DESCRIPCION:
         * ESTOS SON LOS METODOS QUE
         * SE MOSTRARAN EN LA INTERFAZ.
         */
        public List<MetodoPago> listarMetodosActivos() {

                return listarMetodosPago()
                                .stream()
                                .filter(metodoPago -> metodoPago.isDisponible())
                                .toList();
        }

        /*
         * CONSULTAR METODO DE PAGO POR ID
         */
        public Optional<MetodoPago> buscarMetodoPago(
                        Long idMetodoPago) {

                return listarMetodosPago()
                                .stream()
                                .filter(metodo -> Objects.equals(
                                                metodo.getIdMetodoPago(),
                                                idMetodoPago))
                                .findFirst();
        }

        /*
         * CONFIGURAR PARAMETROS DEL PAGO
         *
         * DESCRIPCION:
         * PREPARA LOS PARAMETROS PARA
         * LOS PROCEDIMIENTOS DE INSERCION
         * Y MODIFICACION.
         */
        private MapSqlParameterSource parametrosPago(
                        Pago pago,
                        Long idPago) {

                return new MapSqlParameterSource()

                                .addValue(
                                                "P_ID_FACTURA",
                                                pago.getIdFactura(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_PAGO",
                                                idPago,
                                                Types.NUMERIC)

                                .addValue(
                                                "P_FECHA_PAGO",
                                                pago.getFechaPago() == null
                                                                ? null
                                                                : Date.valueOf(
                                                                                pago.getFechaPago()),
                                                Types.DATE)

                                .addValue(
                                                "P_HORA_PAGO",
                                                pago.getHoraPago(),
                                                Types.VARCHAR)

                                .addValue(
                                                "P_MONTO_APORTADO",
                                                pago.getMontoAportado(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_METODO_PAGO",
                                                pago.getIdMetodoPago(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_ESTADO",
                                                pago.getIdEstado(),
                                                Types.NUMERIC);
        }

        /*
         * MAPEAR INFORMACION DEL PAGO
         *
         * DESCRIPCION:
         * CONVIERTE LOS REGISTROS DEL
         * CURSOR DE ORACLE EN OBJETOS JAVA.
         */
        private static Pago mapearPago(
                        ResultSet rs)
                        throws SQLException {

                Pago pago = new Pago();

                // IDENTIFICADORES
                pago.setIdFactura(
                                obtenerLong(rs, "ID_FACTURA"));

                pago.setIdPago(
                                obtenerLong(rs, "ID_PAGO"));

                // FECHA DEL PAGO
                Date fecha = rs.getDate("FECHA_PAGO");

                pago.setFechaPago(
                                fecha == null
                                                ? null
                                                : fecha.toLocalDate());

                // HORA DEL PAGO
                pago.setHoraPago(
                                rs.getString("HORA_PAGO"));

                // MONTO APORTADO
                pago.setMontoAportado(
                                rs.getBigDecimal("MONTO_APORTADO"));

                // METODO DE PAGO
                pago.setIdMetodoPago(
                                obtenerLong(rs, "ID_METODO_PAGO"));

                // ESTADO DEL PAGO
                pago.setIdEstado(
                                obtenerLong(rs, "ID_ESTADO"));

                pago.setEstado(
                                obtenerNombreEstado(
                                                pago.getIdEstado()));

                return pago;
        }

        /*
         * MAPEAR METODO DE PAGO
         */
        private static MetodoPago mapearMetodoPago(
                        ResultSet rs)
                        throws SQLException {

                MetodoPago metodo = new MetodoPago();

                metodo.setIdMetodoPago(
                                obtenerLong(rs, "ID_METODO_PAGO"));

                metodo.setNombreMetodoPago(
                                rs.getString("NOMBRE_METODO_PAGO"));

                metodo.setIdEstado(
                                obtenerLong(rs, "ID_ESTADO"));

                metodo.setEstado(
                                obtenerNombreEstado(
                                                metodo.getIdEstado()));

                return metodo;
        }

        /*
         * ASIGNAR NOMBRE DEL METODO DE PAGO
         */
        private static void asignarMetodoPago(
                        Pago pago,
                        List<MetodoPago> metodos) {

                metodos.stream()
                                .filter(metodo -> Objects.equals(
                                                metodo.getIdMetodoPago(),
                                                pago.getIdMetodoPago()))
                                .findFirst()
                                .ifPresent(metodo -> pago.setMetodoPago(
                                                metodo.getNombreMetodoPago()));
        }

        /*
         * OBTENER NOMBRE DEL ESTADO
         */
        private static String obtenerNombreEstado(
                        Long idEstado) {

                if (Long.valueOf(1L).equals(idEstado)) {

                        return "ACTIVO";
                }

                if (Long.valueOf(2L).equals(idEstado)) {

                        return "INACTIVO";
                }

                return "DESCONOCIDO";
        }

        /*
         * CONVERTIR VALORES NUMERICOS
         *
         * DESCRIPCION:
         * CONSERVA LOS VALORES NULOS
         * DEVUELTOS POR ORACLE.
         */
        private static Long obtenerLong(
                        ResultSet rs,
                        String columna)
                        throws SQLException {

                long valor = rs.getLong(columna);

                return rs.wasNull()
                                ? null
                                : valor;
        }

        /*
         * RECUPERAR RESULTADOS DEL CURSOR
         */
        @SuppressWarnings("unchecked")
        private static <T> List<T> cursor(
                        Map<String, Object> resultado) {

                Object datos = resultado.get("P_RESULTADO");

                if (datos == null) {

                        throw new IllegalStateException(
                                        "Oracle no devolvio el cursor solicitado.");
                }

                return (List<T>) datos;
        }
}