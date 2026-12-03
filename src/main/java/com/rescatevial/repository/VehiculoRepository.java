package com.rescatevial.repository;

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

import com.rescatevial.domain.OpcionVehiculo;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.domain.VehiculoIncidenteForm;

/*
 * REPOSITORIO DE VEHICULOS
 *
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * ADMINISTRA LAS OPERACIONES DE VEHICULOS
 * MEDIANTE LOS PROCEDIMIENTOS ALMACENADOS
 * DEL PACKAGE DE ORACLE.
 *
 * NO SE REALIZAN CONSULTAS SQL DIRECTAS
 * A LAS TABLAS DESDE JAVA.
 */

@Repository
public class VehiculoRepository {

        private final JdbcTemplate jdbc;

        /*
         * CONSTRUCTOR DEL REPOSITORIO
         */

        public VehiculoRepository(JdbcTemplate jdbc) {

                this.jdbc = jdbc;
        }

        /*
         * CONFIGURAR PROCEDIMIENTO ALMACENADO
         *
         * DESCRIPCION:
         * CENTRALIZA LA CONFIGURACION DE LAS
         * LLAMADAS AL PACKAGE DE ORACLE.
         */

        private SimpleJdbcCall procedimiento(
                        String nombre,
                        SqlParameter... parametros) {

                return new SimpleJdbcCall(jdbc)
                                .withCatalogName(
                                                OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                                .withProcedureName(nombre)
                                .withoutProcedureColumnMetaDataAccess()
                                .declareParameters(parametros);
        }

        /*
         * OBTENER IDENTIFICADOR NUMERICO
         *
         * DESCRIPCION:
         * PERMITE RECUPERAR VALORES NUMERICOS
         * DE ORACLE CONSERVANDO LOS NULOS.
         *
         * EVITA CONVERTIR UN NULL DE ORACLE
         * EN UN IDENTIFICADOR CON VALOR CERO.
         */

        private static Long obtenerLong(
                        ResultSet rs,
                        String columna) throws SQLException {

                long valor = rs.getLong(columna);

                if (rs.wasNull()) {

                        return null;
                }

                return valor;
        }

        /*
         * MAPEAR VEHICULO
         *
         * DESCRIPCION:
         * CONVIERTE LOS REGISTROS DEL CURSOR
         * DE ORACLE EN OBJETOS VEHICULO.
         *
         * EL PROPIETARIO PUEDE SER NULO.
         */

        private static Vehiculo mapVehiculo(
                        ResultSet rs,
                        int fila) throws SQLException {

                Vehiculo vehiculo = new Vehiculo();

                vehiculo.setId(
                                obtenerLong(
                                                rs,
                                                "ID_VEHICULO"));

                vehiculo.setPlaca(
                                rs.getString("PLACA"));

                vehiculo.setCodigoChasis(
                                rs.getString("CODIGO_CHASIS"));

                vehiculo.setIdMarca(
                                obtenerLong(
                                                rs,
                                                "ID_MARCA"));

                vehiculo.setIdModelo(
                                obtenerLong(
                                                rs,
                                                "ID_MODELO"));

                vehiculo.setIdAnio(
                                obtenerLong(
                                                rs,
                                                "ID_ANIO"));

                vehiculo.setIdEstado(
                                obtenerLong(
                                                rs,
                                                "ID_ESTADO"));

                /*
                 * CONSERVAR EL PROPIETARIO NULO
                 * CUANDO EL VEHICULO NO TENGA
                 * UN USUARIO ASOCIADO.
                 */

                vehiculo.setIdUsuario(
                                obtenerLong(
                                                rs,
                                                "ID_USUARIO"));

                return vehiculo;
        }

        /*
         * MAPEAR MARCA
         */

        private static OpcionVehiculo mapMarca(
                        ResultSet rs,
                        int fila) throws SQLException {

                OpcionVehiculo dato = new OpcionVehiculo();

                dato.setId(
                                obtenerLong(
                                                rs,
                                                "ID_MARCA"));

                dato.setNombre(
                                rs.getString(
                                                "NOMBRE_MARCA"));

                dato.setEstadoId(
                                obtenerLong(
                                                rs,
                                                "ID_ESTADO"));

                return dato;
        }

        /*
         * MAPEAR MODELO
         *
         * DESCRIPCION:
         * CONSERVA LA RELACION ENTRE
         * EL MODELO Y SU MARCA.
         */

        private static OpcionVehiculo mapModelo(
                        ResultSet rs,
                        int fila) throws SQLException {

                OpcionVehiculo dato = new OpcionVehiculo();

                dato.setId(
                                obtenerLong(
                                                rs,
                                                "ID_MODELO"));

                dato.setNombre(
                                rs.getString(
                                                "NOMBRE_MODELO"));

                dato.setPadreId(
                                obtenerLong(
                                                rs,
                                                "ID_MARCA"));

                dato.setEstadoId(
                                obtenerLong(
                                                rs,
                                                "ID_ESTADO"));

                return dato;
        }

        /*
         * MAPEAR ANIO
         *
         * DESCRIPCION:
         * CONVIERTE LOS REGISTROS DEL CATALOGO
         * DE ANIOS EN OBJETOS OPCIONVEHICULO.
         *
         * EL CATALOGO DE ANIOS ES INDEPENDIENTE
         * DEL CATALOGO DE MODELOS.
         */

        private static OpcionVehiculo mapAnio(
                        ResultSet rs,
                        int fila) throws SQLException {

                OpcionVehiculo dato = new OpcionVehiculo();

                dato.setId(
                                obtenerLong(
                                                rs,
                                                "ID_ANIO"));

                Object anio = rs.getObject("ANIO");

                dato.setNombre(
                                anio == null
                                                ? "Sin año"
                                                : String.valueOf(anio));

                dato.setPadreId(null);

                dato.setEstadoId(
                                obtenerLong(
                                                rs,
                                                "ID_ESTADO"));

                return dato;
        }

        /*
         * RECUPERAR RESULTADOS DEL CURSOR
         *
         * DESCRIPCION:
         * VALIDA LA RESPUESTA DEL
         * PROCEDIMIENTO ALMACENADO.
         */

        @SuppressWarnings("unchecked")
        private static <T> List<T> cursor(
                        Map<String, Object> salida) {

                if (salida == null
                                || !salida.containsKey("P_RESULTADO")) {

                        throw new IllegalStateException(
                                        "Oracle no devolvió el cursor P_RESULTADO.");
                }

                Object resultado = salida.get("P_RESULTADO");

                if (!(resultado instanceof List<?>)) {

                        throw new IllegalStateException(
                                        "Oracle devolvió un cursor inválido.");
                }

                return (List<T>) resultado;
        }

        /*
         * LISTAR VEHICULOS
         *
         * PROCEDIMIENTO:
         * FIDE_OBTENER_VEHICULOS_SP
         */

        public List<Vehiculo> listar() {

                SimpleJdbcCall call = procedimiento(
                                "FIDE_OBTENER_VEHICULOS_SP",

                                new SqlOutParameter(
                                                "P_RESULTADO",
                                                Types.REF_CURSOR,
                                                VehiculoRepository::mapVehiculo));

                return cursor(
                                call.execute(
                                                new MapSqlParameterSource()));
        }

        /*
         * BUSCAR VEHICULO POR IDENTIFICADOR
         *
         * PROCEDIMIENTO:
         * FIDE_OBTENER_VEHICULO_POR_ID_SP
         */

        public Optional<Vehiculo> buscar(
                        Long id) {

                if (id == null || id <= 0) {

                        return Optional.empty();
                }

                SimpleJdbcCall call = procedimiento(
                                "FIDE_OBTENER_VEHICULO_POR_ID_SP",

                                new SqlParameter(
                                                "P_ID_VEHICULO",
                                                Types.NUMERIC),

                                new SqlOutParameter(
                                                "P_RESULTADO",
                                                Types.REF_CURSOR,
                                                VehiculoRepository::mapVehiculo));

                MapSqlParameterSource parametros = new MapSqlParameterSource()
                                .addValue(
                                                "P_ID_VEHICULO",
                                                id,
                                                Types.NUMERIC);

                List<Vehiculo> registros = cursor(
                                call.execute(parametros));

                if (registros.size() > 1) {

                        throw new IllegalStateException(
                                        "Oracle devolvió más de un vehículo "
                                                        + "para el identificador solicitado.");
                }

                return registros.stream().findFirst();
        }

        /*
         * BUSCAR VEHICULO POR PLACA
         *
         * DESCRIPCION:
         * BUSCA UN VEHICULO EXISTENTE
         * UTILIZANDO LA PLACA NORMALIZADA.
         *
         * UTILIZA EL PROCEDIMIENTO EXISTENTE
         * DE CONSULTA DE VEHICULOS.
         *
         * NO MODIFICA EL PROPIETARIO
         * NI LOS DATOS DEL VEHICULO.
         */

        public Optional<Vehiculo> buscarPorPlaca(
                        String placa) {

                String normalizada = normalizarPlaca(placa);

                if (normalizada == null) {

                        return Optional.empty();
                }

                List<Vehiculo> coincidencias = listar()
                                .stream()
                                .filter(vehiculo -> normalizada.equals(
                                                normalizarPlaca(
                                                                vehiculo.getPlaca())))
                                .toList();

                if (coincidencias.size() > 1) {

                        throw new IllegalStateException(
                                        "Existe más de un vehículo "
                                                        + "registrado con esa placa.");
                }

                return coincidencias.stream().findFirst();
        }

        /*
         * LISTAR MARCAS
         *
         * PROCEDIMIENTO:
         * FIDE_OBTENER_MARCAS_SP
         */

        public List<OpcionVehiculo> marcas() {

                SimpleJdbcCall call = procedimiento(
                                "FIDE_OBTENER_MARCAS_SP",

                                new SqlOutParameter(
                                                "P_RESULTADO",
                                                Types.REF_CURSOR,
                                                VehiculoRepository::mapMarca));

                return cursor(
                                call.execute(
                                                new MapSqlParameterSource()));
        }

        /*
         * LISTAR MODELOS
         *
         * PROCEDIMIENTO:
         * FIDE_OBTENER_MODELOS_SP
         */

        public List<OpcionVehiculo> modelos() {

                SimpleJdbcCall call = procedimiento(
                                "FIDE_OBTENER_MODELOS_SP",

                                new SqlOutParameter(
                                                "P_RESULTADO",
                                                Types.REF_CURSOR,
                                                VehiculoRepository::mapModelo));

                return cursor(
                                call.execute(
                                                new MapSqlParameterSource()));
        }

        /*
         * LISTAR AÑOS
         *
         * PROCEDIMIENTO:
         * FIDE_OBTENER_ANIOS_SP
         */

        public List<OpcionVehiculo> anios() {

                SimpleJdbcCall call = procedimiento(
                                "FIDE_OBTENER_ANIOS_SP",

                                new SqlOutParameter(
                                                "P_RESULTADO",
                                                Types.REF_CURSOR,
                                                VehiculoRepository::mapAnio));

                return cursor(
                                call.execute(
                                                new MapSqlParameterSource()));
        }

        /*
         * PREPARAR PARAMETROS DEL VEHICULO
         *
         * DESCRIPCION:
         * CENTRALIZA LOS PARAMETROS
         * UTILIZADOS PARA INSERTAR
         * Y MODIFICAR VEHICULOS.
         *
         * PERMITE ENVIAR UN PROPIETARIO
         * NULO A ORACLE.
         */

        private static MapSqlParameterSource parametros(
                        Vehiculo vehiculo) {

                return new MapSqlParameterSource()

                                .addValue(
                                                "P_PLACA",
                                                vehiculo.getPlaca(),
                                                Types.VARCHAR)

                                .addValue(
                                                "P_CODIGO_CHASIS",
                                                vehiculo.getCodigoChasis(),
                                                Types.VARCHAR)

                                .addValue(
                                                "P_ID_MARCA",
                                                vehiculo.getIdMarca(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_MODELO",
                                                vehiculo.getIdModelo(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_ANIO",
                                                vehiculo.getIdAnio(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_ESTADO",
                                                vehiculo.getIdEstado(),
                                                Types.NUMERIC)

                                .addValue(
                                                "P_ID_USUARIO",
                                                vehiculo.getIdUsuario(),
                                                Types.NUMERIC);
        }

        /*
         * INSERTAR VEHICULO
         *
         * PROCEDIMIENTO:
         * FIDE_INSERTAR_VEHICULOS_SP
         *
         * DESCRIPCION:
         * REGISTRA UN VEHICULO NUEVO
         * MEDIANTE EL PACKAGE DE ORACLE.
         *
         * EL PROPIETARIO PUEDE ENVIARSE
         * COMO NULL DESDE JAVA.
         *
         * LA RECUPERACION DEL IDENTIFICADOR
         * SE REALIZA EN VEHICULOSERVICE.
         */

        public void insertar(
                        Vehiculo vehiculo) {

                validarVehiculo(vehiculo);

                SimpleJdbcCall call = procedimiento(
                                "FIDE_INSERTAR_VEHICULOS_SP",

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
                                parametros(vehiculo));
        }

        /*
         * MODIFICAR VEHICULO
         *
         * PROCEDIMIENTO:
         * FIDE_MODIFICAR_VEHICULOS_SP
         *
         * DESCRIPCION:
         * ACTUALIZA LOS DATOS DEL
         * VEHICULO REGISTRADO.
         */

        public void modificar(
                        Vehiculo vehiculo) {

                validarVehiculo(vehiculo);

                validarIdentificador(
                                vehiculo.getId(),
                                "vehículo");

                SimpleJdbcCall call = procedimiento(
                                "FIDE_MODIFICAR_VEHICULOS_SP",

                                new SqlParameter(
                                                "P_ID_VEHICULO",
                                                Types.NUMERIC),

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

                MapSqlParameterSource valores = parametros(vehiculo)
                                .addValue(
                                                "P_ID_VEHICULO",
                                                vehiculo.getId(),
                                                Types.NUMERIC);

                call.execute(valores);
        }

        /*
         * DESACTIVAR VEHICULO
         *
         * PROCEDIMIENTO:
         * FIDE_ELIMINAR_VEHICULOS_SP
         */

        public void desactivar(
                        Long id) {

                validarIdentificador(
                                id,
                                "vehículo");

                SimpleJdbcCall call = procedimiento(
                                "FIDE_ELIMINAR_VEHICULOS_SP",

                                new SqlParameter(
                                                "P_ID_VEHICULO",
                                                Types.NUMERIC));

                MapSqlParameterSource valores = new MapSqlParameterSource()
                                .addValue(
                                                "P_ID_VEHICULO",
                                                id,
                                                Types.NUMERIC);

                call.execute(valores);
        }

        /*
         * VALIDAR DATOS DEL VEHICULO
         *
         * DESCRIPCION:
         * VERIFICA LOS IDENTIFICADORES
         * ANTES DE EJECUTAR LOS
         * PROCEDIMIENTOS ALMACENADOS.
         */

        private static void validarVehiculo(
                        Vehiculo vehiculo) {

                if (vehiculo == null) {

                        throw new IllegalArgumentException(
                                        "Debe indicar los datos del vehículo.");
                }

                String placa = normalizarPlaca(
                                vehiculo.getPlaca());

                String chasis = vehiculo.getCodigoChasis();

                /*
                 * CONSERVAR LA POSIBILIDAD
                 * DE IDENTIFICAR UN VEHICULO
                 * MEDIANTE SU CHASIS.
                 */

                if (placa == null
                                && (chasis == null
                                                || chasis.isBlank())) {

                        throw new IllegalArgumentException(
                                        "Debe indicar la placa "
                                                        + "o el código de chasis.");
                }

                if (placa != null
                                && placa.length() > 10) {

                        throw new IllegalArgumentException(
                                        "La placa admite un máximo "
                                                        + "de 10 caracteres.");
                }

                validarIdentificador(
                                vehiculo.getIdMarca(),
                                "marca");

                validarIdentificador(
                                vehiculo.getIdModelo(),
                                "modelo");

                validarIdentificador(
                                vehiculo.getIdAnio(),
                                "año");

                validarIdentificador(
                                vehiculo.getIdEstado(),
                                "estado");

                /*
                 * EL PROPIETARIO ES OPCIONAL
                 * PARA LOS VEHICULOS REPORTADOS
                 * DESDE EL PORTAL DEL CLIENTE.
                 */

                if (vehiculo.getIdUsuario() != null) {

                        validarIdentificador(
                                        vehiculo.getIdUsuario(),
                                        "propietario");
                }
        }

        /*
         * VALIDAR IDENTIFICADOR
         */

        private static void validarIdentificador(
                        Long id,
                        String campo) {

                if (id == null || id <= 0) {

                        throw new IllegalArgumentException(
                                        "Debe indicar un valor válido para "
                                                        + campo
                                                        + ".");
                }
        }

        /*
         * NORMALIZAR PLACA
         *
         * DESCRIPCION:
         * UTILIZA LA MISMA NORMALIZACION
         * DEL RESTO DEL PROYECTO.
         */

        private static String normalizarPlaca(
                        String placa) {

                if (placa == null
                                || placa.isBlank()) {

                        return null;
                }

                String normalizada = VehiculoIncidenteForm
                                .normalizarPlaca(placa);

                if (normalizada == null
                                || normalizada.isBlank()) {

                        return null;
                }

                return normalizada;
        }
}