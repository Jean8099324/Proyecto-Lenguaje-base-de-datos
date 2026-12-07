package com.rescatevial.repository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

import com.rescatevial.domain.ContactoIncidente;
import com.rescatevial.domain.DetalleVenta;
import com.rescatevial.domain.FacturacionIncidente;
import com.rescatevial.domain.HistorialServicioIncidente;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.OpcionIncidente;
import com.rescatevial.domain.VehiculoDetalleIncidente;
import com.rescatevial.domain.VehiculoIncidenteForm;

@Repository
public class IncidenteRepository {

        private static final Logger log = LoggerFactory.getLogger(IncidenteRepository.class);

        private static final Long ESTADO_ACTIVO = 1L;

        /*
         * ESTADOS QUE CIERRAN UN INCIDENTE.
         * CUALQUIER OTRO ESTADO (ATENCION, GRUA, INSPECCION O TALLER)
         * SE CONSIDERA EN PROCESO Y BLOQUEA EL VEHICULO.
         * ORACLE CIERRA EL INCIDENTE CON LOS ESTADOS 8 Y 18.
         */

        private static final Set<String> ESTADOS_INCIDENTES_CERRADOS = Set.of(
                        "FINALIZADO",
                        "INCIDENTE FINALIZADO",
                        "CANCELADO",
                        "INCIDENTE CANCELADO",
                        "ANULADO",
                        "INACTIVO",
                        "VEHICULO ENTREGADO");

        private static boolean estadoEnProceso(String estado) {

                if (estado == null || estado.isBlank()) {

                        return false;
                }

                String normalizado = java.text.Normalizer
                                .normalize(estado.trim(), java.text.Normalizer.Form.NFD)
                                .replaceAll("\\p{M}", "")
                                .replace('_', ' ')
                                .replaceAll("\\s+", " ")
                                .toUpperCase(Locale.ROOT);

                return !ESTADOS_INCIDENTES_CERRADOS.contains(normalizado);
        }

        private final JdbcTemplate jdbc;

        // CONSULTAR REPARACIONES FINALIZADAS DEL CLIENTE Y SU CONFORMIDAD.
        // 0: PENDIENTE, 22: CONFORME, 23: INCONFORME.
        public Map<Long, Integer> consultarConformidades(Long idUsuario) {
                return jdbc.query("""
                                SELECT I.ID_INCIDENTE,
                                       CASE WHEN EXISTS (SELECT 1 FROM FIDE_HISTORIALES_INCIDENTES_TB H
                                            WHERE H.ID_INCIDENTE=I.ID_INCIDENTE AND H.ID_ESTADO=1
                                            AND H.ID_TIPO_EVENTO=22) THEN 22
                                            WHEN EXISTS (SELECT 1 FROM FIDE_HISTORIALES_INCIDENTES_TB H
                                            WHERE H.ID_INCIDENTE=I.ID_INCIDENTE AND H.ID_ESTADO=1
                                            AND H.ID_TIPO_EVENTO=23) THEN 23 ELSE 0 END AS CONFORMIDAD
                                FROM FIDE_INCIDENTES_TB I
                                WHERE I.ID_USUARIO=? AND I.ID_ESTADO=26
                                AND EXISTS (SELECT 1 FROM FIDE_REPARACIONES_TB R
                                    WHERE R.ID_INCIDENTE=I.ID_INCIDENTE AND R.ID_ESTADO=1
                                    AND R.FECHA_FIN_REPARACION IS NOT NULL)
                                """, rs -> {
                        Map<Long, Integer> resultado = new HashMap<>();
                        while (rs.next()) {
                                resultado.put(rs.getLong("ID_INCIDENTE"), rs.getInt("CONFORMIDAD"));
                        }
                        return resultado;
                }, idUsuario);
        }

        @org.springframework.transaction.annotation.Transactional(rollbackFor = Exception.class)
        public void registrarConformidad(Long idIncidente, Long idUsuario, int conforme, String observaciones) {
                new SimpleJdbcCall(jdbc)
                                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_REGISTRAR_CONFORMIDAD_REPARACION_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                                                new SqlParameter("P_CONFORME", Types.NUMERIC),
                                                new SqlParameter("P_OBSERVACIONES", Types.VARCHAR))
                                .execute(new MapSqlParameterSource()
                                                .addValue("P_ID_INCIDENTE", idIncidente, Types.NUMERIC)
                                                .addValue("P_ID_USUARIO", idUsuario, Types.NUMERIC)
                                                .addValue("P_CONFORME", conforme, Types.NUMERIC)
                                                .addValue("P_OBSERVACIONES", observaciones, Types.VARCHAR));
        }

        public IncidenteRepository(JdbcTemplate jdbc) {

                this.jdbc = jdbc;
        }

        /*
         * CONSULTAR TODOS LOS INCIDENTES
         */

        public List<Incidente> findAll() {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName("FIDE_OBTENER_INCIDENTES_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapIncidenteListado(rs)));

                return medir(
                                "FIDE_OBTENER_INCIDENTES_SP",
                                () -> cursor(
                                                call.execute(new MapSqlParameterSource())));
        }

        /*
         * CONSULTAR INCIDENTES PAGINADOS
         */

        public PaginaIncidentes findPage(
                        int page,
                        int pageSize) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_OBTENER_INCIDENTES_PAGINADOS_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_NUMERO_PAGINA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_TAMANIO_PAGINA",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_TOTAL_INCIDENTES",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapIncidenteListado(rs)));

                Map<String, Object> result = medir(
                                "FIDE_OBTENER_INCIDENTES_PAGINADOS_SP",
                                () -> call.execute(
                                                new MapSqlParameterSource()
                                                                .addValue(
                                                                                "P_NUMERO_PAGINA",
                                                                                page,
                                                                                Types.NUMERIC)
                                                                .addValue(
                                                                                "P_TAMANIO_PAGINA",
                                                                                pageSize,
                                                                                Types.NUMERIC)));

                List<Incidente> rows = cursor(result);

                Number total = (Number) result.get("P_TOTAL_INCIDENTES");

                return new PaginaIncidentes(
                                rows,
                                total == null ? 0 : total.intValue());
        }

        public record PaginaIncidentes(
                        List<Incidente> incidentes,
                        int total) {
        }

        /*
         * CONSULTAR INCIDENTES ASIGNADOS A UN RESPONSABLE
         */

        public List<Incidente> findAssignedToResponsible(Long responsableId) {

                if (responsableId == null || responsableId <= 0) {

                        throw new IllegalArgumentException(
                                        "Se requiere un responsable válido para consultar sus asignaciones.");
                }

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_OBTENER_INCIDENTES_ASIGNADOS_A_RESPONSABLE_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_ID_RESPONSABLE",
                                                                Types.NUMERIC),
                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapIncidenteListado(rs)));

                return medir(
                                "FIDE_OBTENER_INCIDENTES_ASIGNADOS_A_RESPONSABLE_SP",
                                () -> cursor(
                                                call.execute(
                                                                new MapSqlParameterSource(
                                                                                "P_ID_RESPONSABLE",
                                                                                responsableId))));
        }

        /*
         * INICIAR DESPLAZAMIENTO DEL TECNICO VIAL
         */

        public void iniciarDesplazamiento(
                        Long idIncidente,
                        Long idResponsable,
                        BigDecimal kilometrajeInicial) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_INICIAR_DESPLAZAMIENTO_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_RESPONSABLE", Types.NUMERIC),
                                                new SqlParameter("P_KILOMETRAJE_INICIAL", Types.NUMERIC));

                call.execute(new MapSqlParameterSource()
                                .addValue("P_ID_INCIDENTE", idIncidente, Types.NUMERIC)
                                .addValue("P_ID_RESPONSABLE", idResponsable, Types.NUMERIC)
                                .addValue("P_KILOMETRAJE_INICIAL", kilometrajeInicial, Types.NUMERIC));
        }

        /*
         * CONFIRMAR LLEGADA DEL TECNICO VIAL AL INCIDENTE
         */

        public void confirmarLlegada(
                        Long idIncidente,
                        Long idResponsable) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_CONFIRMAR_LLEGADA_INCIDENTE_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                                                new SqlParameter("P_ID_RESPONSABLE", Types.NUMERIC));

                call.execute(new MapSqlParameterSource()
                                .addValue("P_ID_INCIDENTE", idIncidente, Types.NUMERIC)
                                .addValue("P_ID_RESPONSABLE", idResponsable, Types.NUMERIC));
        }

        /*
         * MAPEAR INCIDENTES DEL LISTADO
         */

        private static Incidente mapIncidenteListado(
                        ResultSet rs) throws SQLException {

                Incidente incident = new Incidente();

                incident.setId(
                                rs.getLong("ID_INCIDENTE"));

                incident.setNombreTaller(
                                rs.getString("NOMBRE_TALLER"));

                incident.setPlacaVehiculo(
                                rs.getString("PLACA"));

                incident.setVehiculoEtiqueta(
                                rs.getString("PLACA"));

                incident.setFechaReporte(
                                rs.getDate("FECHA_REPORTE") == null
                                                ? null
                                                : rs.getDate("FECHA_REPORTE").toLocalDate());

                incident.setHoraReporte(
                                rs.getString("HORA_REPORTE"));

                incident.setDetalles(
                                rs.getString("DETALLES_INCIDENTE"));

                incident.setTipoEtiqueta(
                                rs.getString("NOMBRE_TIPO_INCIDENTE"));

                incident.setPrioridadEtiqueta(
                                rs.getString("NOMBRE_PRIORIDAD"));

                incident.setEstadoEtiqueta(
                                rs.getString("NOMBRE_ESTADO"));

                String province = rs.getString("NOMBRE_PROVINCIA");

                String canton = rs.getString("NOMBRE_CANTON");

                String district = rs.getString("NOMBRE_DISTRITO");

                String location = String.join(
                                ", ",
                                Stream.of(province, canton, district)
                                                .filter(value -> value != null && !value.isBlank())
                                                .toList());

                String otherSigns = rs.getString("OTRAS_SENAS");

                if (otherSigns != null && !otherSigns.isBlank()) {

                        location += (location.isBlank() ? "" : " — ")
                                        + otherSigns;
                }

                incident.setOtrasSenas(otherSigns);

                incident.setUbicacionEtiqueta(location);

                return incident;
        }

        /*
         * CONSULTAR INCIDENTES POR USUARIO
         */

        public List<Incidente> findByUserId(Long userId) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_OBTENER_INCIDENTES_POR_USUARIO_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_ID_USUARIO",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> {

                                                                        Incidente incident = new Incidente();

                                                                        incident.setId(
                                                                                        rs.getLong("ID_INCIDENTE"));

                                                                        incident.setIdUsuario(userId);

                                                                        incident.setIdCliente(userId);

                                                                        incident.setIdVehiculo(
                                                                                        rs.getLong("ID_VEHICULO"));

                                                                        incident.setPlacaVehiculo(
                                                                                        rs.getString("PLACA"));

                                                                        incident.setVehiculoEtiqueta(
                                                                                        rs.getString("PLACA"));

                                                                        incident.setMarcaVehiculo(
                                                                                        rs.getString("NOMBRE_MARCA"));

                                                                        incident.setModeloVehiculo(
                                                                                        rs.getString("NOMBRE_MODELO"));

                                                                        incident.setFechaReporte(
                                                                                        rs.getDate("FECHA_REPORTE") == null
                                                                                                        ? null
                                                                                                        : rs.getDate("FECHA_REPORTE")
                                                                                                                        .toLocalDate());

                                                                        incident.setHoraReporte(
                                                                                        rs.getString("HORA_REPORTE"));

                                                                        incident.setDetalles(
                                                                                        rs.getString("DETALLES_INCIDENTE"));

                                                                        incident.setIdTipoIncidente(
                                                                                        rs.getLong("ID_TIPO_INCIDENTE"));

                                                                        incident.setIdPrioridad(
                                                                                        rs.getLong("ID_PRIORIDAD"));

                                                                        incident.setIdEstado(
                                                                                        rs.getLong("ID_ESTADO"));

                                                                        incident.setFechaCierre(
                                                                                        rs.getDate("FECHA_CIERRE") == null
                                                                                                        ? null
                                                                                                        : rs.getDate("FECHA_CIERRE")
                                                                                                                        .toLocalDate());

                                                                        incident.setHoraCierre(
                                                                                        rs.getString("HORA_CIERRE"));

                                                                        return incident;
                                                                }));

                return medir(
                                "FIDE_OBTENER_INCIDENTES_POR_USUARIO_SP",
                                () -> cursor(
                                                call.execute(
                                                                new MapSqlParameterSource(
                                                                                "P_ID_USUARIO",
                                                                                userId))));
        }

        /*
         * CONSULTAR INCIDENTE POR IDENTIFICADOR
         */

        public Optional<Incidente> findById(Long id) {

                if (id == null || id <= 0) {

                        return Optional.empty();
                }

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_OBTENER_INCIDENTE_POR_ID_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_ID_INCIDENTE",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> mapIncidente(rs)));

                Map<String, Object> result = medir(
                                "FIDE_OBTENER_INCIDENTE_POR_ID_SP",
                                () -> call.execute(
                                                new MapSqlParameterSource(
                                                                "P_ID_INCIDENTE",
                                                                id)));

                return IncidenteRepository.<Incidente>cursor(result)
                                .stream()
                                .findFirst();
        }

        /*
         * VALIDAR INCIDENTES ACTIVOS DEL VEHICULO
         *
         * DESCRIPCION:
         * CONSULTA LA PLACA DEL VEHICULO Y VERIFICA
         * SI EXISTE OTRO INCIDENTE EN PROCESO.
         */

        public boolean existsActiveIncidentForVehicle(
                        Long vehicleId,
                        Long excludedIncidentId) {

                if (vehicleId == null || vehicleId <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador del vehículo no es válido.");
                }

                Map<String, Object> vehicle = packageRows(
                                "FIDE_OBTENER_VEHICULO_POR_ID_SP",
                                new SqlParameter(
                                                "P_ID_VEHICULO",
                                                Types.NUMERIC),
                                new MapSqlParameterSource(
                                                "P_ID_VEHICULO",
                                                vehicleId))
                                .stream()
                                .findFirst()
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "El vehículo seleccionado no existe."));

                String plate = text(vehicle.get("PLACA"));

                if (plate == null || normalizePlate(plate).isBlank()) {

                        throw new IllegalStateException(
                                        "No se pudo comprobar la placa del vehículo.");
                }

                String normalizedPlate = normalizePlate(plate);

                return findAll()
                                .stream()

                                // EXCLUIR INCIDENTE QUE SE ESTA MODIFICANDO

                                .filter(i -> !Objects.equals(
                                                excludedIncidentId,
                                                i.getId()))

                                // VALIDAR PLACA DEL VEHICULO

                                .filter(i -> i.getPlacaVehiculo() != null)

                                .filter(i -> normalizedPlate.equals(
                                                normalizePlate(i.getPlacaVehiculo())))

                                // VALIDAR ESTADO DEL INCIDENTE

                                .anyMatch(i -> estadoEnProceso(i.getEstadoEtiqueta()));
        }

        /*
         * INSERTAR INCIDENTE
         */

        public void insert(Incidente incidente) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_INSERTAR_INCIDENTES_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                incidentParameters(false));

                Map<String, Object> result = call.execute(
                                parameters(incidente, false));

                if (!(result.get("P_ID_INCIDENTE") instanceof Number)) {

                        throw new IllegalStateException(
                                        "Oracle no devolvió el identificador del incidente.");
                }

                incidente.setId(
                                ((Number) result.get("P_ID_INCIDENTE"))
                                                .longValue());

                insertLocation(incidente);

                insertReporter(incidente);
        }

        /*
         * MODIFICAR INCIDENTE
         */

        public void update(Incidente incidente) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_MODIFICAR_INCIDENTES_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                incidentParameters(true));

                call.execute(
                                parameters(incidente, true));

                updateLocation(incidente);
        }

        /*
         * DESACTIVAR INCIDENTE
         */

        public void deactivate(Long id) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_ELIMINAR_INCIDENTES_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_ID_INCIDENTE",
                                                                Types.NUMERIC));

                call.execute(
                                new MapSqlParameterSource(
                                                "P_ID_INCIDENTE",
                                                id));
        }

        /*
         * CONSULTAR VEHICULOS DISPONIBLES
         */

        public List<OpcionIncidente> findVehicles() {

                return findVehicles(null);
        }

        /*
         * CONSULTAR VEHICULOS PARA UN INCIDENTE
         */

        public List<OpcionIncidente> findVehicles(Long incidentId) {

                List<OpcionIncidente> vehicles = findAllVehicleRows()
                                .stream()
                                .filter(vehicle -> ESTADO_ACTIVO.equals(
                                                vehicle.getEstadoId()))
                                .toList();

                if (vehicles.isEmpty()) {

                        return vehicles;
                }

                Set<String> busyPlates = findBusyPlates(incidentId);

                vehicles.forEach(vehicle -> vehicle.setIncidenteEnProceso(
                                busyPlates.contains(
                                                normalizePlate(vehicle.getEtiqueta()))));

                return vehicles;
        }

        /*
         * PLACAS CON INCIDENTE EN PROCESO (NORMALIZADAS)
         */

        public Set<String> findBusyPlates(Long excludedIncidentId) {

                return findAll()
                                .stream()
                                .filter(incident -> estadoEnProceso(incident.getEstadoEtiqueta()))

                                .filter(incident -> !Objects.equals(
                                                excludedIncidentId,
                                                incident.getId()))

                                .map(incidente -> incidente.getPlacaVehiculo())

                                .filter(Objects::nonNull)

                                .map(IncidenteRepository::normalizePlate)

                                .filter(plate -> !plate.isBlank())

                                .collect(Collectors.toSet());
        }

        /*
         * NORMALIZAR PLACA DEL VEHICULO
         */

        public static String normalizePlate(String plate) {

                return plate == null
                                ? ""
                                : plate.replaceAll("[^a-zA-Z0-9]", "")
                                                .toUpperCase(Locale.ROOT);
        }

        /*
         * CONSULTAR MARCAS DE VEHICULOS
         */

        public List<OpcionIncidente> findBrands() {

                return options(
                                "FIDE_OBTENER_MARCAS_SP",
                                "ID_MARCA",
                                "NOMBRE_MARCA",
                                null,
                                "ID_ESTADO");
        }

        /*
         * CONSULTAR MODELOS DE VEHICULOS
         */

        public List<OpcionIncidente> findModels() {

                return options(
                                "FIDE_OBTENER_MODELOS_SP",
                                "ID_MODELO",
                                "NOMBRE_MODELO",
                                "ID_MARCA",
                                "ID_ESTADO");
        }

        /*
         * CONSULTAR ANIOS DE VEHICULOS
         */

        public List<OpcionIncidente> findYears() {

                return options(
                                "FIDE_OBTENER_ANIOS_SP",
                                "ID_ANIO",
                                "ANIO",
                                null, // EL AÑO YA NO PERTENECE A UN MODELO
                                "ID_ESTADO");
        }

        /*
         * INSERTAR VEHICULO
         */

        public void insertVehicle(VehiculoIncidenteForm vehicle) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_INSERTAR_VEHICULOS_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_PLACA",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_CODIGO_CHASIS",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_ID_MARCA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_MODELO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_ANIO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_USUARIO",
                                                                Types.NUMERIC));

                call.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_PLACA",
                                                                vehicle.getPlaca()
                                                                                .trim()
                                                                                .toUpperCase(Locale.ROOT),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_CODIGO_CHASIS",
                                                                emptyToNull(vehicle.getCodigoChasis()),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_ID_MARCA",
                                                                vehicle.getIdMarca(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_MODELO",
                                                                vehicle.getIdModelo(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_ANIO",
                                                                vehicle.getIdAnio(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_ESTADO",
                                                                vehicle.getIdEstado(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_USUARIO",
                                                                vehicle.getIdUsuario(),
                                                                Types.NUMERIC));
        }

        /*
         * CONSULTAR VEHICULO POR PLACA
         */

        public Optional<OpcionIncidente> findVehicleByPlate(
                        String plate) {

                String normalized = VehiculoIncidenteForm.normalizarPlaca(plate);

                return findAllVehicleRows()
                                .stream()
                                .filter(vehicle -> normalized.equals(
                                                VehiculoIncidenteForm.normalizarPlaca(
                                                                vehicle.getEtiqueta())))
                                .findFirst();
        }

        /*
         * CONSULTAR TODOS LOS VEHICULOS
         *
         * DESCRIPCION:
         * RECUPERA VEHICULOS ACTIVOS E INACTIVOS
         * PARA VALIDAR PLACAS Y PROPIETARIOS.
         */

        private List<OpcionIncidente> findAllVehicleRows() {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_OBTENER_VEHICULOS_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> {

                                                                        OpcionIncidente option = new OpcionIncidente();

                                                                        option.setId(
                                                                                        rs.getLong("ID_VEHICULO"));

                                                                        option.setEtiqueta(
                                                                                        rs.getString("PLACA") == null
                                                                                                        ? "Sin placa"
                                                                                                        : rs.getString("PLACA"));

                                                                        option.setEstadoId(
                                                                                        rs.getLong("ID_ESTADO"));

                                                                        return option;
                                                                }));

                return medir(
                                "FIDE_OBTENER_VEHICULOS_SP",
                                () -> cursor(
                                                call.execute(new MapSqlParameterSource())));
        }

        /*
         * CONSULTAR TIPOS DE INCIDENTES
         */

        public List<OpcionIncidente> findIncidentTypes() {

                return options(
                                "FIDE_OBTENER_TIPOS_INCIDENTES_SP",
                                "ID_TIPO_INCIDENTE",
                                "NOMBRE_TIPO_INCIDENTE");
        }

        /*
         * CONSULTAR PRIORIDADES
         */

        public List<OpcionIncidente> findPriorities() {

                return options(
                                "FIDE_OBTENER_PRIORIDADES_SP",
                                "ID_PRIORIDAD",
                                "NOMBRE_PRIORIDAD");
        }

        /*
         * CONSULTAR PROVINCIAS
         */

        public List<OpcionIncidente> findProvinces() {

                return options(
                                "FIDE_OBTENER_PROVINCIAS_SP",
                                "ID_PROVINCIA",
                                "NOMBRE_PROVINCIA",
                                null,
                                "ID_ESTADO");
        }

        /*
         * CONSULTAR CANTONES
         */

        public List<OpcionIncidente> findCantons() {

                return options(
                                "FIDE_OBTENER_CANTONES_SP",
                                "ID_CANTON",
                                "NOMBRE_CANTON",
                                "ID_PROVINCIA",
                                "ID_ESTADO");
        }

        /*
         * CONSULTAR CANTONES POR PROVINCIA
         */

        public List<OpcionIncidente> findCantonsByProvince(
                        Long provinceId) {

                return relatedOptions(
                                "FIDE_OBTENER_CANTONES_POR_PROVINCIA_SP",
                                "P_ID_PROVINCIA",
                                provinceId,
                                "ID_CANTON",
                                "NOMBRE_CANTON",
                                "ID_PROVINCIA",
                                "ID_ESTADO");
        }

        /*
         * CONSULTAR DISTRITOS
         */

        public List<OpcionIncidente> findDistricts() {

                return options(
                                "FIDE_OBTENER_DISTRITOS_SP",
                                "ID_DISTRITO",
                                "NOMBRE_DISTRITO",
                                "ID_CANTON",
                                "ID_ESTADO");
        }

        /*
         * CONSULTAR DISTRITOS POR CANTON
         */

        public List<OpcionIncidente> findDistrictsByCanton(
                        Long cantonId) {

                return relatedOptions(
                                "FIDE_OBTENER_DISTRITOS_POR_CANTON_SP",
                                "P_ID_CANTON",
                                cantonId,
                                "ID_DISTRITO",
                                "NOMBRE_DISTRITO",
                                "ID_CANTON",
                                "ID_ESTADO");
        }

        /*
         * CONSULTAR OPCIONES RELACIONADAS
         */

        private List<OpcionIncidente> relatedOptions(
                        String procedure,
                        String parameterName,
                        Long parentId,
                        String idColumn,
                        String labelColumn,
                        String relatedColumn,
                        String statusColumn) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(procedure)
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                parameterName,
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> {

                                                                        OpcionIncidente option = new OpcionIncidente();

                                                                        option.setId(
                                                                                        rs.getLong(idColumn));

                                                                        option.setEtiqueta(
                                                                                        rs.getString(labelColumn));

                                                                        option.setRelacionId(
                                                                                        rs.getLong(relatedColumn));

                                                                        option.setEstadoId(
                                                                                        rs.getLong(statusColumn));

                                                                        return option;
                                                                }));

                return medir(
                                procedure,
                                () -> IncidenteRepository.<OpcionIncidente>cursor(
                                                call.execute(
                                                                new MapSqlParameterSource(
                                                                                parameterName,
                                                                                parentId))))
                                .stream()
                                .filter(option -> ESTADO_ACTIVO.equals(
                                                option.getEstadoId()))
                                .toList();
        }

        /*
         * INSERTAR UBICACION DEL INCIDENTE
         */

        private void insertLocation(Incidente incidente) {

                locationCall(
                                "FIDE_INSERTAR_UBICACION_INCIDENTES_SP")
                                .execute(locationParameters(incidente));

                boolean stored = packageRows(
                                "FIDE_OBTENER_UBICACION_POR_ID_SP",

                                new SqlParameter(
                                                "P_ID_INCIDENTE",
                                                Types.NUMERIC),

                                new MapSqlParameterSource(
                                                "P_ID_INCIDENTE",
                                                incidente.getId()))

                                .stream()

                                .anyMatch(row -> Objects.equals(
                                                incidente.getIdProvincia(),
                                                number(row.get("ID_PROVINCIA")))

                                                && Objects.equals(
                                                                incidente.getIdCanton(),
                                                                number(row.get("ID_CANTON")))

                                                && Objects.equals(
                                                                incidente.getIdDistrito(),
                                                                number(row.get("ID_DISTRITO"))));

                if (!stored) {

                        throw new IllegalStateException(
                                        "Oracle no registró la ubicación del incidente.");
                }
        }

        /*
         * MODIFICAR UBICACION DEL INCIDENTE
         */

        private void updateLocation(Incidente incidente) {

                locationCall(
                                "FIDE_MODIFICAR_UBICACION_INCIDENTES_SP")
                                .execute(locationParameters(incidente));
        }

        /*
         * CONFIGURAR PROCEDIMIENTO DE UBICACION
         */

        private SimpleJdbcCall locationCall(String procedure) {

                return new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(procedure)
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_ID_INCIDENTE",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_PROVINCIA",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_CANTON",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_DISTRITO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_OTRAS_SENAS",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC));
        }

        /*
         * PARAMETROS DE UBICACION
         */

        private static MapSqlParameterSource locationParameters(
                        Incidente incidente) {

                return new MapSqlParameterSource()

                                .addValue(
                                                "P_ID_INCIDENTE",
                                                incidente.getId(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_PROVINCIA",
                                                incidente.getIdProvincia(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_CANTON",
                                                incidente.getIdCanton(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_DISTRITO",
                                                incidente.getIdDistrito(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_OTRAS_SENAS",
                                                emptyToNull(incidente.getOtrasSenas()),
                                                Types.VARCHAR)

                                .addValue(
                                                "P_ID_ESTADO",
                                                ESTADO_ACTIVO,
                                                Types.NUMERIC);
        }

        /*
         * INSERTAR CONTACTO DEL INCIDENTE
         */

        public void insertReporter(Incidente incidente) {

                var contactCall = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_INSERTAR_CONTACTOS_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_NOMBRE_CONTACTO",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_PRIMER_APELLIDO",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_SEGUNDO_APELLIDO",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_TELEFONO_CONTACTO",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_CORREO_CONTACTO",
                                                                Types.VARCHAR),

                                                new SqlParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_ID_CONTACTO",
                                                                Types.NUMERIC));

                Map<String, Object> result = contactCall.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_NOMBRE_CONTACTO",
                                                                emptyToNull(
                                                                                incidente.getNombreReportante()),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_PRIMER_APELLIDO",
                                                                emptyToNull(
                                                                                incidente.getPrimerApellidoReportante()),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_SEGUNDO_APELLIDO",
                                                                emptyToNull(
                                                                                incidente.getSegundoApellidoReportante()),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_TELEFONO_CONTACTO",
                                                                emptyToNull(
                                                                                incidente.getTelefonoReportante()),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_CORREO_CONTACTO",
                                                                emptyToNull(
                                                                                incidente.getCorreoReportante()),
                                                                Types.VARCHAR)

                                                .addValue(
                                                                "P_ID_ESTADO",
                                                                ESTADO_ACTIVO,
                                                                Types.NUMERIC));

                if (!(result.get("P_ID_CONTACTO") instanceof Number)) {

                        throw new IllegalStateException(
                                        "Oracle no registró el contacto del incidente.");
                }

                Long contactId = ((Number) result.get("P_ID_CONTACTO")).longValue();

                // ASOCIAR CONTACTO AL INCIDENTE

                var relationCall = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_INSERTAR_INCIDENTES_CONTACTOS_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_ID_INCIDENTE",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_CONTACTO",
                                                                Types.NUMERIC),

                                                new SqlParameter(
                                                                "P_ID_ESTADO",
                                                                Types.NUMERIC));

                relationCall.execute(
                                new MapSqlParameterSource()

                                                .addValue(
                                                                "P_ID_INCIDENTE",
                                                                incidente.getId(),
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_CONTACTO",
                                                                contactId,
                                                                Types.NUMERIC)

                                                .addValue(
                                                                "P_ID_ESTADO",
                                                                ESTADO_ACTIVO,
                                                                Types.NUMERIC));

                // VERIFICAR ASOCIACION DEL CONTACTO

                if (findContactsByIncident(incidente.getId())
                                .stream()
                                .noneMatch(c -> contactId.equals(c.getId()))) {

                        throw new IllegalStateException(
                                        "Oracle no asoció el contacto al incidente.");
                }
        }

        /*
         * CONSULTAR CONTACTOS POR INCIDENTE
         */

        public List<ContactoIncidente> findContactsByIncident(
                        Long incidentId) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(
                                                "FIDE_OBTENER_CONTACTOS_POR_INCIDENTE_SP")
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlParameter(
                                                                "P_ID_INCIDENTE",
                                                                Types.NUMERIC),

                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> {

                                                                        ContactoIncidente contact = new ContactoIncidente();

                                                                        contact.setId(
                                                                                        rs.getLong("ID_CONTACTO"));

                                                                        contact.setNombre(
                                                                                        rs.getString("NOMBRE_CONTACTO"));

                                                                        contact.setPrimerApellido(
                                                                                        rs.getString("PRIMER_APELLIDO"));

                                                                        contact.setSegundoApellido(
                                                                                        rs.getString("SEGUNDO_APELLIDO"));

                                                                        contact.setTelefono(
                                                                                        rs.getString("TELEFONO_CONTACTO"));

                                                                        contact.setCorreo(
                                                                                        rs.getString("CORREO_CONTACTO"));

                                                                        return contact;
                                                                }));

                return medir(
                                "FIDE_OBTENER_CONTACTOS_POR_INCIDENTE_SP",
                                () -> cursor(
                                                call.execute(
                                                                new MapSqlParameterSource(
                                                                                "P_ID_INCIDENTE",
                                                                                incidentId))));
        }

        /*
         * CONSULTAR DETALLE DEL VEHICULO
         *
         * DESCRIPCION:
         * RECUPERA LA INFORMACION DEL VEHICULO
         * Y SU PROPIETARIO.
         *
         * EVITA CONSULTAR INFORMACION DEL CLIENTE
         * CUANDO EL VEHICULO NO TIENE PROPIETARIO.
         */

        public Optional<VehiculoDetalleIncidente> findVehicleDetail(
                        Long vehicleId) {

                if (vehicleId == null || vehicleId <= 0) {

                        return Optional.empty();
                }

                Map<String, Object> vehicle = packageRows(
                                "FIDE_OBTENER_VEHICULO_POR_ID_SP",

                                new SqlParameter(
                                                "P_ID_VEHICULO",
                                                Types.NUMERIC),

                                new MapSqlParameterSource(
                                                "P_ID_VEHICULO",
                                                vehicleId))

                                .stream()
                                .findFirst()
                                .orElse(null);

                if (vehicle == null) {

                        return Optional.empty();
                }

                Long clientId = number(vehicle.get("ID_USUARIO"));

                Map<String, Object> client = null;

                List<String> addresses = List.of();

                // CONSULTAR PROPIETARIO SI EXISTE

                if (clientId != null && clientId > 0) {

                        client = packageRows(
                                        "FIDE_OBTENER_USUARIO_POR_ID_USUARIO_SP",

                                        new SqlParameter(
                                                        "P_ID_USUARIO",
                                                        Types.NUMERIC),

                                        new MapSqlParameterSource(
                                                        "P_ID_USUARIO",
                                                        clientId))

                                        .stream()
                                        .findFirst()
                                        .orElse(null);

                        // CONSULTAR DIRECCIONES ACTIVAS DEL CLIENTE

                        List<Map<String, Object>> clientAddresses = packageRows("FIDE_OBTENER_DIRECCIONES_SP")
                                        .stream()

                                        .filter(row -> clientId.equals(
                                                        number(row.get("ID_USUARIO"))))

                                        .filter(row -> ESTADO_ACTIVO.equals(
                                                        number(row.get("ID_ESTADO"))))

                                        .toList();

                        // CONSULTAR UBICACIONES SOLO SI EXISTEN DIRECCIONES

                        if (!clientAddresses.isEmpty()) {

                                Map<Long, String> provinces = names(
                                                "FIDE_OBTENER_PROVINCIAS_SP",
                                                "ID_PROVINCIA",
                                                "NOMBRE_PROVINCIA");

                                Map<Long, String> cantons = names(
                                                "FIDE_OBTENER_CANTONES_SP",
                                                "ID_CANTON",
                                                "NOMBRE_CANTON");

                                Map<Long, String> districts = names(
                                                "FIDE_OBTENER_DISTRITOS_SP",
                                                "ID_DISTRITO",
                                                "NOMBRE_DISTRITO");

                                addresses = clientAddresses
                                                .stream()
                                                .map(row -> fullAddress(
                                                                row,
                                                                provinces,
                                                                cantons,
                                                                districts))
                                                .toList();
                        }
                }

                // CONSULTAR INFORMACION DEL VEHICULO

                Map<Long, String> brands = names(
                                "FIDE_OBTENER_MARCAS_SP",
                                "ID_MARCA",
                                "NOMBRE_MARCA");

                Map<Long, String> models = names(
                                "FIDE_OBTENER_MODELOS_SP",
                                "ID_MODELO",
                                "NOMBRE_MODELO");

                Map<Long, String> years = names(
                                "FIDE_OBTENER_ANIOS_SP",
                                "ID_ANIO",
                                "ANIO");

                VehiculoDetalleIncidente result = new VehiculoDetalleIncidente();

                result.setIdCliente(clientId);

                result.setNombreCliente(
                                client == null
                                                ? null
                                                : fullName(
                                                                text(client.get("NOMBRE")),
                                                                text(client.get("PRIMER_APELLIDO")),
                                                                text(client.get("SEGUNDO_APELLIDO"))));

                result.setDireccionesCliente(addresses);

                result.setDireccionCliente(
                                String.join(" | ", addresses));

                result.setPlaca(
                                text(vehicle.get("PLACA")));

                result.setCodigoChasis(
                                text(vehicle.get("CODIGO_CHASIS")));

                result.setMarca(
                                brands.get(number(vehicle.get("ID_MARCA"))));

                result.setModelo(
                                models.get(number(vehicle.get("ID_MODELO"))));

                result.setAnio(
                                years.get(number(vehicle.get("ID_ANIO"))));

                return Optional.of(result);
        }

        /*
         * CONSULTAR NOMBRE DEL PROPIETARIO DEL VEHICULO
         */

        public Optional<String> findVehicleOwnerName(
                        Long vehicleId) {

                if (vehicleId == null || vehicleId <= 0) {

                        return Optional.empty();
                }

                Map<String, Object> vehicle = packageRows(
                                "FIDE_OBTENER_VEHICULO_POR_ID_SP",

                                new SqlParameter(
                                                "P_ID_VEHICULO",
                                                Types.NUMERIC),

                                new MapSqlParameterSource(
                                                "P_ID_VEHICULO",
                                                vehicleId))

                                .stream()
                                .findFirst()
                                .orElse(null);

                if (vehicle == null) {

                        return Optional.empty();
                }

                Long clientId = number(vehicle.get("ID_USUARIO"));

                if (clientId == null || clientId <= 0) {

                        return Optional.empty();
                }

                Map<String, Object> client = packageRows(
                                "FIDE_OBTENER_USUARIO_POR_ID_USUARIO_SP",

                                new SqlParameter(
                                                "P_ID_USUARIO",
                                                Types.NUMERIC),

                                new MapSqlParameterSource(
                                                "P_ID_USUARIO",
                                                clientId))

                                .stream()
                                .findFirst()
                                .orElse(null);

                if (client == null) {

                        return Optional.empty();
                }

                String name = fullName(
                                text(client.get("NOMBRE")),
                                text(client.get("PRIMER_APELLIDO")),
                                text(client.get("SEGUNDO_APELLIDO")));

                return name.isBlank()
                                ? Optional.empty()
                                : Optional.of(name);
        }

        /*
         * CONSULTAR HISTORIAL DE SERVICIOS DEL INCIDENTE
         *
         * DESCRIPCION:
         * CONSULTA PRIMERO LOS HISTORIALES Y REPARACIONES.
         * EVITA CONSULTAR CATALOGOS CUANDO EL INCIDENTE
         * NO TIENE HISTORIAL REGISTRADO.
         */

        public List<HistorialServicioIncidente> findServiceHistory(
                        Long incidentId) {

                if (incidentId == null || incidentId <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador del incidente no es válido.");
                }

                List<Map<String, Object>> unitHistory = packageRows("FIDE_OBTENER_HISTORIALES_UNIDADES_SP")
                                .stream()
                                .filter(row -> incidentId.equals(
                                                number(row.get("ID_INCIDENTE"))))
                                .toList();

                List<Map<String, Object>> repairs = packageRows("FIDE_OBTENER_REPARACIONES_SP")
                                .stream()
                                .filter(row -> incidentId.equals(
                                                number(row.get("ID_INCIDENTE"))))
                                .toList();

                // FINALIZAR SI NO EXISTEN HISTORIALES

                if (unitHistory.isEmpty() && repairs.isEmpty()) {

                        return List.of();
                }

                List<HistorialServicioIncidente> history = new ArrayList<>();

                // CONSULTAR UNIDADES SOLO SI EXISTE ASISTENCIA VIAL

                Map<Long, Map<String, Object>> units = unitHistory.isEmpty()
                                ? Map.of()
                                : byId(
                                                "FIDE_OBTENER_UNIDADES_SP",
                                                "ID_UNIDAD");

                Map<Long, String> unitTypes = unitHistory.isEmpty()
                                ? Map.of()
                                : names(
                                                "FIDE_OBTENER_TIPOS_UNIDADES_SP",
                                                "ID_TIPO_UNIDAD",
                                                "NOMBRE_TIPO_UNIDAD");

                Map<Long, Map<String, Object>> users = byId(
                                "FIDE_OBTENER_USUARIOS_SP",
                                "ID_USUARIO");

                Map<Long, String> states = names(
                                "FIDE_OBTENER_ESTADOS_SP",
                                "ID_ESTADO",
                                "NOMBRE_ESTADO");

                // HISTORIAL DE ASISTENCIA VIAL

                for (Map<String, Object> row : unitHistory) {

                        HistorialServicioIncidente item = new HistorialServicioIncidente();

                        item.setEtapa("Asistencia vial");

                        Long unitId = number(row.get("ID_UNIDAD"));

                        Long responsibleId = number(row.get("ID_RESPONSABLE"));

                        Map<String, Object> unit = unitId == null
                                        ? null
                                        : units.get(unitId);

                        Map<String, Object> user = responsibleId == null
                                        ? null
                                        : users.get(responsibleId);

                        if (unit != null) {

                                String resource = Stream.of(
                                                unitTypes.get(
                                                                number(unit.get("ID_TIPO_UNIDAD"))),

                                                text(unit.get("NOMBRE_UNIDAD")),

                                                text(unit.get("PLACA_UNIDAD")))

                                                .filter(value -> value != null && !value.isBlank())

                                                .collect(Collectors.joining(" · "));

                                item.setRecurso(resource);

                        } else {

                                item.setRecurso("Unidad no disponible");
                        }

                        item.setResponsable(
                                        user == null
                                                        ? null
                                                        : fullName(
                                                                        text(user.get("NOMBRE")),
                                                                        text(user.get("PRIMER_APELLIDO")),
                                                                        text(user.get("SEGUNDO_APELLIDO"))));

                        item.setEstado(
                                        states.get(number(row.get("ID_ESTADO"))));

                        item.setDetalle(
                                        text(row.get("OBSERVACIONES")));

                        item.setFechaInicio(
                                        toLocalDate(row.get("FECHA_SALIDA_UNIDAD")));

                        item.setHoraInicio(
                                        text(row.get("HORA_SALIDA_UNIDAD")));

                        item.setFechaFin(
                                        toLocalDate(row.get("FECHA_REGRESO_UNIDAD")));

                        item.setHoraFin(
                                        text(row.get("HORA_REGRESO_UNIDAD")));

                        history.add(item);
                }

                // HISTORIAL DE REPARACIONES EN TALLER

                for (Map<String, Object> row : repairs) {

                        HistorialServicioIncidente item = new HistorialServicioIncidente();

                        item.setEtapa("Taller");

                        Long mechanicId = number(row.get("ID_MECANICO"));

                        Map<String, Object> user = mechanicId == null
                                        ? null
                                        : users.get(mechanicId);

                        item.setRecurso(
                                        "Reparación #"
                                                        + number(row.get("ID_REPARACION")));

                        item.setResponsable(
                                        user == null
                                                        ? null
                                                        : fullName(
                                                                        text(user.get("NOMBRE")),
                                                                        text(user.get("PRIMER_APELLIDO")),
                                                                        text(user.get("SEGUNDO_APELLIDO"))));

                        item.setEstado(
                                        states.get(number(row.get("ID_ESTADO"))));

                        item.setDetalle(
                                        text(row.get("DESCRIPCION_REPARACION")));

                        item.setFechaInicio(
                                        toLocalDate(row.get("FECHA_INGRESO_TALLER")));

                        item.setFechaFin(
                                        toLocalDate(row.get("FECHA_SALIDA_TALLER")));

                        history.add(item);
                }

                // ORDENAR HISTORIAL POR FECHA

                history.sort(
                                Comparator.comparing(
                                                historial -> historial.getFechaInicio(),
                                                Comparator.nullsLast(
                                                                Comparator.naturalOrder())));

                return history;
        }

        /*
         * CONSULTAR FACTURACION DEL INCIDENTE
         *
         * DESCRIPCION:
         * CONSULTA PRIMERO LAS VENTAS DEL INCIDENTE.
         * SI NO EXISTEN VENTAS, EVITA CONSULTAR
         * FACTURAS, ESTADOS Y PAGOS INNECESARIAMENTE.
         *
         * ESTADOS DE FACTURACION:
         * 82 - FACTURA PENDIENTE
         * 83 - FACTURA PAGADA
         * 84 - FACTURA ANULADA
         */

        public List<FacturacionIncidente> findBilling(
                        Long incidentId) {

                if (incidentId == null || incidentId <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador del incidente no es válido.");
                }

                return findBillingByIncidentIds(Set.of(incidentId));
        }

        /*
         * CONSULTAR FACTURACION AGRUPADA DE INCIDENTES
         * LOS IDENTIFICADORES DEBEN ESTAR AUTORIZADOS POR EL SERVICIO.
         */
        public List<FacturacionIncidente> findBillingByIncidentIds(
                        Set<Long> incidentIds) {

                if (incidentIds == null) {
                        throw new IllegalArgumentException("Los incidentes no son válidos.");
                }
                for (Long id : incidentIds) {
                        if (id == null || id <= 0) {
                                throw new IllegalArgumentException("El identificador del incidente no es válido.");
                        }
                }
                if (incidentIds.isEmpty()) {
                        return List.of();
                }
                Set<Long> ids = Set.copyOf(incidentIds);

                // CONSULTAR VENTAS ASOCIADAS A LOS INCIDENTES

                List<Map<String, Object>> sales = packageRows("FIDE_OBTENER_VENTAS_SP")

                                .stream()

                                .filter(row -> {
                                        Long id = number(row.get("ID_INCIDENTE"));
                                        return id != null && ids.contains(id);
                                })

                                .sorted(Comparator.comparing(
                                                row -> toLocalDate(
                                                                row.get("FECHA_VENTA")),

                                                Comparator.nullsLast(
                                                                Comparator.naturalOrder())))

                                .toList();

                // FINALIZAR SI NO EXISTEN VENTAS

                if (sales.isEmpty()) {

                        return List.of();
                }

                // OBTENER IDENTIFICADORES DE LAS VENTAS

                Set<Long> saleIds = sales
                                .stream()
                                .map(row -> number(row.get("ID_VENTA")))
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet());

                // CONSULTAR FACTURAS ASOCIADAS A LAS VENTAS

                Map<Long, Map<String, Object>> invoices = packageRows("FIDE_OBTENER_FACTURAS_SP")

                                .stream()

                                .filter(row -> saleIds.contains(
                                                number(row.get("ID_VENTA"))))

                                .collect(Collectors.toMap(
                                                row -> number(row.get("ID_VENTA")),
                                                row -> row,
                                                (first, second) -> first));

                // CONSULTAR ESTADOS DE FACTURACION

                Map<Long, String> states = names(
                                "FIDE_OBTENER_ESTADOS_SP",
                                "ID_ESTADO",
                                "NOMBRE_ESTADO");

                // OBTENER IDENTIFICADORES DE LAS FACTURAS

                Set<Long> invoiceIds = invoices.values()
                                .stream()
                                .map(row -> number(row.get("ID_FACTURA")))
                                .filter(Objects::nonNull)
                                .collect(Collectors.toSet());

                // ALMACENAR PAGOS ACTIVOS POR FACTURA

                Map<Long, BigDecimal> payments = new HashMap<>();

                // CONSULTAR PAGOS SOLO SI EXISTEN FACTURAS

                if (!invoiceIds.isEmpty()) {

                        packageRows("FIDE_OBTENER_PAGOS_SP")

                                        .stream()

                                        .filter(row -> invoiceIds.contains(
                                                        number(row.get("ID_FACTURA"))))

                                        .filter(row -> ESTADO_ACTIVO.equals(
                                                        number(row.get("ID_ESTADO"))))

                                        .forEach(row -> {

                                                Long idFactura = number(row.get("ID_FACTURA"));

                                                BigDecimal monto = decimal(row.get("MONTO_APORTADO"));

                                                if (idFactura != null && monto != null) {

                                                        payments.merge(
                                                                        idFactura,
                                                                        monto,
                                                                        (acumulado, valor) -> acumulado.add(valor));
                                                }
                                        });
                }

                // CONSTRUIR INFORMACION DE FACTURACION

                return sales
                                .stream()
                                .map(row -> {

                                        FacturacionIncidente billing = new FacturacionIncidente();

                                        Long saleId = number(row.get("ID_VENTA"));

                                        // IDENTIFICADOR DEL INCIDENTE

                                        billing.setIdIncidente(number(row.get("ID_INCIDENTE")));

                                        // INFORMACION DE LA VENTA

                                        billing.setIdVenta(saleId);

                                        billing.setIdProforma(
                                                        number(row.get("ID_PROFORMA")));

                                        billing.setFechaVenta(
                                                        toLocalDate(row.get("FECHA_VENTA")));

                                        billing.setTotalVenta(
                                                        decimal(row.get("TOTAL_VENTA")));

                                        // CONSULTAR FACTURA ASOCIADA

                                        Map<String, Object> invoice = invoices.get(saleId);

                                        Long invoiceId = invoice == null
                                                        ? null
                                                        : number(invoice.get("ID_FACTURA"));

                                        billing.setIdFactura(invoiceId);

                                        // FECHA DE FACTURACION

                                        billing.setFechaFactura(
                                                        invoice == null
                                                                        ? null
                                                                        : toLocalDate(
                                                                                        invoice.get("FECHA_FACTURA")));

                                        // HORA DE FACTURACION

                                        billing.setHoraFactura(
                                                        invoice == null
                                                                        ? null
                                                                        : text(invoice.get("HORA_FACTURA")));

                                        // SUBTOTAL

                                        billing.setSubtotal(
                                                        invoice == null
                                                                        ? null
                                                                        : decimal(invoice.get("SUBTOTAL")));

                                        // DEDUCCIONES

                                        billing.setDeducciones(
                                                        invoice == null
                                                                        ? null
                                                                        : decimal(
                                                                                        invoice.get("TOTAL_DEDUCCIONES")));

                                        // IMPUESTOS

                                        billing.setImpuestos(
                                                        invoice == null
                                                                        ? null
                                                                        : decimal(
                                                                                        invoice.get("TOTAL_IMPUESTOS")));

                                        // TOTAL DE LA FACTURA

                                        billing.setTotalFactura(
                                                        invoice == null
                                                                        ? null
                                                                        : decimal(
                                                                                        invoice.get("TOTAL_FACTURA")));

                                        // TOTAL DE PAGOS ACTIVOS

                                        billing.setTotalPagado(
                                                        invoiceId == null
                                                                        ? BigDecimal.ZERO
                                                                        : payments.getOrDefault(
                                                                                        invoiceId,
                                                                                        BigDecimal.ZERO));

                                        // ESTADO DE FACTURACION

                                        Long idEstado = invoice == null
                                                        ? number(row.get("ID_ESTADO"))
                                                        : number(invoice.get("ID_ESTADO"));

                                        billing.setIdEstado(idEstado);

                                        billing.setEstado(states.get(idEstado));

                                        return billing;

                                }).toList();
        }

        /*
         * CONSULTAR DETALLES DE LA VENTA
         * EL SERVICIO DEBE VALIDAR LA AUTORIZACION DE LA VENTA.
         */
        public List<DetalleVenta> findSaleDetails(Long saleId) {

                if (saleId == null || saleId <= 0) {
                        throw new IllegalArgumentException(
                                        "El identificador de la venta no es válido.");
                }

                return packageRows(
                                "FIDE_OBTENER_DETALLES_VENTA_SP",
                                new SqlParameter("P_ID_VENTA", Types.NUMERIC),
                                new MapSqlParameterSource("P_ID_VENTA", saleId))
                                .stream()
                                .map(row -> {
                                        DetalleVenta detalle = new DetalleVenta();
                                        detalle.setIdDetalleVenta(number(row.get("ID_DETALLE_VENTA")));
                                        detalle.setIdVenta(number(row.get("ID_VENTA")));
                                        detalle.setIdServicioIncidente(number(row.get("ID_SERVICIO_INCIDENTE")));
                                        detalle.setIdRepuesto(number(row.get("ID_REPUESTO")));
                                        detalle.setDescripcion(text(row.get("DESCRIPCION")));
                                        detalle.setCantidad(decimal(row.get("CANTIDAD")));
                                        detalle.setPrecioUnitario(decimal(row.get("PRECIO_UNITARIO")));
                                        detalle.setIdEstado(number(row.get("ID_ESTADO")));

                                        if (!saleId.equals(detalle.getIdVenta())
                                                        || detalle.getIdDetalleVenta() == null
                                                        || detalle.getIdDetalleVenta() <= 0
                                                        || detalle.getIdEstado() == null
                                                        || !detalle.isTipoValido()
                                                        || !detalle.isImporteValido()) {
                                                throw new IllegalStateException(
                                                                "Oracle devolvió un detalle de venta inválido.");
                                        }
                                        return detalle;
                                }).toList();
        }

        /*
         * CONVERTIR FECHAS DE ORACLE
         */

        private static LocalDate toLocalDate(Object value) {

                if (value instanceof Date date) {

                        return date.toLocalDate();
                }

                if (value instanceof LocalDate localDate) {

                        return localDate;
                }

                if (value instanceof java.sql.Timestamp timestamp) {

                        return timestamp.toLocalDateTime().toLocalDate();
                }

                if (value instanceof java.time.LocalDateTime dateTime) {

                        return dateTime.toLocalDate();
                }

                return null;
        }

        /*
         * CONSTRUIR NOMBRE COMPLETO
         */

        private static String fullName(String... values) {

                return Arrays.stream(values)
                                .filter(value -> value != null && !value.isBlank())
                                .collect(Collectors.joining(" "));
        }

        /*
         * ORGANIZAR REGISTROS POR IDENTIFICADOR
         */

        private Map<Long, Map<String, Object>> byId(
                        String procedure,
                        String idColumn) {

                return packageRows(procedure)

                                .stream()

                                .filter(row -> number(
                                                row.get(idColumn)) != null)

                                .collect(Collectors.toMap(
                                                row -> number(row.get(idColumn)),
                                                row -> row,
                                                (first, second) -> first));
        }

        /*
         * ORGANIZAR NOMBRES POR IDENTIFICADOR
         */

        private Map<Long, String> names(
                        String procedure,
                        String idColumn,
                        String nameColumn) {

                return packageRows(procedure)

                                .stream()

                                .filter(row -> number(
                                                row.get(idColumn)) != null)

                                .filter(row -> text(
                                                row.get(nameColumn)) != null)

                                .collect(Collectors.toMap(
                                                row -> number(row.get(idColumn)),
                                                row -> text(row.get(nameColumn)),
                                                (first, second) -> first));
        }

        /*
         * EJECUTAR PROCEDIMIENTO SIN PARAMETROS DE ENTRADA
         */

        private List<Map<String, Object>> packageRows(
                        String procedure) {

                return medir(
                                procedure,
                                () -> OraclePackageSupport.rows(
                                                OraclePackageSupport.call(
                                                                jdbc,
                                                                procedure,
                                                                OraclePackageSupport.cursor())

                                                                .execute(
                                                                                new MapSqlParameterSource())));
        }

        /*
         * EJECUTAR PROCEDIMIENTO CON PARAMETRO DE ENTRADA
         */

        private List<Map<String, Object>> packageRows(
                        String procedure,
                        SqlParameter parameter,
                        MapSqlParameterSource values) {

                return medir(
                                procedure,
                                () -> OraclePackageSupport.rows(
                                                OraclePackageSupport.call(
                                                                jdbc,
                                                                procedure,
                                                                parameter,
                                                                OraclePackageSupport.cursor())

                                                                .execute(values)));
        }

        /*
         * MEDIR TIEMPO DE EJECUCION DE PROCEDIMIENTOS
         */

        private <T> T medir(
                        String procedure,
                        Supplier<T> operation) {

                long started = System.nanoTime();

                try {

                        return operation.get();

                } finally {

                        log.info(
                                        "INCIDENTE_DB_TIMING procedure={} elapsedMs={}",
                                        procedure,
                                        (System.nanoTime() - started) / 1_000_000);
                }
        }

        /*
         * CONSTRUIR DIRECCION COMPLETA
         */

        private String fullAddress(
                        Map<String, Object> row,
                        Map<Long, String> provinces,
                        Map<Long, String> cantons,
                        Map<Long, String> districts) {

                String base = Stream.of(
                                provinces.get(
                                                number(row.get("ID_PROVINCIA"))),

                                cantons.get(
                                                number(row.get("ID_CANTON"))),

                                districts.get(
                                                number(row.get("ID_DISTRITO"))))

                                .filter(value -> value != null && !value.isBlank())

                                .collect(Collectors.joining(", "));

                String notes = text(row.get("OTRAS_SENAS"));

                if (notes == null || notes.isBlank()) {

                        return base;
                }

                return base.isBlank()
                                ? notes
                                : base + " - " + notes;
        }

        /*
         * CONVERTIR VALORES NUMERICOS
         */

        private static Long number(Object value) {

                return value instanceof Number number
                                ? number.longValue()
                                : null;
        }

        /*
         * CONVERTIR VALORES DE TEXTO
         */

        private static String text(Object value) {

                return value == null
                                ? null
                                : value.toString();
        }

        /*
         * CONVERTIR MONTOS DE ORACLE
         *
         * DESCRIPCION:
         * CONVIERTE LOS VALORES NUMERICOS A BIGDECIMAL
         * SIN REALIZAR CONVERSIONES INTERMEDIAS A DOUBLE.
         */

        private static BigDecimal decimal(Object value) {

                if (value instanceof BigDecimal decimal) {

                        return decimal;
                }

                if (value instanceof Number number) {

                        return new BigDecimal(number.toString());
                }

                return null;
        }

        /*
         * CONVERTIR TEXTO VACIO A NULL
         */

        private static String emptyToNull(String value) {

                return value == null || value.isBlank()
                                ? null
                                : value.trim();
        }

        /*
         * CONSULTAR OPCIONES DE CATALOGOS
         */

        private List<OpcionIncidente> options(
                        String procedure,
                        String idColumn,
                        String labelColumn) {

                return options(
                                procedure,
                                idColumn,
                                labelColumn,
                                null,
                                null);
        }

        /*
         * CONSULTAR OPCIONES DE CATALOGOS
         * CON RELACIONES Y ESTADOS
         */

        private List<OpcionIncidente> options(
                        String procedure,
                        String idColumn,
                        String labelColumn,
                        String relatedColumn,
                        String statusColumn) {

                var call = new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(procedure)
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(
                                                new SqlOutParameter(
                                                                "P_RESULTADO",
                                                                Types.REF_CURSOR,
                                                                (rs, row) -> {

                                                                        OpcionIncidente option = new OpcionIncidente();

                                                                        option.setId(
                                                                                        rs.getLong(idColumn));

                                                                        String label = rs.getString(labelColumn);

                                                                        option.setEtiqueta(
                                                                                        label == null || label.isBlank()
                                                                                                        ? "Registro " + option
                                                                                                                        .getId()
                                                                                                        : label);

                                                                        if (relatedColumn != null) {

                                                                                option.setRelacionId(
                                                                                                rs.getLong(relatedColumn));
                                                                        }

                                                                        if (statusColumn != null) {

                                                                                option.setEstadoId(
                                                                                                rs.getLong(statusColumn));
                                                                        }

                                                                        return option;
                                                                }));

                List<OpcionIncidente> options = medir(
                                procedure,
                                () -> cursor(
                                                call.execute(
                                                                new MapSqlParameterSource())));

                return statusColumn == null
                                ? options
                                : options.stream()
                                                .filter(option -> ESTADO_ACTIVO.equals(
                                                                option.getEstadoId()))
                                                .toList();
        }

        /*
         * DEFINIR PARAMETROS DEL INCIDENTE
         */

        private static SqlParameter[] incidentParameters(
                        boolean withId) {

                if (withId) {

                        return new SqlParameter[] {

                                        new SqlParameter(
                                                        "P_ID_INCIDENTE",
                                                        Types.NUMERIC),

                                        new SqlParameter(
                                                        "P_ID_VEHICULO",
                                                        Types.NUMERIC),

                                        new SqlParameter(
                                                        "P_FECHA_REPORTE",
                                                        Types.DATE),

                                        new SqlParameter(
                                                        "P_HORA_REPORTE",
                                                        Types.VARCHAR),

                                        new SqlParameter(
                                                        "P_DETALLES_INCIDENTE",
                                                        Types.VARCHAR),

                                        new SqlParameter(
                                                        "P_ID_TIPO_INCIDENTE",
                                                        Types.NUMERIC),

                                        new SqlParameter(
                                                        "P_ID_PRIORIDAD",
                                                        Types.NUMERIC),

                                        new SqlParameter(
                                                        "P_ID_ESTADO",
                                                        Types.NUMERIC),

                                        new SqlParameter(
                                                        "P_ID_USUARIO",
                                                        Types.NUMERIC),

                                        new SqlParameter(
                                                        "P_ID_TALLER",
                                                        Types.NUMERIC),

                                        new SqlParameter(
                                                        "P_FECHA_CIERRE",
                                                        Types.DATE),

                                        new SqlParameter(
                                                        "P_HORA_CIERRE",
                                                        Types.VARCHAR)
                        };
                }

                return new SqlParameter[] {

                                new SqlParameter(
                                                "P_ID_VEHICULO",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_FECHA_REPORTE",
                                                Types.DATE),

                                new SqlParameter(
                                                "P_HORA_REPORTE",
                                                Types.VARCHAR),

                                new SqlParameter(
                                                "P_DETALLES_INCIDENTE",
                                                Types.VARCHAR),

                                new SqlParameter(
                                                "P_ID_TIPO_INCIDENTE",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_ID_PRIORIDAD",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_ID_ESTADO",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_ID_USUARIO",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_ID_TALLER",
                                                Types.NUMERIC),

                                new SqlParameter(
                                                "P_FECHA_CIERRE",
                                                Types.DATE),

                                new SqlParameter(
                                                "P_HORA_CIERRE",
                                                Types.VARCHAR),

                                new SqlOutParameter(
                                                "P_ID_INCIDENTE",
                                                Types.NUMERIC)
                };
        }

        /*
         * ASIGNAR PARAMETROS DEL INCIDENTE
         */

        private static MapSqlParameterSource parameters(
                        Incidente i,
                        boolean withId) {

                var p = new MapSqlParameterSource();

                if (withId) {

                        p.addValue(
                                        "P_ID_INCIDENTE",
                                        i.getId(),
                                        Types.NUMERIC);
                }

                return p

                                .addValue(
                                                "P_ID_VEHICULO",
                                                i.getIdVehiculo(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_FECHA_REPORTE",
                                                sqlDate(i.getFechaReporte()),
                                                Types.DATE)

                                .addValue(
                                                "P_HORA_REPORTE",
                                                i.getHoraReporte(),
                                                Types.VARCHAR)

                                .addValue(
                                                "P_DETALLES_INCIDENTE",
                                                i.getDetalles(),
                                                Types.VARCHAR)

                                .addValue(
                                                "P_ID_TIPO_INCIDENTE",
                                                i.getIdTipoIncidente(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_PRIORIDAD",
                                                i.getIdPrioridad(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_ESTADO",
                                                i.getIdEstado(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_USUARIO",
                                                i.getIdUsuario(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_FECHA_CIERRE",
                                                sqlDate(i.getFechaCierre()),
                                                Types.DATE)

                                .addValue(
                                                "P_HORA_CIERRE",
                                                i.getHoraCierre(),
                                                Types.VARCHAR)

                                .addValue(
                                                "P_ID_TALLER",
                                                i.getIdTaller(),
                                                Types.NUMERIC);
        }

        /*
         * CONVERTIR LOCALDATE A DATE
         */

        private static Date sqlDate(LocalDate value) {

                return value == null
                                ? null
                                : Date.valueOf(value);
        }

        /*
         * MAPEAR DETALLE DEL INCIDENTE
         */

        private static Incidente mapIncidente(
                        ResultSet rs) throws SQLException {

                Incidente i = new Incidente();

                i.setId(
                                rs.getLong("ID_INCIDENTE"));

                Number usuarioId = (Number) rs.getObject("ID_USUARIO");

                i.setIdUsuario(
                                usuarioId == null
                                                ? null
                                                : usuarioId.longValue());

                i.setIdCliente(
                                usuarioId == null
                                                ? null
                                                : usuarioId.longValue());

                i.setIdVehiculo(
                                rs.getLong("ID_VEHICULO"));

                i.setPlacaVehiculo(rs.getString("PLACA"));

                i.setVehiculoEtiqueta(rs.getString("PLACA"));

                i.setFechaReporte(
                                rs.getDate("FECHA_REPORTE") == null
                                                ? null
                                                : rs.getDate("FECHA_REPORTE").toLocalDate());

                i.setHoraReporte(
                                rs.getString("HORA_REPORTE"));

                i.setDetalles(
                                rs.getString("DETALLES_INCIDENTE"));

                i.setIdProvincia(
                                rs.getLong("ID_PROVINCIA"));

                i.setIdCanton(
                                rs.getLong("ID_CANTON"));

                i.setIdDistrito(
                                rs.getLong("ID_DISTRITO"));

                i.setOtrasSenas(
                                rs.getString("OTRAS_SENAS"));

                i.setIdTipoIncidente(
                                rs.getLong("ID_TIPO_INCIDENTE"));

                i.setIdPrioridad(
                                rs.getLong("ID_PRIORIDAD"));

                i.setIdEstado(
                                rs.getLong("ID_ESTADO"));

                Number tallerId = (Number) rs.getObject("ID_TALLER");

                i.setIdTaller(
                                tallerId == null
                                                ? null
                                                : tallerId.longValue());

                i.setFechaCierre(
                                rs.getDate("FECHA_CIERRE") == null
                                                ? null
                                                : rs.getDate("FECHA_CIERRE").toLocalDate());

                i.setHoraCierre(
                                rs.getString("HORA_CIERRE"));

                return i;
        }

        /*
         * RECUPERAR RESULTADO DEL CURSOR
         */

        @SuppressWarnings("unchecked")
        private static <T> List<T> cursor(
                        Map<String, Object> result) {

                Object rows = result.get("P_RESULTADO");

                if (!(rows instanceof List<?>)) {

                        throw new IllegalStateException(
                                        "Oracle no devolvió un cursor de resultados válido.");
                }

                return (List<T>) rows;
        }
}