
package com.rescatevial.repository;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.DetalleProforma;
import com.rescatevial.domain.Proforma;

/*
 * MODULO DE PROFORMAS
 *
 * DESCRIPCION:
 * REPOSITORIO ENCARGADO DE GESTIONAR
 * LAS PROFORMAS, DETALLES, AUTORIZACIONES
 * Y GENERACION AUTOMATICA DE FACTURAS
 * MEDIANTE PROCEDIMIENTOS ALMACENADOS.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Repository
public class ProformaRepository {

        private static final String PAQUETE = "FIDE_PROYECTO_FINAL_RESCATE_VIAL_CR_PCK";

        private final JdbcTemplate jdbc;

        public ProformaRepository(JdbcTemplate jdbc) {

                this.jdbc = jdbc;
        }

        /*
         * CONFIGURAR PROCEDIMIENTO ALMACENADO
         */
        private SimpleJdbcCall procedimiento(String nombre) {

                return new SimpleJdbcCall(jdbc)
                                .withCatalogName(PAQUETE)
                                .withProcedureName(nombre)
                                .withoutProcedureColumnMetaDataAccess();
        }

        /*
         * LISTAR TODAS LAS PROFORMAS
         */
        public List<Proforma> listar() {

                var call = procedimiento(
                                "FIDE_OBTENER_PROFORMAS_SP")
                                .declareParameters(
                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearProforma(
                                                                                rs, false, false)));

                return cursor(call.execute(
                                new MapSqlParameterSource()));
        }

        /*
         * CONSULTAR PROFORMA POR ID
         */
        public Optional<Proforma> buscarPorId(Long idProforma) {

                var call = procedimiento(
                                "FIDE_OBTENER_PROFORMAS_ID_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearProforma(
                                                                                rs, true, true)));

                Map<String, Object> resultado = call.execute(
                                new MapSqlParameterSource()
                                                .addValue(
                                                                "P_ID_PROFORMA",
                                                                idProforma,
                                                                Types.NUMERIC));

                Optional<Proforma> proforma = ProformaRepository.<Proforma>cursor(resultado)
                                .stream()
                                .findFirst();

                // CARGAR DETALLES DE LA PROFORMA
                proforma.ifPresent(p -> p.setDetalles(
                                listarDetalles(p.getIdProforma())));

                return proforma;
        }

        /*
         * CONSULTAR PROFORMAS POR INCIDENTE
         */
        public List<Proforma> listarPorIncidente(
                        Long idIncidente) {

                return listar().stream()
                                .filter(proforma -> idIncidente.equals(
                                                proforma.getIdIncidente()))
                                .toList();
        }

        /*
         * CONSULTAR PROFORMAS POR USUARIO
         *
         * DESCRIPCION:
         * PERMITE CONSULTAR LAS PROFORMAS
         * ASOCIADAS A LOS INCIDENTES
         * DEL USUARIO.
         */
        public List<Proforma> listarPorUsuario(
                        Long idUsuario) {

                var call = procedimiento(
                                "FIDE_OBTENER_PROFORMAS_USUARIO_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_USUARIO",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearProforma(
                                                                                rs, true, false)));

                return cursor(call.execute(
                                new MapSqlParameterSource()
                                                .addValue(
                                                                "P_ID_USUARIO",
                                                                idUsuario,
                                                                Types.NUMERIC)));
        }

        /*
         * CONSULTAR DETALLES DE PROFORMA
         */
        public List<DetalleProforma> listarDetalles(
                        Long idProforma) {

                var call = procedimiento(
                                "FIDE_OBTENER_DETALLE_PROFORMAS_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapearDetalle(rs)));

                return cursor(call.execute(
                                new MapSqlParameterSource()
                                                .addValue(
                                                                "P_ID_PROFORMA",
                                                                idProforma,
                                                                Types.NUMERIC)));
        }

        /*
         * INSERTAR PROFORMA
         *
         * DESCRIPCION:
         * REGISTRA UNA NUEVA PROFORMA
         * ASOCIADA A UN INCIDENTE.
         *
         * ORACLE ASIGNA AUTOMATICAMENTE
         * EL IDENTIFICADOR, LA FECHA
         * Y EL ESTADO PENDIENTE.
         *
         * RECUPERA EL IDENTIFICADOR MEDIANTE
         * CURRVAL EN LA MISMA SESION.
         */
        @Transactional(propagation = Propagation.MANDATORY)
        public Long insertar(Proforma proforma) {

                // VALIDAR PROFORMA
                if (proforma == null) {

                        throw new IllegalArgumentException(
                                        "La proforma es obligatoria.");
                }

                // VALIDAR INCIDENTE
                if (proforma.getIdIncidente() == null
                                || proforma.getIdIncidente() <= 0) {

                        throw new IllegalArgumentException(
                                        "El incidente indicado no es valido.");
                }

                // VALIDAR VERSION
                if (proforma.getNumeroVersion() == null
                                || proforma.getNumeroVersion() <= 0) {

                        throw new IllegalArgumentException(
                                        "La version indicada no es valida.");
                }

                // VALIDAR TOTAL ESTIMADO
                if (proforma.getTotalEstimado() == null
                                || proforma.getTotalEstimado().signum() <= 0) {

                        throw new IllegalArgumentException(
                                        "El total estimado debe ser mayor a cero.");
                }

                return jdbc.execute(
                                (ConnectionCallback<Long>) conexion -> {

                                        /*
                                         * BLOQUEAR INCIDENTE PARA EVITAR
                                         * CREACIONES SIMULTANEAS DESDE LA APP.
                                         */
                                        String bloqueo = "SELECT ID_INCIDENTE "
                                                        + "FROM FIDE_INCIDENTES_TB "
                                                        + "WHERE ID_INCIDENTE = ? "
                                                        + "FOR UPDATE";

                                        try (PreparedStatement sentenciaBloqueo = conexion.prepareStatement(bloqueo)) {

                                                sentenciaBloqueo.setLong(
                                                                1,
                                                                proforma.getIdIncidente());

                                                try (ResultSet resultado = sentenciaBloqueo.executeQuery()) {

                                                        if (!resultado.next()) {

                                                                throw new IllegalArgumentException(
                                                                                "El incidente indicado no existe.");
                                                        }
                                                }
                                        }

                                        /*
                                         * VERIFICAR VERSION DUPLICADA
                                         */
                                        String consultaVersion = "SELECT COUNT(*) "
                                                        + "FROM FIDE_PROFORMAS_TB "
                                                        + "WHERE ID_INCIDENTE = ? "
                                                        + "AND NUMERO_VERSION = ?";

                                        try (PreparedStatement sentenciaVersion = conexion
                                                        .prepareStatement(consultaVersion)) {

                                                sentenciaVersion.setLong(
                                                                1,
                                                                proforma.getIdIncidente());

                                                sentenciaVersion.setLong(
                                                                2,
                                                                proforma.getNumeroVersion());

                                                try (ResultSet resultado = sentenciaVersion.executeQuery()) {

                                                        if (!resultado.next()) {

                                                                throw new IllegalStateException(
                                                                                "No se pudo verificar la version.");
                                                        }

                                                        if (resultado.getInt(1) > 0) {

                                                                throw new IllegalStateException(
                                                                                "Ya existe una proforma "
                                                                                                + "con esa version.");
                                                        }
                                                }
                                        }

                                        /*
                                         * EJECUTAR PROCEDIMIENTO ALMACENADO
                                         * Y RECUPERAR IDENTIFICADOR GENERADO.
                                         */
                                        String sql = "BEGIN "
                                                        + PAQUETE
                                                        + ".FIDE_INSERTAR_PROFORMA_SP(?, ?, ?); "
                                                        + "SELECT FIDE_PROFORMAS_SEQ.CURRVAL "
                                                        + "INTO ? FROM DUAL; END;";

                                        try (CallableStatement sentencia = conexion.prepareCall(sql)) {

                                                // PARAMETROS DE ENTRADA
                                                sentencia.setLong(
                                                                1,
                                                                proforma.getIdIncidente());

                                                sentencia.setLong(
                                                                2,
                                                                proforma.getNumeroVersion());

                                                sentencia.setBigDecimal(
                                                                3,
                                                                proforma.getTotalEstimado());

                                                // PARAMETRO DE SALIDA
                                                sentencia.registerOutParameter(
                                                                4,
                                                                Types.NUMERIC);

                                                // EJECUTAR PROCEDIMIENTO
                                                sentencia.execute();

                                                // RECUPERAR IDENTIFICADOR
                                                long idProforma = sentencia.getLong(4);

                                                if (sentencia.wasNull()
                                                                || idProforma <= 0) {

                                                        throw new IllegalStateException(
                                                                        "Oracle no devolvio "
                                                                                        + "el ID de la proforma.");
                                                }

                                                /*
                                                 * VERIFICAR PROFORMA REGISTRADA
                                                 */
                                                String consulta = "SELECT COUNT(*) "
                                                                + "FROM FIDE_PROFORMAS_TB "
                                                                + "WHERE ID_PROFORMA = ? "
                                                                + "AND ID_INCIDENTE = ? "
                                                                + "AND NUMERO_VERSION = ? "
                                                                + "AND ID_ESTADO = 27";

                                                try (PreparedStatement verificacion = conexion
                                                                .prepareStatement(consulta)) {

                                                        verificacion.setLong(
                                                                        1,
                                                                        idProforma);

                                                        verificacion.setLong(
                                                                        2,
                                                                        proforma.getIdIncidente());

                                                        verificacion.setLong(
                                                                        3,
                                                                        proforma.getNumeroVersion());

                                                        try (ResultSet resultado = verificacion.executeQuery()) {

                                                                if (!resultado.next()
                                                                                || resultado.getInt(1) != 1) {

                                                                        throw new IllegalStateException(
                                                                                        "No se pudo verificar "
                                                                                                        + "la proforma creada.");
                                                                }
                                                        }
                                                }

                                                // ASIGNAR IDENTIFICADOR GENERADO
                                                proforma.setIdProforma(idProforma);

                                                // RETORNAR IDENTIFICADOR
                                                return idProforma;
                                        }
                                });
        }

        /*
         * INSERTAR DETALLE DE PROFORMA
         *
         * DESCRIPCION:
         * REGISTRA UN SERVICIO O REPUESTO
         * ASOCIADO A UNA PROFORMA.
         */
        public void insertarDetalle(
                        DetalleProforma detalle) {

                var call = procedimiento(
                                "FIDE_INSERTAR_DETALLE_PROFORMA_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_CONCEPTO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_REPUESTO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_DESCRIPCION",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_CANTIDAD",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_PRECIO_UNITARIO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC));

                call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_PROFORMA",
                                                                detalle.getIdProforma(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_CONCEPTO",
                                                                detalle.getIdConcepto(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_REPUESTO",
                                                                detalle.getIdRepuesto(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_DESCRIPCION",
                                                                detalle.getDescripcion(),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_CANTIDAD",
                                                                detalle.getCantidad(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_PRECIO_UNITARIO",
                                                                detalle.getPrecioUnitario(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_ESTADO",
                                                                detalle.getIdEstado(),
                                                                Types.NUMERIC));
        }

        /*
         * ACTUALIZAR TOTAL DE PROFORMA
         *
         * DESCRIPCION:
         * EJECUTA EL PROCEDIMIENTO QUE
         * CALCULA EL TOTAL DE LOS DETALLES
         * REGISTRADOS EN ORACLE.
         */
        public void actualizarTotal(Long idProforma) {

                var call = procedimiento(
                                "FIDE_ACTUALIZAR_TOTAL_PROFORMA_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC));

                call.execute(
                                new MapSqlParameterSource()
                                                .addValue(
                                                                "P_ID_PROFORMA",
                                                                idProforma,
                                                                Types.NUMERIC));
        }

        /*
         * REGISTRAR AUTORIZACION DE PROFORMA
         *
         * DESCRIPCION:
         * REGISTRA LA DECISION DEL CLIENTE
         * SOBRE UNA PROFORMA PENDIENTE.
         *
         * DECISIONES:
         * APROBADA
         * RECHAZADA
         */
        public void registrarAutorizacion(
                        Long idProforma,
                        Long idUsuario,
                        String decision,
                        String observaciones) {

                var call = procedimiento(
                                "FIDE_INSERTAR_AUTORIZACION_PROFORMA_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_USUARIO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_DECISION",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_OBSERVACIONES",
                                                                Types.VARCHAR));

                call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_PROFORMA",
                                                                idProforma,
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_USUARIO",
                                                                idUsuario,
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_DECISION",
                                                                decision,
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_OBSERVACIONES",
                                                                observaciones,
                                                                Types.VARCHAR));
        }

        /*
         * GENERAR FACTURA DESDE PROFORMA
         *
         * DESCRIPCION:
         * EJECUTA EL PROCEDIMIENTO QUE
         * GENERA LA VENTA, LOS DETALLES
         * DE VENTA Y LA FACTURA.
         *
         * LA PROFORMA DEBE ESTAR APROBADA.
         */
        public void generarFactura(Long idProforma) {

                var call = procedimiento(
                                "FIDE_GENERAR_FACTURA_PROFORMA_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC));

                call.execute(
                                new MapSqlParameterSource()
                                                .addValue(
                                                                "P_ID_PROFORMA",
                                                                idProforma,
                                                                Types.NUMERIC));
        }

        /*
         * MAPEAR INFORMACION DE PROFORMA
         *
         * DESCRIPCION:
         * CONVIERTE LOS REGISTROS DEL
         * CURSOR DE ORACLE EN OBJETOS JAVA.
         */
        private static Proforma mapearProforma(
                        ResultSet rs,
                        boolean incluirFechas,
                        boolean incluirAutorizador)
                        throws SQLException {

                Proforma proforma = new Proforma();

                // IDENTIFICADORES
                proforma.setIdProforma(
                                obtenerLong(rs, "ID_PROFORMA"));

                proforma.setIdIncidente(
                                obtenerLong(rs, "ID_INCIDENTE"));

                proforma.setNumeroVersion(
                                obtenerLong(rs, "NUMERO_VERSION"));

                // FECHA DE CREACION
                proforma.setFechaCreacion(
                                obtenerFecha(rs, "FECHA_CREACION"));

                // FECHAS ADICIONALES
                if (incluirFechas) {

                        proforma.setFechaEnvio(
                                        obtenerFecha(rs, "FECHA_ENVIO"));

                        proforma.setFechaRespuesta(
                                        obtenerFecha(rs, "FECHA_RESPUESTA"));
                }

                // USUARIO AUTORIZADOR
                if (incluirAutorizador) {

                        proforma.setIdUsuarioAutoriza(
                                        obtenerLong(
                                                        rs,
                                                        "ID_USUARIO_AUTORIZA"));
                }

                // TOTAL ESTIMADO
                proforma.setTotalEstimado(
                                rs.getBigDecimal("TOTAL_ESTIMADO"));

                // ESTADO DE LA PROFORMA
                String estado = rs.getString("NOMBRE_ESTADO");

                proforma.setEstado(estado);

                proforma.setIdEstado(
                                obtenerIdEstado(estado));

                return proforma;
        }

        /*
         * MAPEAR DETALLE DE PROFORMA
         */
        private static DetalleProforma mapearDetalle(
                        ResultSet rs)
                        throws SQLException {

                DetalleProforma detalle = new DetalleProforma();

                detalle.setIdDetalleProforma(
                                obtenerLong(
                                                rs,
                                                "ID_DETALLE_PROFORMA"));

                detalle.setIdProforma(
                                obtenerLong(rs, "ID_PROFORMA"));

                detalle.setIdConcepto(
                                obtenerLong(rs, "ID_CONCEPTO"));

                detalle.setIdRepuesto(
                                obtenerLong(rs, "ID_REPUESTO"));

                detalle.setDescripcion(
                                rs.getString("DESCRIPCION"));

                detalle.setCantidad(
                                rs.getBigDecimal("CANTIDAD"));

                detalle.setPrecioUnitario(
                                rs.getBigDecimal("PRECIO_UNITARIO"));

                detalle.setIdEstado(
                                obtenerLong(rs, "ID_ESTADO"));

                return detalle;
        }

        /*
         * OBTENER IDENTIFICADOR DEL ESTADO
         *
         * DESCRIPCION:
         * LOS PROCEDIMIENTOS DE CONSULTA
         * DEVUELVEN EL NOMBRE DEL ESTADO.
         *
         * SE CONVIERTE AL IDENTIFICADOR
         * CORRESPONDIENTE DE ORACLE.
         */
        private static Long obtenerIdEstado(
                        String estado) {

                if (estado == null) {

                        return null;
                }

                String nombre = java.text.Normalizer.normalize(
                                estado.trim(),
                                java.text.Normalizer.Form.NFD)
                                .replaceAll("\\p{M}", "")
                                .toUpperCase(java.util.Locale.ROOT);

                return switch (nombre) {

                        case "COTIZACION PENDIENTE" -> 27L;

                        case "COTIZACION APROBADA" -> 24L;

                        case "COTIZACION RECHAZADA" -> 28L;

                        case "COTIZACION FACTURADA" -> 81L;

                        default -> null;
                };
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
         * CONVERTIR FECHAS DE ORACLE
         */
        private static LocalDateTime obtenerFecha(
                        ResultSet rs,
                        String columna)
                        throws SQLException {

                Timestamp fecha = rs.getTimestamp(columna);

                return fecha == null
                                ? null
                                : fecha.toLocalDateTime();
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
                                        "Oracle no devolvio el cursor de proformas.");
                }

                return (List<T>) datos;
        }
}
