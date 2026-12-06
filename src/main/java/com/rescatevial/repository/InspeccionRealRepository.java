
package com.rescatevial.repository;

import java.math.BigDecimal;
import java.sql.Types;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Acceso al modulo real de inspecciones e inventarios por taller. */
@Repository
public class InspeccionRealRepository {

    private final JdbcTemplate jdbc;

    public InspeccionRealRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> servicios(Long incidente) {
        return OraclePackageSupport.rows(OraclePackageSupport.call(
                jdbc, "FIDE_OBTENER_SERVICIOS_POR_INCIDENTE_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource(
                        "P_ID_INCIDENTE", incidente)));
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> conceptos() {
        return OraclePackageSupport.rows(OraclePackageSupport.call(
                jdbc, "FIDE_OBTENER_CONCEPTOS_COBRO_SP",
                OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource()));
    }

    // CONSULTAR INVENTARIO GENERAL

    @Transactional(readOnly = true)
    public List<Map<String, Object>> inventario() {
        return OraclePackageSupport.rows(OraclePackageSupport.call(
                jdbc, "FIDE_OBTENER_INVENTARIO_SP",
                OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource()));
    }

    // OBTENER EL TALLER DE LA INSPECCION DEL TECNICO

    @Transactional(readOnly = true)
    public Long obtenerTallerInspeccion(Long incidente, Long usuario) {

        List<Long> talleres = jdbc.queryForList("""
                SELECT I.ID_TALLER
                FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_INSPECCIONES_TB I
                INNER JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_TALLERES_TB T
                    ON I.ID_TALLER = T.ID_TALLER
                INNER JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_USUARIOS_TB U
                    ON I.ID_INSPECTOR = U.ID_USUARIO
                WHERE I.ID_INCIDENTE = ?
                  AND I.ID_INSPECTOR = ?
                  AND I.ID_ESTADO = 1
                  AND I.FECHA_FIN IS NULL
                  AND T.ID_ESTADO = 1
                  AND U.ID_ESTADO = 1
                  AND U.ID_TIPO_USUARIO = 3
                """, Long.class, incidente, usuario);

        if (talleres.size() != 1) {
            return null;
        }

        return talleres.get(0);
    }

    // CONSULTAR INVENTARIO DISPONIBLE POR TALLER

    @Transactional(readOnly = true)
    public List<Map<String, Object>> inventarioPorTaller(Long taller) {

        if (taller == null || taller <= 0) {
            return List.of();
        }

        return OraclePackageSupport.rows(OraclePackageSupport.call(
                jdbc, "FIDE_OBTENER_INVENTARIO_TALLER_SP",
                new SqlParameter("P_ID_TALLER", Types.NUMERIC),
                OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource(
                        "P_ID_TALLER", taller)));
    }

    // CONSULTAR INVENTARIO DE LA INSPECCION AUTORIZADA

    @Transactional(readOnly = true)
    public List<Map<String, Object>> inventarioPorInspeccion(
            Long incidente, Long usuario) {

        Long taller = obtenerTallerInspeccion(incidente, usuario);

        if (taller == null) {
            return List.of();
        }

        return inventarioPorTaller(taller);
    }

    @Transactional
    public void cambiarEstado(Long incidente, Long estado) {
        OraclePackageSupport.call(
                jdbc, "FIDE_CAMBIAR_ESTADO_INCIDENTE_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_ESTADO", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_ESTADO", estado));
    }

    @Transactional
    public long prepararAnticipo(Long incidente, Long tipoUnidad) {

        Map<String, Object> salida = OraclePackageSupport.call(
                jdbc, "FIDE_PREPARAR_ANTICIPO_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_TIPO_UNIDAD", Types.NUMERIC),
                new SqlOutParameter("P_ID_PROFORMA", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_TIPO_UNIDAD", tipoUnidad));

        Number id = (Number) salida.get("P_ID_PROFORMA");

        if (id == null) {
            throw new IllegalStateException(
                    "Oracle no devolvio el ID de la proforma.");
        }

        return id.longValue();
    }

    @Transactional
    public void decidirKilometraje(
            Long servicio,
            Long usuario,
            String decision,
            BigDecimal cantidad,
            String observaciones) {

        OraclePackageSupport.call(
                jdbc, "FIDE_DECIDIR_KILOMETRAJE_SP",
                new SqlParameter("P_ID_SERVICIO_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                new SqlParameter("P_DECISION", Types.VARCHAR),
                new SqlParameter("P_CANTIDAD", Types.NUMERIC),
                new SqlParameter("P_OBSERVACIONES", Types.VARCHAR))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_SERVICIO_INCIDENTE", servicio)
                        .addValue("P_ID_USUARIO", usuario)
                        .addValue("P_DECISION", decision)
                        .addValue("P_CANTIDAD", cantidad, Types.NUMERIC)
                        .addValue("P_OBSERVACIONES",
                                observaciones, Types.VARCHAR));
    }

    // REGISTRAR SALIDA DE INVENTARIO DEL TECNICO AUTORIZADO

    @Transactional
    public void registrarSalidaInventario(
            Long incidente,
            Long repuesto,
            Long cantidad,
            String observaciones,
            Long usuario) {

        if (incidente == null || incidente <= 0
                || repuesto == null || repuesto <= 0
                || cantidad == null || cantidad <= 0
                || usuario == null || usuario <= 0) {

            throw new IllegalArgumentException(
                    "Los datos de la salida de inventario son invalidos.");
        }

        // BLOQUEAR EL INCIDENTE ANTES DE VALIDAR LA INSPECCION

        List<Long> estados = jdbc.queryForList("""
                SELECT ID_ESTADO
                FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_INCIDENTES_TB
                WHERE ID_INCIDENTE = ?
                FOR UPDATE
                """, Long.class, incidente);

        if (estados.size() != 1 || !Long.valueOf(6L).equals(estados.get(0))) {
            throw new IllegalStateException(
                    "El incidente no se encuentra en atencion.");
        }

        // VALIDAR Y BLOQUEAR LA INSPECCION ACTIVA

        List<Long> inspectores = jdbc.queryForList("""
                SELECT ID_INSPECTOR
                FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_INSPECCIONES_TB
                WHERE ID_INCIDENTE = ?
                  AND ID_ESTADO = 1
                  AND FECHA_INICIO IS NOT NULL
                  AND FECHA_FIN IS NULL
                FOR UPDATE
                """, Long.class, incidente);

        if (inspectores.size() != 1
                || !usuario.equals(inspectores.get(0))) {

            throw new IllegalStateException(
                    "No tiene autorizacion para registrar repuestos "
                            + "en esta inspeccion.");
        }

        Long taller = obtenerTallerInspeccion(incidente, usuario);

        if (taller == null) {
            throw new IllegalStateException(
                    "No existe un taller activo asociado a la inspeccion.");
        }

        // EJECUTAR EL PROCEDIMIENTO DE SALIDA DE INVENTARIO

        OraclePackageSupport.call(
                jdbc, "FIDE_REGISTRAR_SALIDA_INVENTARIO_SP",
                new SqlParameter("P_ID_REPUESTO", Types.NUMERIC),
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_CANTIDAD", Types.NUMERIC),
                new SqlParameter("P_OBSERVACIONES", Types.VARCHAR))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_REPUESTO", repuesto)
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_CANTIDAD", cantidad)
                        .addValue("P_OBSERVACIONES",
                                observaciones, Types.VARCHAR));
    }

    @Transactional
    public boolean cancelar(Long incidente, String motivo) {

        Map<String, Object> salida = OraclePackageSupport.call(
                jdbc, "FIDE_CANCELAR_INCIDENTE_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_MOTIVO", Types.VARCHAR),
                new SqlOutParameter(
                        "P_REQUIERE_REEMBOLSO", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_MOTIVO", motivo));

        Number pendiente = (Number) salida.get("P_REQUIERE_REEMBOLSO");

        return pendiente != null && pendiente.intValue() == 1;
    }
}
