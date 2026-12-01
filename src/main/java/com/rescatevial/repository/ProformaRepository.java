package com.rescatevial.repository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.sql.Types;
import java.text.Normalizer;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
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

        private static final Long ESTADO_ACTIVO = 1L;

        private static final Long COTIZACION_PENDIENTE = 27L;

        private static final Long COTIZACION_APROBADA = 24L;

        private static final Long COTIZACION_RECHAZADA = 28L;

        private static final Long COTIZACION_FACTURADA = 81L;

        private static final BigDecimal LIMITE_IMPORTE = new BigDecimal("999999.9999");

        private static final BigDecimal LIMITE_CANTIDAD = new BigDecimal("99999999.99");

        /*
         * CONSTRUCTOR DEL REPOSITORIO
         */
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
         *
         * DESCRIPCION:
         * RECUPERA LAS CABECERAS DE LAS
         * PROFORMAS REGISTRADAS EN ORACLE.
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
         *
         * DESCRIPCION:
         * RECUPERA LA INFORMACION COMPLETA
         * DE UNA PROFORMA Y SUS DETALLES.
         */
        public Optional<Proforma> buscarPorId(
                        Long idProforma) {

                validarIdentificador(
                                idProforma,
                                "La proforma");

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

                List<Proforma> proformas = ProformaRepository.<Proforma>cursor(resultado);

                // VALIDAR RESULTADOS DEVUELTOS POR ORACLE
                if (proformas.isEmpty()) {

                        return Optional.empty();
                }

                if (proformas.size() != 1) {

                        throw new IllegalStateException(
                                        "Oracle devolvio mas de una proforma "
                                                        + "para el identificador solicitado.");
                }

                Proforma proforma = proformas.getFirst();

                // VALIDAR IDENTIFICADOR RECUPERADO
                if (!idProforma.equals(
                                proforma.getIdProforma())) {

                        throw new IllegalStateException(
                                        "La proforma recuperada no coincide "
                                                        + "con el identificador solicitado.");
                }

                // CARGAR DETALLES DE LA PROFORMA
                cargarDetalles(proforma);

                return Optional.of(proforma);
        }

        /*
         * CONSULTAR PROFORMAS POR INCIDENTE
         *
         * DESCRIPCION:
         * RECUPERA LAS PROFORMAS ASOCIADAS
         * A UN INCIDENTE, INCLUYENDO LOS
         * SERVICIOS Y REPUESTOS REGISTRADOS.
         */
        public List<Proforma> listarPorIncidente(
                        Long idIncidente) {

                validarIdentificador(
                                idIncidente,
                                "El incidente");

                List<Proforma> proformas = listar()

                                .stream()

                                .filter(proforma -> idIncidente.equals(
                                                proforma.getIdIncidente()))

                                .toList();

                // CARGAR DETALLES DE CADA PROFORMA
                proformas.forEach(this::cargarDetalles);

                return proformas;
        }

        /*
         * CONSULTAR PROFORMAS POR USUARIO
         *
         * DESCRIPCION:
         * RECUPERA LAS PROFORMAS ASOCIADAS
         * A LOS INCIDENTES SOLICITADOS
         * POR EL CLIENTE.
         *
         * INCLUYE LOS DETALLES NECESARIOS
         * PARA VISUALIZAR Y AUTORIZAR
         * LA COTIZACION DESDE EL PORTAL.
         */
        public List<Proforma> listarPorUsuario(
                        Long idUsuario) {

                validarIdentificador(
                                idUsuario,
                                "El usuario");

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

                List<Proforma> proformas = ProformaRepository.<Proforma>cursor(

                                call.execute(

                                                new MapSqlParameterSource()

                                                                .addValue(
                                                                                "P_ID_USUARIO",
                                                                                idUsuario,
                                                                                Types.NUMERIC)));

                // CARGAR DETALLES DE LAS PROFORMAS
                proformas.forEach(this::cargarDetalles);

                return proformas;
        }

        /*
         * CONSULTAR PROFORMAS PENDIENTES
         * POR USUARIO
         *
         * DESCRIPCION:
         * PERMITE MOSTRAR NOTIFICACIONES
         * DE COTIZACIONES PENDIENTES
         * EN EL PORTAL DEL CLIENTE.
         */
        public List<Proforma> listarPendientesPorUsuario(
                        Long idUsuario) {

                return listarPorUsuario(idUsuario)

                                .stream()

                                .filter(proforma -> COTIZACION_PENDIENTE.equals(
                                                proforma.getIdEstado()))

                                .toList();
        }

        /*
         * CONSULTAR PROFORMAS FACTURADAS
         * POR USUARIO
         */
        public List<Proforma> listarFacturadasPorUsuario(
                        Long idUsuario) {

                return listarPorUsuario(idUsuario)

                                .stream()

                                .filter(proforma -> COTIZACION_FACTURADA.equals(
                                                proforma.getIdEstado()))

                                .toList();
        }

        /*
         * CONTAR PROFORMAS PENDIENTES
         *
         * DESCRIPCION:
         * RETORNA LA CANTIDAD DE PROFORMAS
         * QUE REQUIEREN LA AUTORIZACION
         * DEL CLIENTE.
         */
        public long contarPendientesPorUsuario(
                        Long idUsuario) {

                return listarPendientesPorUsuario(
                                idUsuario).size();
        }

        /*
         * CONSULTAR PROFORMA DE UN CLIENTE
         *
         * DESCRIPCION:
         * SOLAMENTE RETORNA LA PROFORMA
         * CUANDO PERTENECE A UN INCIDENTE
         * SOLICITADO POR EL USUARIO.
         */
        public Optional<Proforma> buscarPorUsuarioYId(
                        Long idUsuario,
                        Long idProforma) {

                validarIdentificador(
                                idUsuario,
                                "El usuario");

                validarIdentificador(
                                idProforma,
                                "La proforma");

                return listarPorUsuario(idUsuario)

                                .stream()

                                .filter(proforma -> idProforma.equals(
                                                proforma.getIdProforma()))

                                .findFirst();
        }

        /*
         * CONSULTAR DETALLES DE PROFORMA
         */
        public List<DetalleProforma> listarDetalles(
                        Long idProforma) {

                validarIdentificador(
                                idProforma,
                                "La proforma");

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

                List<DetalleProforma> detalles = ProformaRepository.<DetalleProforma>cursor(

                                call.execute(

                                                new MapSqlParameterSource()

                                                                .addValue(
                                                                                "P_ID_PROFORMA",
                                                                                idProforma,
                                                                                Types.NUMERIC)));

                // VALIDAR QUE LOS DETALLES CORRESPONDAN
                // A LA PROFORMA SOLICITADA
                for (DetalleProforma detalle : detalles) {

                        if (!idProforma.equals(
                                        detalle.getIdProforma())) {

                                throw new IllegalStateException(
                                                "Oracle devolvio un detalle "
                                                                + "que no pertenece a la proforma.");
                        }
                }

                return detalles;
        }

        /*
         * CONSULTAR DETALLES ACTIVOS
         *
         * DESCRIPCION:
         * RECUPERA LOS SERVICIOS Y REPUESTOS
         * ACTIVOS DE UNA PROFORMA.
         */
        public List<DetalleProforma> listarDetallesActivos(
                        Long idProforma) {

                return listarDetalles(idProforma)

                                .stream()

                                .filter(detalle -> ESTADO_ACTIVO.equals(
                                                detalle.getIdEstado()))

                                .toList();
        }

        /*
         * CARGAR DETALLES DE PROFORMA
         */
        private void cargarDetalles(Proforma proforma) {

                if (proforma == null) {

                        throw new IllegalArgumentException(
                                        "La proforma es obligatoria.");
                }

                proforma.setDetalles(

                                listarDetalles(
                                                proforma.getIdProforma()));
        }

        /*
         * CALCULAR TOTAL DE DETALLES ACTIVOS
         *
         * DESCRIPCION:
         * CALCULA EL IMPORTE DE LOS SERVICIOS
         * Y REPUESTOS ACTIVOS RECUPERADOS
         * DESDE ORACLE.
         *
         * NO MODIFICA EL TOTAL REGISTRADO
         * EN LA BASE DE DATOS.
         */
        public BigDecimal calcularTotalDetalles(
                        Long idProforma) {

                BigDecimal total = BigDecimal.ZERO;

                List<DetalleProforma> detalles = listarDetallesActivos(idProforma);

                for (DetalleProforma detalle : detalles) {

                        if (detalle.getCantidad() == null

                                        || detalle.getPrecioUnitario() == null

                                        || detalle.getCantidad().signum() <= 0

                                        || detalle.getPrecioUnitario().signum() < 0) {

                                throw new IllegalStateException(
                                                "La proforma contiene un detalle "
                                                                + "con importes no validos.");
                        }

                        BigDecimal subtotal = detalle.getCantidad()

                                        .multiply(
                                                        detalle.getPrecioUnitario());

                        total = total.add(subtotal);
                }

                return total;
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
                validarIdentificador(
                                proforma.getIdIncidente(),
                                "El incidente");

                // VALIDAR VERSION
                validarIdentificador(
                                proforma.getNumeroVersion(),
                                "La version");

                // VALIDAR TOTAL ESTIMADO
                validarImporte(
                                proforma.getTotalEstimado(),
                                "El total estimado",
                                false);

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

                } catch (ArithmeticException
                                | NumberFormatException ex) {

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
                                                "No se pudo verificar "
                                                                + "la proforma creada."));

                // VALIDAR DATOS DE LA PROFORMA REGISTRADA
                if (!proforma.getIdIncidente().equals(
                                registrada.getIdIncidente())

                                || !proforma.getNumeroVersion().equals(
                                                registrada.getNumeroVersion())

                                || !COTIZACION_PENDIENTE.equals(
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

                // ASIGNAR ESTADO REGISTRADO
                proforma.setIdEstado(
                                registrada.getIdEstado());

                proforma.setEstado(
                                registrada.getEstado());

                proforma.setFechaCreacion(
                                registrada.getFechaCreacion());

                return idProforma;
        }

        /*
         * INSERTAR DETALLE DE PROFORMA
         *
         * DESCRIPCION:
         * REGISTRA UN SERVICIO O REPUESTO
         * ASOCIADO A UNA PROFORMA.
         */
        @Transactional(propagation = Propagation.MANDATORY)
        public void insertarDetalle(
                        DetalleProforma detalle) {

                // VALIDAR DETALLE
                if (detalle == null) {

                        throw new IllegalArgumentException(
                                        "El detalle de la proforma es obligatorio.");
                }

                validarIdentificador(
                                detalle.getIdProforma(),
                                "La proforma");

                /*
                 * VALIDAR QUE EL DETALLE CORRESPONDA
                 * A UN SERVICIO O A UN REPUESTO,
                 * PERO NO A AMBOS SIMULTANEAMENTE.
                 */
                boolean tieneConcepto = detalle.getIdConcepto() != null;

                boolean tieneRepuesto = detalle.getIdRepuesto() != null;

                if (tieneConcepto == tieneRepuesto) {

                        throw new IllegalArgumentException(
                                        "El detalle debe corresponder "
                                                        + "a un servicio o a un repuesto.");
                }

                if (tieneConcepto) {

                        validarIdentificador(
                                        detalle.getIdConcepto(),
                                        "El concepto");
                }

                if (tieneRepuesto) {

                        validarIdentificador(
                                        detalle.getIdRepuesto(),
                                        "El repuesto");
                }

                // VALIDAR DESCRIPCION
                if (detalle.getDescripcion() == null

                                || detalle.getDescripcion().isBlank()) {

                        throw new IllegalArgumentException(
                                        "La descripcion del detalle es obligatoria.");
                }

                // VALIDAR CANTIDAD
                validarCantidad(
                                detalle.getCantidad());

                // VALIDAR PRECIO UNITARIO
                validarImporte(
                                detalle.getPrecioUnitario(),
                                "El precio unitario",
                                true);

                // VALIDAR SUBTOTAL
                BigDecimal subtotal = detalle.getCantidad()

                                .multiply(
                                                detalle.getPrecioUnitario());

                validarImporte(
                                subtotal,
                                "El subtotal",
                                true);

                // ASIGNAR ESTADO ACTIVO CUANDO NO SE INDICA
                if (detalle.getIdEstado() == null) {

                        detalle.setIdEstado(ESTADO_ACTIVO);
                }

                validarIdentificador(
                                detalle.getIdEstado(),
                                "El estado");

                /*
                 * CONFIGURAR PROCEDIMIENTO ALMACENADO
                 */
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

                /*
                 * EJECUTAR PROCEDIMIENTO ALMACENADO
                 */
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
                                                                detalle.getDescripcion().trim(),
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
        @Transactional(propagation = Propagation.MANDATORY)
        public void actualizarTotal(Long idProforma) {

                validarIdentificador(
                                idProforma,
                                "La proforma");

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
        @Transactional(propagation = Propagation.MANDATORY)
        public void registrarAutorizacion(
                        Long idProforma,
                        Long idUsuario,
                        String decision,
                        String observaciones) {

                // VALIDAR IDENTIFICADORES
                validarIdentificador(
                                idProforma,
                                "La proforma");

                validarIdentificador(
                                idUsuario,
                                "El usuario");

                // VALIDAR DECISION
                if (decision == null

                                || decision.isBlank()) {

                        throw new IllegalArgumentException(
                                        "La decision del cliente es obligatoria.");
                }

                String decisionNormalizada = decision.trim()

                                .toUpperCase(Locale.ROOT);

                if (!"APROBADA".equals(decisionNormalizada)

                                && !"RECHAZADA".equals(decisionNormalizada)) {

                        throw new IllegalArgumentException(
                                        "La decision debe ser APROBADA o RECHAZADA.");
                }

                /*
                 * VALIDAR QUE LA PROFORMA
                 * PERTENEZCA AL CLIENTE.
                 */
                Proforma proforma = buscarPorUsuarioYId(
                                idUsuario,
                                idProforma)

                                .orElseThrow(() -> new IllegalArgumentException(
                                                "La proforma no esta disponible "
                                                                + "para el usuario indicado."));

                // VALIDAR ESTADO PENDIENTE
                if (!COTIZACION_PENDIENTE.equals(
                                proforma.getIdEstado())) {

                        throw new IllegalStateException(
                                        "La proforma ya no se encuentra pendiente.");
                }

                /*
                 * NORMALIZAR OBSERVACIONES
                 */
                String observacionesNormalizadas = observaciones == null

                                || observaciones.isBlank()

                                                ? null

                                                : observaciones.trim();

                /*
                 * CONFIGURAR PROCEDIMIENTO ALMACENADO
                 */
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

                /*
                 * EJECUTAR PROCEDIMIENTO ALMACENADO
                 */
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
                                                                decisionNormalizada,
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_OBSERVACIONES",
                                                                observacionesNormalizadas,
                                                                Types.VARCHAR));

                /*
                 * VERIFICAR ESTADO DESPUES
                 * DE REGISTRAR LA AUTORIZACION.
                 */
                Proforma actualizada = buscarPorId(idProforma)

                                .orElseThrow(() -> new IllegalStateException(
                                                "No se pudo verificar "
                                                                + "la autorizacion registrada."));

                Long estadoEsperado = "APROBADA".equals(decisionNormalizada)

                                ? COTIZACION_APROBADA

                                : COTIZACION_RECHAZADA;

                if (!estadoEsperado.equals(
                                actualizada.getIdEstado())) {

                        throw new IllegalStateException(
                                        "Oracle no confirmo correctamente "
                                                        + "la decision de la proforma.");
                }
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
        @Transactional(propagation = Propagation.MANDATORY)
        public void generarFactura(Long idProforma) {

                validarIdentificador(
                                idProforma,
                                "La proforma");

                // CONSULTAR PROFORMA
                Proforma proforma = buscarPorId(idProforma)

                                .orElseThrow(() -> new IllegalArgumentException(
                                                "La proforma indicada no existe."));

                // VALIDAR QUE NO ESTE FACTURADA
                if (COTIZACION_FACTURADA.equals(
                                proforma.getIdEstado())) {

                        throw new IllegalStateException(
                                        "La proforma ya fue facturada.");
                }

                // VALIDAR ESTADO APROBADO
                if (!COTIZACION_APROBADA.equals(
                                proforma.getIdEstado())) {

                        throw new IllegalStateException(
                                        "La proforma debe estar aprobada "
                                                        + "antes de generar la factura.");
                }

                // VALIDAR DETALLES ACTIVOS
                List<DetalleProforma> detallesActivos = proforma.getDetalles()

                                .stream()

                                .filter(detalle -> ESTADO_ACTIVO.equals(
                                                detalle.getIdEstado()))

                                .toList();

                if (detallesActivos.isEmpty()) {

                        throw new IllegalStateException(
                                        "No se puede generar una factura "
                                                        + "sin detalles activos.");
                }

                // VALIDAR TOTAL
                validarImporte(
                                proforma.getTotalEstimado(),
                                "El total de la proforma",
                                false);

                BigDecimal totalDetalles = calcularTotalDetalles(idProforma);

                if (totalDetalles.compareTo(
                                proforma.getTotalEstimado()) != 0) {

                        throw new IllegalStateException(
                                        "El total de los detalles no coincide "
                                                        + "con el total de la proforma.");
                }

                /*
                 * CONFIGURAR PROCEDIMIENTO ALMACENADO
                 */
                var call = procedimiento(
                                "FIDE_GENERAR_FACTURA_PROFORMA_SP")

                                .declareParameters(

                                                new SqlParameter(
                                                                "P_ID_PROFORMA",
                                                                Types.NUMERIC));

                /*
                 * EJECUTAR GENERACION DE FACTURA
                 */
                call.execute(

                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_PROFORMA",
                                                                idProforma,
                                                                Types.NUMERIC));

                /*
                 * VERIFICAR ESTADO FACTURADO
                 */
                Proforma facturada = buscarPorId(idProforma)

                                .orElseThrow(() -> new IllegalStateException(
                                                "No se pudo verificar "
                                                                + "la proforma facturada."));

                if (!COTIZACION_FACTURADA.equals(
                                facturada.getIdEstado())) {

                        throw new IllegalStateException(
                                        "Oracle no confirmo la generacion "
                                                        + "de la factura.");
                }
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

                // NOMBRE DEL ESTADO
                String estado = rs.getString("NOMBRE_ESTADO");

                proforma.setEstado(estado);

                /*
                 * RECUPERAR IDENTIFICADOR DEL ESTADO
                 *
                 * SI EL CURSOR DEVUELVE ID_ESTADO,
                 * SE UTILIZA DIRECTAMENTE EL VALOR
                 * REGISTRADO EN ORACLE.
                 *
                 * SI NO EXISTE LA COLUMNA,
                 * SE UTILIZA EL NOMBRE DEL ESTADO
                 * PARA CONSERVAR COMPATIBILIDAD
                 * CON LOS PROCEDIMIENTOS ANTERIORES.
                 */
                Long idEstado;

                if (existeColumna(rs, "ID_ESTADO")) {

                        idEstado = obtenerLong(
                                        rs,
                                        "ID_ESTADO");

                        if (idEstado == null) {

                                throw new SQLException(
                                                "Oracle devolvio una proforma "
                                                                + "sin identificador de estado.");
                        }

                        Long idEstadoPorNombre = obtenerIdEstado(estado);

                        if (idEstadoPorNombre != null

                                        && !idEstadoPorNombre.equals(idEstado)) {

                                throw new SQLException(
                                                "El identificador del estado "
                                                                + "no coincide con su nombre.");
                        }

                } else {

                        idEstado = obtenerIdEstado(estado);
                }

                proforma.setIdEstado(idEstado);

                return proforma;
        }

        /*
         * MAPEAR DETALLE DE PROFORMA
         *
         * DESCRIPCION:
         * RECUPERA LA INFORMACION DE LOS
         * SERVICIOS Y REPUESTOS ASOCIADOS
         * A UNA PROFORMA.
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
         * PERMITE CONSERVAR COMPATIBILIDAD
         * CON LOS PROCEDIMIENTOS QUE
         * SOLAMENTE DEVUELVEN EL NOMBRE
         * DEL ESTADO.
         */
        private static Long obtenerIdEstado(
                        String estado) {

                if (estado == null

                                || estado.isBlank()) {

                        return null;
                }

                String nombre = Normalizer.normalize(

                                estado.trim(),

                                Normalizer.Form.NFD)

                                .replaceAll("\\p{M}", "")

                                .toUpperCase(Locale.ROOT);

                return switch (nombre) {

                        case "COTIZACION PENDIENTE" ->
                                COTIZACION_PENDIENTE;

                        case "COTIZACION APROBADA" ->
                                COTIZACION_APROBADA;

                        case "COTIZACION RECHAZADA" ->
                                COTIZACION_RECHAZADA;

                        case "COTIZACION FACTURADA" ->
                                COTIZACION_FACTURADA;

                        default -> null;
                };
        }

        /*
         * VERIFICAR EXISTENCIA DE COLUMNA
         *
         * DESCRIPCION:
         * PERMITE IDENTIFICAR LAS COLUMNAS
         * DISPONIBLES EN EL CURSOR
         * DEVUELTO POR ORACLE.
         */
        private static boolean existeColumna(
                        ResultSet rs,
                        String columna)
                        throws SQLException {

                ResultSetMetaData metadata = rs.getMetaData();

                for (int i = 1;

                                i <= metadata.getColumnCount();

                                i++) {

                        String etiqueta = metadata.getColumnLabel(i);

                        String nombre = metadata.getColumnName(i);

                        if (columna.equalsIgnoreCase(etiqueta)

                                        || columna.equalsIgnoreCase(nombre)) {

                                return true;
                        }
                }

                return false;
        }

        /*
         * VALIDAR IDENTIFICADORES
         */
        private static void validarIdentificador(
                        Long identificador,
                        String nombre) {

                if (identificador == null

                                || identificador <= 0) {

                        throw new IllegalArgumentException(
                                        nombre + " indicado no es valido.");
                }
        }

        /*
         * VALIDAR CANTIDADES
         */
        private static void validarCantidad(
                        BigDecimal cantidad) {

                if (cantidad == null

                                || cantidad.signum() <= 0) {

                        throw new IllegalArgumentException(
                                        "La cantidad debe ser mayor a cero.");
                }

                if (cantidad.compareTo(
                                LIMITE_CANTIDAD) > 0) {

                        throw new IllegalArgumentException(
                                        "La cantidad supera el limite permitido.");
                }

                if (cantidad.stripTrailingZeros().scale() > 2) {

                        throw new IllegalArgumentException(
                                        "La cantidad permite un maximo "
                                                        + "de dos decimales.");
                }
        }

        /*
         * VALIDAR IMPORTES MONETARIOS
         */
        private static void validarImporte(
                        BigDecimal importe,
                        String nombre,
                        boolean permitirCero) {

                if (importe == null) {

                        throw new IllegalArgumentException(
                                        nombre + " es obligatorio.");
                }

                if (importe.signum() < 0) {

                        throw new IllegalArgumentException(
                                        nombre + " no puede ser negativo.");
                }

                if (!permitirCero

                                && importe.signum() == 0) {

                        throw new IllegalArgumentException(
                                        nombre + " debe ser mayor a cero.");
                }

                if (importe.compareTo(
                                LIMITE_IMPORTE) > 0) {

                        throw new IllegalArgumentException(
                                        nombre + " supera el limite permitido.");
                }

                if (importe.stripTrailingZeros().scale() > 4) {

                        throw new IllegalArgumentException(
                                        nombre + " permite un maximo "
                                                        + "de cuatro decimales.");
                }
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

                if (resultado == null) {

                        throw new IllegalStateException(
                                        "Oracle no devolvio resultados.");
                }

                Object datos = resultado.get("P_RESULTADO");

                if (!(datos instanceof List<?>)) {

                        throw new IllegalStateException(
                                        "Oracle no devolvio un cursor "
                                                        + "de proformas valido.");
                }

                return (List<T>) datos;
        }
}