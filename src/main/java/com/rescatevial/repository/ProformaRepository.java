package com.rescatevial.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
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

        private final JdbcTemplate jdbc;

        public ProformaRepository(JdbcTemplate jdbc) {

                this.jdbc = jdbc;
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
         * EL PROCEDIMIENTO ALMACENADO
         * VALIDA EL INCIDENTE, BLOQUEA
         * SU REGISTRO Y VERIFICA QUE
         * LA VERSION NO ESTE DUPLICADA.
         *
         * RECUPERA EL IDENTIFICADOR
         * MEDIANTE UN PARAMETRO OUT.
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

                /*
                 * CONFIGURAR PROCEDIMIENTO ALMACENADO
                 * PARA CREAR PROFORMA Y RETORNAR SU ID.
                 */
                var call = procedimiento(
                                "FIDE_CREAR_PROFORMA_APP_SP")
                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_INCIDENTE",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_NUMERO_VERSION",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_TOTAL_ESTIMADO",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC));

                /*
                 * EJECUTAR PROCEDIMIENTO ALMACENADO
                 */
                Map<String, Object> resultado = call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_INCIDENTE",
                                                                proforma.getIdIncidente(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_NUMERO_VERSION",
                                                                proforma.getNumeroVersion(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_TOTAL_ESTIMADO",
                                                                proforma.getTotalEstimado(),
                                                                Types.NUMERIC));

                /*
                 * RECUPERAR IDENTIFICADOR GENERADO
                 * POR ORACLE.
                 */
                Object identificador = resultado.get(
                                "P_ID_PROFORMA");

                if (!(identificador instanceof Number numero)) {

                        throw new IllegalStateException(
                                        "Oracle no devolvio el ID de la proforma.");
                }

                Long idProforma;

                try {

                        idProforma = new BigDecimal(
                                        numero.toString()).longValueExact();

                } catch (ArithmeticException | NumberFormatException ex) {

                        throw new IllegalStateException(
                                        "Oracle devolvio un identificador no valido.",
                                        ex);
                }

                // VALIDAR IDENTIFICADOR GENERADO
                if (idProforma <= 0) {

                        throw new IllegalStateException(
                                        "El ID de la proforma generada no es valido.");
                }

                /*
                 * VERIFICAR PROFORMA REGISTRADA
                 * MEDIANTE PROCEDIMIENTO ALMACENADO.
                 */
                Proforma registrada = buscarPorId(idProforma)
                                .orElseThrow(() -> new IllegalStateException(
                                                "No se pudo verificar la proforma creada."));

                // VALIDAR DATOS DE LA PROFORMA REGISTRADA
                if (!proforma.getIdIncidente().equals(
                                registrada.getIdIncidente())

                                || !proforma.getNumeroVersion().equals(
                                                registrada.getNumeroVersion())

                                || !Long.valueOf(27L).equals(
                                                registrada.getIdEstado())) {

                        throw new IllegalStateException(
                                        "Los datos de la proforma registrada "
                                                        + "no coinciden con los datos enviados.");
                }

                // VALIDAR TOTAL ESTIMADO REGISTRADO
                if (registrada.getTotalEstimado() == null

                                || proforma.getTotalEstimado().compareTo(
                                                registrada.getTotalEstimado()) != 0) {

                        throw new IllegalStateException(
                                        "El total estimado registrado no coincide.");
                }

                // ASIGNAR IDENTIFICADOR GENERADO
                proforma.setIdProforma(idProforma);

                // RETORNAR IDENTIFICADOR
                return idProforma;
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