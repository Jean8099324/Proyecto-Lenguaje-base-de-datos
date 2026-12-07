package com.rescatevial.repository;

import com.rescatevial.domain.JefeTaller;
import com.rescatevial.domain.IncidenteTaller;
import com.rescatevial.domain.RepuestoDiagnostico;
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

        private final JdbcTemplate jdbc;
        private final SimpleJdbcCall entregarVehiculo;
        private final SimpleJdbcCall consumirReserva;
        private final SimpleJdbcCall finalizarReparacion;
        private final SimpleJdbcCall obtenerJefeTaller;
        private final SimpleJdbcCall consultarIncidentesTaller;
        private final SimpleJdbcCall recibirVehiculoTaller;
        private final SimpleJdbcCall iniciarDiagnosticoTaller;
        private final SimpleJdbcCall iniciarReparacionTaller;
        private final SimpleJdbcCall obtenerRepuestosDiagnostico;

        private final SimpleJdbcCall registrarDiagnostico;
        private final SimpleJdbcCall registrarRepuesto;
        private final SimpleJdbcCall finalizarDiagnostico;

        public JefeTallerRepository(JdbcTemplate jdbc) {
                this.jdbc = jdbc;
                this.entregarVehiculo = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_ENTREGAR_VEHICULO_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC));
                this.consumirReserva = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_CONSUMIR_RESERVA_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(new SqlParameter("P_ID_RESERVA", Types.NUMERIC),
                                                new SqlParameter("P_OBSERVACIONES", Types.VARCHAR));
                this.finalizarReparacion = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_FINALIZAR_REPARACION_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC));

                // CONFIGURAR FIDE_OBTENER_JEFE_TALLER_SP
                this.obtenerJefeTaller = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_OBTENER_JEFE_TALLER_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                                                new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                                                (rs, row) -> new JefeTaller(rs.getLong("ID_TALLER"),
                                                                                rs.getString("NOMBRE_TALLER"),
                                                                                rs.getLong("ID_USUARIO"),
                                                                                rs.getString("NOMBRE"),
                                                                                rs.getString("PRIMER_APELLIDO"),
                                                                                rs.getString("SEGUNDO_APELLIDO"),
                                                                                rs.getString("USERNAME"))));

                // CONFIGURAR FIDE_CONSULTAR_INCIDENTES_TALLER_SP
                this.consultarIncidentesTaller = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_CONSULTAR_INCIDENTES_TALLER_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                                                new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                                                (rs, row) -> new IncidenteTaller(
                                                                                rs.getLong("ID_INCIDENTE"),
                                                                                rs.getLong("ID_VEHICULO"),
                                                                                rs.getString("PLACA"),
                                                                                rs.getDate("FECHA_REPORTE") == null
                                                                                                ? null
                                                                                                : rs.getDate("FECHA_REPORTE")
                                                                                                                .toLocalDate(),
                                                                                rs.getString("HORA_REPORTE"),
                                                                                rs.getString("DETALLES_INCIDENTE"),
                                                                                rs.getLong("ID_TALLER"),
                                                                                rs.getString("NOMBRE_TALLER"),
                                                                                rs.getLong("ID_MECANICO_RESPONSABLE"),
                                                                                rs.getLong("ID_ESTADO"),
                                                                                rs.getString("NOMBRE_ESTADO"))));

                // CONFIGURAR FIDE_RECIBIR_VEHICULO_TALLER_SP
                this.recibirVehiculoTaller = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_RECIBIR_VEHICULO_TALLER_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC));

                // CONFIGURAR FIDE_INICIAR_DIAGNOSTICO_TALLER_SP
                this.iniciarDiagnosticoTaller = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_INICIAR_DIAGNOSTICO_TALLER_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC));

                // CONFIGURAR FIDE_INICIAR_REPARACION_SP
                this.iniciarReparacionTaller = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_INICIAR_REPARACION_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC));

                // CONFIGURAR FIDE_OBTENER_REPUESTOS_DIAGNOSTICO_SP
                this.obtenerRepuestosDiagnostico = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_OBTENER_REPUESTOS_DIAGNOSTICO_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                                                new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                                                (rs, row) -> new RepuestoDiagnostico(
                                                                                rs.getLong("ID_INVENTARIO"),
                                                                                rs.getLong("ID_TALLER"),
                                                                                rs.getLong("ID_REPUESTO"),
                                                                                rs.getString("NOMBRE_REPUESTO"),
                                                                                rs.getString("DESCRIPCION_REPUESTO"),
                                                                                rs.getBigDecimal("PRECIO_UNITARIO"),
                                                                                rs.getLong("CANTIDAD_FISICA"),
                                                                                rs.getLong("CANTIDAD_RESERVADA"),
                                                                                rs.getLong("CANTIDAD_DISPONIBLE"),
                                                                                rs.getLong("STOCK_MINIMO"),
                                                                                rs.getString("ESTADO_INVENTARIO"))));
                // CONFIGURAR FIDE_REGISTRAR_DIAGNOSTICO_TALLER_SP
                this.registrarDiagnostico = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_REGISTRAR_DIAGNOSTICO_TALLER_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                                                new SqlParameter("P_DESCRIPCION_DIAGNOSTICO", Types.VARCHAR),
                                                new SqlParameter("P_HORAS_ESTIMADAS", Types.NUMERIC),
                                                new SqlParameter("P_FECHA_ENTREGA_ESTIMADA", Types.DATE),
                                                new SqlOutParameter("P_ID_PROFORMA", Types.NUMERIC));

                // CONFIGURAR FIDE_REGISTRAR_REPUESTO_DIAGNOSTICO_SP
                this.registrarRepuesto = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_REGISTRAR_REPUESTO_DIAGNOSTICO_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                                                new SqlParameter("P_ID_PROFORMA", Types.NUMERIC),
                                                new SqlParameter("P_ID_REPUESTO", Types.NUMERIC),
                                                new SqlParameter("P_CANTIDAD", Types.NUMERIC));

                // CONFIGURAR FIDE_FINALIZAR_DIAGNOSTICO_TALLER_SP
                this.finalizarDiagnostico = new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_FINALIZAR_DIAGNOSTICO_TALLER_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                                                new SqlParameter("P_ID_PROFORMA", Types.NUMERIC));

        }

        @SuppressWarnings("unchecked")
        public Optional<JefeTaller> obtenerPorUsuario(Long idUsuario) {
                if (idUsuario == null || idUsuario <= 0)
                        return Optional.empty();
                List<JefeTaller> resultado = (List<JefeTaller>) obtenerJefeTaller.execute(
                                new MapSqlParameterSource("P_ID_USUARIO", idUsuario)).get("P_RESULTADO");
                if (resultado == null || resultado.isEmpty())
                        return Optional.empty();
                if (resultado.size() != 1)
                        throw new IllegalStateException("El usuario tiene una asignacion de taller ambigua.");
                return Optional.of(resultado.get(0));
        }

        @SuppressWarnings("unchecked")
        public List<IncidenteTaller> consultarIncidentes(Long idUsuario) {
                validarIdentificadores(1L, idUsuario);
                List<IncidenteTaller> resultado = (List<IncidenteTaller>) consultarIncidentesTaller.execute(
                                new MapSqlParameterSource("P_ID_USUARIO", idUsuario)).get("P_RESULTADO");
                return resultado == null ? List.of() : resultado;
        }

        private void validarIdentificadores(Long idIncidente, Long idUsuario) {
                if (idIncidente == null || idIncidente <= 0)
                        throw new IllegalArgumentException("El identificador del incidente no es valido.");
                if (idUsuario == null || idUsuario <= 0)
                        throw new IllegalArgumentException("El identificador del usuario no es valido.");
        }

        public void recibirVehiculo(Long idIncidente, Long idUsuario) {
                validarIdentificadores(idIncidente, idUsuario);
                recibirVehiculoTaller.execute(new MapSqlParameterSource().addValue("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario));
        }

        public void iniciarDiagnostico(Long idIncidente, Long idUsuario) {
                validarIdentificadores(idIncidente, idUsuario);
                iniciarDiagnosticoTaller.execute(new MapSqlParameterSource().addValue("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario));
        }

        // INICIAR REPARACION AUTORIZADA
        public void iniciarReparacion(Long idIncidente, Long idUsuario) {
                validarIdentificadores(idIncidente, idUsuario);
                iniciarReparacionTaller.execute(new MapSqlParameterSource()
                                .addValue("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario));
        }

        // CONSULTAR REPARACION Y RESERVAS DEL JEFE AUTORIZADO
        public List<java.util.Map<String, Object>> consultarGestion(Long idIncidente, Long idUsuario) {
                return jdbc.queryForList("""
                                SELECT R.ID_REPARACION, TO_CHAR(R.FECHA_ENTREGA_ESTIMADA,'DD/MM/YYYY') AS ENTREGA,
                                       TO_CHAR(R.FECHA_INICIO_REPARACION,'DD/MM/YYYY HH24:MI') AS INICIO,
                                       S.ID_RESERVA, S.CANTIDAD_RESERVADA, S.ID_ESTADO AS ESTADO_RESERVA,
                                       P.NOMBRE_REPUESTO
                                FROM FIDE_INCIDENTES_TB I
                                JOIN FIDE_TALLERES_TB T ON T.ID_TALLER=I.ID_TALLER
                                JOIN FIDE_REPARACIONES_TB R ON R.ID_INCIDENTE=I.ID_INCIDENTE
                                LEFT JOIN FIDE_RESERVAS_REPUESTOS_TB S ON S.ID_REPARACION=R.ID_REPARACION
                                LEFT JOIN FIDE_INVENTARIOS_TB N ON N.ID_INVENTARIO=S.ID_INVENTARIO
                                LEFT JOIN FIDE_REPUESTOS_TB P ON P.ID_REPUESTO=N.ID_REPUESTO
                                WHERE I.ID_INCIDENTE=? AND I.ID_MECANICO_RESPONSABLE=?
                                  AND T.ID_MECANICO_RESPONSABLE=? AND T.ID_ESTADO=1
                                  AND I.ID_ESTADO=25 AND R.ID_ESTADO<>2
                                ORDER BY S.ID_RESERVA
                                """, idIncidente, idUsuario, idUsuario);
        }

        // BLOQUEAR JEFE E INCIDENTE ANTES DE CONSUMIR UNA RESERVA
        public void consumirRepuesto(Long idIncidente, Long idUsuario, Long idReserva) {
                validarIdentificadores(idIncidente, idUsuario);
                var talleres = jdbc.queryForList(
                                """
                                                SELECT T.ID_TALLER FROM FIDE_TALLERES_TB T
                                                JOIN FIDE_PERSONAL_TB P ON P.ID_TALLER=T.ID_TALLER AND P.ID_USUARIO=T.ID_MECANICO_RESPONSABLE
                                                JOIN FIDE_USUARIOS_TB U ON U.ID_USUARIO=P.ID_USUARIO
                                                WHERE U.ID_USUARIO=? AND U.ID_TIPO_USUARIO=4 AND U.ID_ESTADO=1
                                                  AND P.ID_ESTADO=1 AND T.ID_ESTADO=1
                                                FOR UPDATE OF T.ID_MECANICO_RESPONSABLE,P.ID_ESTADO,U.ID_ESTADO
                                                """,
                                idUsuario);
                if (talleres.size() != 1)
                        throw new IllegalArgumentException("Jefe de taller no autorizado.");
                var incidentes = jdbc.queryForList("""
                                SELECT ID_INCIDENTE FROM FIDE_INCIDENTES_TB
                                WHERE ID_INCIDENTE=? AND ID_TALLER=? AND ID_MECANICO_RESPONSABLE=? AND ID_ESTADO=25
                                FOR UPDATE
                                """, idIncidente, talleres.get(0).get("ID_TALLER"), idUsuario);
                if (incidentes.size() != 1)
                        throw new IllegalArgumentException("Reparacion no autorizada.");
                var reservas = jdbc.queryForList("""
                                SELECT S.ID_RESERVA FROM FIDE_RESERVAS_REPUESTOS_TB S
                                JOIN FIDE_REPARACIONES_TB R ON R.ID_REPARACION=S.ID_REPARACION
                                JOIN FIDE_INVENTARIOS_TB N ON N.ID_INVENTARIO=S.ID_INVENTARIO
                                WHERE R.ID_INCIDENTE=? AND R.ID_ESTADO<>2 AND S.ID_RESERVA=?
                                  AND S.ID_ESTADO=30 AND N.ID_TALLER=?
                                """, idIncidente, idReserva, talleres.get(0).get("ID_TALLER"));
                if (reservas.size() != 1)
                        throw new IllegalArgumentException("Reserva no disponible para esta reparacion.");
                consumirReserva.execute(new MapSqlParameterSource().addValue("P_ID_RESERVA", idReserva)
                                .addValue("P_OBSERVACIONES", "REPUESTO UTILIZADO EN REPARACION. JEFE: " + idUsuario));
        }

        public void finalizarReparacion(Long idIncidente, Long idUsuario) {
                validarIdentificadores(idIncidente, idUsuario);
                finalizarReparacion.execute(new MapSqlParameterSource().addValue("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario));
        }

        // CONSULTAR REPUESTOS COMPATIBLES DEL TALLER ASIGNADO
        @SuppressWarnings("unchecked")
        public List<RepuestoDiagnostico> consultarRepuestos(Long idIncidente, Long idUsuario) {
                validarIdentificadores(idIncidente, idUsuario);
                List<RepuestoDiagnostico> resultado = (List<RepuestoDiagnostico>) obtenerRepuestosDiagnostico.execute(
                                new MapSqlParameterSource().addValue("P_ID_INCIDENTE", idIncidente)
                                                .addValue("P_ID_USUARIO", idUsuario))
                                .get("P_RESULTADO");
                return resultado == null ? List.of() : resultado;
        }

        // REGISTRAR DIAGNOSTICO Y OBTENER LA PROFORMA GENERADA
        public Long registrarDiagnostico(Long idIncidente, Long idUsuario, String descripcion,
                        java.math.BigDecimal horas, java.time.LocalDate fechaEntrega) {
                validarIdentificadores(idIncidente, idUsuario);
                Object resultado = registrarDiagnostico.execute(new MapSqlParameterSource()
                                .addValue("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario)
                                .addValue("P_DESCRIPCION_DIAGNOSTICO", descripcion)
                                .addValue("P_HORAS_ESTIMADAS", horas)
                                .addValue("P_FECHA_ENTREGA_ESTIMADA", java.sql.Date.valueOf(fechaEntrega)))
                                .get("P_ID_PROFORMA");
                if (!(resultado instanceof Number numero) || numero.longValue() <= 0) {
                        throw new IllegalStateException("Oracle no devolvio una proforma valida.");
                }
                return numero.longValue();
        }

        // REGISTRAR UN REPUESTO Y SU RESERVA
        public void registrarRepuesto(Long idIncidente, Long idUsuario, Long idProforma,
                        Long idRepuesto, Long cantidad) {
                registrarRepuesto.execute(new MapSqlParameterSource()
                                .addValue("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario)
                                .addValue("P_ID_PROFORMA", idProforma)
                                .addValue("P_ID_REPUESTO", idRepuesto)
                                .addValue("P_CANTIDAD", cantidad));
        }

        // FINALIZAR DIAGNOSTICO
        public void finalizarDiagnostico(Long idIncidente, Long idUsuario, Long idProforma) {
                finalizarDiagnostico.execute(new MapSqlParameterSource()
                                .addValue("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario)
                                .addValue("P_ID_PROFORMA", idProforma));
        }

        public void entregarVehiculo(Long idIncidente, Long idUsuario) {
                validarIdentificadores(idIncidente, idUsuario);
                entregarVehiculo.execute(new MapSqlParameterSource("P_ID_INCIDENTE", idIncidente)
                                .addValue("P_ID_USUARIO", idUsuario));
        }

        public List<Long> consultarEntregables(Long idUsuario) {
                return jdbc.queryForList(
                                """
                                                SELECT I.ID_INCIDENTE FROM FIDE_INCIDENTES_TB I
                                                JOIN FIDE_TALLERES_TB T ON T.ID_TALLER=I.ID_TALLER
                                                WHERE I.ID_MECANICO_RESPONSABLE=? AND T.ID_MECANICO_RESPONSABLE=?
                                                AND T.ID_ESTADO=1 AND I.ID_ESTADO=26
                                                AND EXISTS (SELECT 1 FROM FIDE_REPARACIONES_TB R WHERE R.ID_INCIDENTE=I.ID_INCIDENTE
                                                  AND R.ID_ESTADO=1 AND R.FECHA_INICIO_REPARACION IS NOT NULL AND R.FECHA_FIN_REPARACION IS NOT NULL)
                                                AND EXISTS (SELECT 1 FROM FIDE_HISTORIALES_INCIDENTES_TB H WHERE H.ID_INCIDENTE=I.ID_INCIDENTE AND H.ID_TIPO_EVENTO=22 AND H.ID_ESTADO=1)
                                                AND EXISTS (SELECT 1 FROM FIDE_FACTURAS_TB F JOIN FIDE_VENTAS_TB V ON V.ID_VENTA=F.ID_VENTA WHERE V.ID_INCIDENTE=I.ID_INCIDENTE AND F.ID_ESTADO=83)
                                                AND NOT EXISTS (SELECT 1 FROM FIDE_FACTURAS_TB F JOIN FIDE_VENTAS_TB V ON V.ID_VENTA=F.ID_VENTA WHERE V.ID_INCIDENTE=I.ID_INCIDENTE AND F.ID_ESTADO NOT IN (83,84,2))
                                                """,
                                Long.class, idUsuario, idUsuario);
        }

        public List<java.util.Map<String, Object>> consultarHistorialReparaciones(Long idUsuario) {
                return jdbc.queryForList(
                                """
                                                SELECT I.ID_INCIDENTE, V.PLACA, U.NOMBRE || ' ' || U.PRIMER_APELLIDO || ' ' || U.SEGUNDO_APELLIDO AS CLIENTE,
                                                R.DESCRIPCION_REPARACION AS DIAGNOSTICO,
                                                TO_CHAR(R.FECHA_INICIO_REPARACION,'DD/MM/YYYY HH24:MI') AS INICIO,
                                                TO_CHAR(R.FECHA_FIN_REPARACION,'DD/MM/YYYY HH24:MI') AS FIN,
                                                (SELECT MAX(P.ID_PROFORMA) FROM FIDE_PROFORMAS_TB P WHERE P.ID_INCIDENTE=I.ID_INCIDENTE AND P.ID_ESTADO IN (24,81)) AS ID_PROFORMA,
                                                (SELECT MAX(H.FECHA_CREACION) FROM FIDE_HISTORIALES_INCIDENTES_TB H WHERE H.ID_INCIDENTE=I.ID_INCIDENTE AND H.ID_TIPO_EVENTO=21 AND H.ID_ESTADO=1) AS FECHA_ENTREGA
                                                FROM FIDE_INCIDENTES_TB I JOIN FIDE_TALLERES_TB T ON T.ID_TALLER=I.ID_TALLER
                                                JOIN FIDE_VEHICULOS_TB V ON V.ID_VEHICULO=I.ID_VEHICULO
                                                JOIN FIDE_USUARIOS_TB U ON U.ID_USUARIO=I.ID_USUARIO
                                                JOIN FIDE_REPARACIONES_TB R ON R.ID_INCIDENTE=I.ID_INCIDENTE
                                                WHERE I.ID_MECANICO_RESPONSABLE=? AND T.ID_MECANICO_RESPONSABLE=? AND T.ID_ESTADO=1
                                                AND I.ID_ESTADO=8 AND R.ID_ESTADO=1 AND R.FECHA_FIN_REPARACION IS NOT NULL
                                                AND EXISTS (SELECT 1 FROM FIDE_HISTORIALES_INCIDENTES_TB H WHERE H.ID_INCIDENTE=I.ID_INCIDENTE AND H.ID_TIPO_EVENTO=21 AND H.ID_ESTADO=1)
                                                ORDER BY R.FECHA_FIN_REPARACION DESC, I.ID_INCIDENTE DESC
                                                """,
                                idUsuario, idUsuario);
        }
}
