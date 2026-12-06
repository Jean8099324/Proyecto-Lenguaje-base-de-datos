package com.rescatevial.repository;

import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Rol;
import java.sql.Timestamp;
import java.time.Instant;
import java.sql.Types;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.LinkedHashSet;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;

/** Operaciones de usuarios mediante procedimientos almacenados de Oracle. */
@Repository
public class UsuarioRepository {
    private final JdbcTemplate jdbc;
    private final TipoUsuarioRepository tipoUsuarioRepository;
    private final SimpleJdbcCall insertarUsuario;
    private final SimpleJdbcCall actualizarUsuario;
    private final SimpleJdbcCall obtenerUsuariosPaginados;
    private final SimpleJdbcCall obtenerClientesPaginados;

    public UsuarioRepository(JdbcTemplate jdbc, TipoUsuarioRepository tipoUsuarioRepository) {
        this.jdbc = jdbc;
        this.tipoUsuarioRepository = tipoUsuarioRepository;
        this.insertarUsuario = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_INSERTAR_USUARIOS_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_NOMBRE", Types.VARCHAR),
                        new SqlParameter("P_PRIMER_APELLIDO", Types.VARCHAR),
                        new SqlParameter("P_SEGUNDO_APELLIDO", Types.VARCHAR),
                        new SqlParameter("P_FECHA_NACIMIENTO", Types.DATE),
                        new SqlParameter("P_USERNAME", Types.VARCHAR),
                        new SqlParameter("P_PASSWORD", Types.VARCHAR),
                        new SqlParameter("P_TIPO_USUARIO", Types.NUMERIC),
                        new SqlParameter("P_ESTADO", Types.NUMERIC));
        this.obtenerUsuariosPaginados = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIOS_PAGINADOS_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_NUMERO_PAGINA", Types.NUMERIC),
                        new SqlParameter("P_TAMANIO_PAGINA", Types.NUMERIC),
                        new SqlOutParameter("P_TOTAL_USUARIOS", Types.NUMERIC),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                (rs, row) -> mapUsuarioPaginado(rs)));
        this.obtenerClientesPaginados = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_CLIENTES_PAGINADOS_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_NUMERO_PAGINA", Types.NUMERIC),
                        new SqlParameter("P_TAMANIO_PAGINA", Types.NUMERIC),
                        new SqlOutParameter("P_TOTAL_CLIENTES", Types.NUMERIC),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                (rs, row) -> mapUsuarioPaginado(rs)));
        this.actualizarUsuario = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_ACTUALIZAR_USUARIO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                        new SqlParameter("P_NOMBRE", Types.VARCHAR),
                        new SqlParameter("P_PRIMER_APELLIDO", Types.VARCHAR),
                        new SqlParameter("P_SEGUNDO_APELLIDO", Types.VARCHAR),
                        new SqlParameter("P_FECHA_NACIMIENTO", Types.DATE),
                        new SqlParameter("P_USERNAME", Types.VARCHAR),
                        new SqlParameter("P_PASSWORD", Types.VARCHAR),
                        new SqlParameter("P_TIPO_USUARIO", Types.NUMERIC),
                        new SqlParameter("P_ESTADO", Types.NUMERIC));
    }

    public Optional<Usuario> findByUsernameAndActivoTrue(String username) {
        // El procedimiento devuelve los datos necesarios para construir los atributos
        // de sesión al autenticar.
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIO_POR_USERNAME_ESTADO_ACTIVO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_USERNAME", Types.VARCHAR),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR, (rs, row) -> {
                            Usuario usuario = new Usuario();
                            usuario.setId(rs.getLong("ID_USUARIO"));
                            usuario.setNombre(rs.getString("NOMBRE"));
                            usuario.setPrimerApellido(rs.getString("PRIMER_APELLIDO"));
                            usuario.setSegundoApellido(rs.getString("SEGUNDO_APELLIDO"));
                            usuario.setUsername(rs.getString("USERNAME"));
                            usuario.setPassword(rs.getString("PASSWORD"));
                            usuario.setTipoUsuario(rs.getLong("ID_TIPO_USUARIO"));
                            usuario.setTipoUsuarioNombre(rs.getString("NOMBRE_TIPO_USUARIO"));
                            return usuario;
                        }));
        List<Usuario> resultado = cursor(call.execute(new MapSqlParameterSource("P_USERNAME", username)));
        Optional<Usuario> usuarioEncontrado = resultado.stream().findFirst();
        usuarioEncontrado.ifPresent(this::cargarRoles);
        return usuarioEncontrado;
    }

    public Optional<Usuario> findByUsername(String username) {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIO_POR_USERNAME_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_USERNAME", Types.VARCHAR),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                (rs, row) -> mapUsuario(rs)));
        List<Usuario> resultado = cursor(call.execute(new MapSqlParameterSource("P_USERNAME", username)));
        Optional<Usuario> usuarioEncontrado = resultado.stream().findFirst();
        usuarioEncontrado.ifPresent(this::cargarRoles);
        return usuarioEncontrado;
    }

    public boolean esPerfilCliente(Long tipoUsuario) {
        return tipoUsuarioRepository.findAllActivos().stream()
                .anyMatch(tipo -> java.util.Objects.equals(tipo.getId(), tipoUsuario)
                        && "CLIENTE".equalsIgnoreCase(tipo.getNombreTipoUsuario().trim()));
    }

    public boolean existsByUsername(String username) {
        return findByUsername(username).isPresent();
    }

    public Optional<Usuario> findById(Long id) {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIO_POR_ID_USUARIO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                (rs, row) -> mapUsuario(rs)));
        List<Usuario> resultado = cursor(call.execute(new MapSqlParameterSource("P_ID_USUARIO", id)));
        Optional<Usuario> usuarioEncontrado = resultado.stream().findFirst();
        usuarioEncontrado.ifPresent(this::cargarRoles);
        return usuarioEncontrado;
    }

    public boolean existsById(Long id) {
        return findById(id).isPresent();
    }

    public List<Usuario> findByActivoTrue() {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIOS_ACTIVOS_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                        (rs, row) -> mapUsuario(rs)));
        return cursor(call.execute(new MapSqlParameterSource()));
    }

    public List<Usuario> findActivosPorTipo(Long tipoUsuarioId) {
        if (tipoUsuarioId == null || tipoUsuarioId <= 0) {
            throw new IllegalArgumentException("El tipo de usuario debe ser válido.");
        }

        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIOS_POR_TIPO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_ID_TIPO_USUARIO", Types.NUMERIC),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR, (rs, row) -> {
                            Usuario usuario = new Usuario();
                            usuario.setId(rs.getLong("ID_TECNICO"));
                            usuario.setNombre(rs.getString("NOMBRE"));
                            usuario.setPrimerApellido(rs.getString("PRIMER_APELLIDO"));
                            usuario.setSegundoApellido(rs.getString("SEGUNDO_APELLIDO"));
                            usuario.setTipoUsuario(tipoUsuarioId);
                            usuario.setEstado(1L);
                            return usuario;
                        }));
        return cursor(call.execute(
                new MapSqlParameterSource("P_ID_TIPO_USUARIO", tipoUsuarioId)));
    }

    public List<Usuario> findAll() {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIOS_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                        (rs, row) -> mapUsuario(rs)));
        return cursor(call.execute(new MapSqlParameterSource()));
    }

    public PaginaUsuarios findAllPaginado(int numeroPagina, int tamanioPagina) {
        Map<String, Object> salida = obtenerUsuariosPaginados.execute(new MapSqlParameterSource()
                .addValue("P_NUMERO_PAGINA", numeroPagina)
                .addValue("P_TAMANIO_PAGINA", tamanioPagina));
        Number total = (Number) salida.get("P_TOTAL_USUARIOS");
        return new PaginaUsuarios(cursor(salida), total == null ? 0L : total.longValue());
    }

    public PaginaUsuarios findClientesPaginado(int numeroPagina, int tamanioPagina) {
        Map<String, Object> salida = obtenerClientesPaginados.execute(new MapSqlParameterSource()
                .addValue("P_NUMERO_PAGINA", numeroPagina)
                .addValue("P_TAMANIO_PAGINA", tamanioPagina));
        Number total = (Number) salida.get("P_TOTAL_CLIENTES");
        return new PaginaUsuarios(cursor(salida), total == null ? 0L : total.longValue());
    }

    public record PaginaUsuarios(List<Usuario> usuarios, long total) {
    }

    public List<String> findAllUsernames() {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_USUARIOS_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                        (rs, row) -> rs.getString("USERNAME")));
        return cursor(call.execute(new MapSqlParameterSource()));
    }

    public List<Rol> findRolesByUserId(Long userId) {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_ROLES_ACTIVOS_POR_ID_USUARIO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                        new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                                (rs, row) -> {
                                    Rol rol = new Rol();
                                    rol.setId(rs.getLong("ID_ROL"));
                                    rol.setNombre(rs.getString("NOMBRE_ROL"));
                                    return rol;
                                }));
        return cursor(call.execute(new MapSqlParameterSource("P_ID_USUARIO", userId)));
    }

    public List<Rol> findAllRoles() {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_ROLES_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlOutParameter("P_RESULTADO", Types.REF_CURSOR,
                        (rs, row) -> mapRol(rs)));
        return cursor(call.execute(new MapSqlParameterSource()));
    }

    public Optional<Long> findRoleIdByName(String nombreRol) {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_OBTENER_ID_ROL_POR_NOMBRE_ROL_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_NOMBRE_ROL", Types.VARCHAR),
                        new SqlOutParameter("P_ID_ROL", Types.NUMERIC));
        Object resultado = call.execute(new MapSqlParameterSource("P_NOMBRE_ROL", nombreRol)).get("P_ID_ROL");
        return resultado == null ? Optional.empty() : Optional.of(((Number) resultado).longValue());
    }

    public void assignRoleToUser(Long userId, Long roleId) {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_ASIGNAR_ROL_A_USUARIO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                        new SqlParameter("P_ID_ROL", Types.NUMERIC));
        call.execute(new MapSqlParameterSource()
                .addValue("P_ID_USUARIO", userId)
                .addValue("P_ID_ROL", roleId));
    }

    public void removeRoleFromUser(Long userId, Long roleId) {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_ELIMINAR_ROL_DE_USUARIO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(
                        new SqlParameter("P_ID_USUARIO", Types.NUMERIC),
                        new SqlParameter("P_ID_ROL", Types.NUMERIC));
        call.execute(new MapSqlParameterSource()
                .addValue("P_ID_USUARIO", userId)
                .addValue("P_ID_ROL", roleId));
    }

    public void deleteById(Long userId) {
        var call = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withProcedureName("FIDE_ELIMINAR_USUARIO_SP")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlParameter("P_ID_USUARIO", Types.NUMERIC));
        call.execute(new MapSqlParameterSource("P_ID_USUARIO", userId));
    }

    private void cargarRoles(Usuario usuario) {
        usuario.setRoles(new LinkedHashSet<>(findRolesByUserId(usuario.getId())));
    }

    public void insertUsingProcedure(Usuario usuario, String passwordHash) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("P_NOMBRE", emptyToNull(usuario.getNombre()))
                .addValue("P_PRIMER_APELLIDO", emptyToNull(usuario.getPrimerApellido()))
                .addValue("P_SEGUNDO_APELLIDO", emptyToNull(usuario.getSegundoApellido()))
                .addValue("P_FECHA_NACIMIENTO", toTimestamp(usuario.getFechaNacimiento()), Types.DATE)
                .addValue("P_USERNAME", usuario.getUsername().trim())
                .addValue("P_PASSWORD", passwordHash)
                .addValue("P_TIPO_USUARIO", usuario.getTipoUsuario())
                .addValue("P_ESTADO", usuario.getEstado());
        insertarUsuario.execute(params);
    }

    public void updateUsingProcedure(Usuario usuario, String passwordHash) {
        MapSqlParameterSource params = new MapSqlParameterSource()
                .addValue("P_ID_USUARIO", usuario.getId())
                .addValue("P_NOMBRE", usuario.getNombre().trim())
                .addValue("P_PRIMER_APELLIDO", usuario.getPrimerApellido().trim())
                .addValue("P_SEGUNDO_APELLIDO", emptyToNull(usuario.getSegundoApellido()))
                .addValue("P_FECHA_NACIMIENTO", toTimestamp(usuario.getFechaNacimiento()), Types.DATE)
                .addValue("P_USERNAME", usuario.getUsername().trim())
                .addValue("P_PASSWORD", passwordHash)
                .addValue("P_TIPO_USUARIO", usuario.getTipoUsuario())
                .addValue("P_ESTADO", usuario.getEstado());
        actualizarUsuario.execute(params);
    }

    private static Rol mapRol(java.sql.ResultSet rs) throws java.sql.SQLException {
        Rol rol = new Rol();
        rol.setId(rs.getLong("ID_ROL"));
        rol.setNombre(rs.getString("NOMBRE_ROL"));
        var metadata = rs.getMetaData();
        for (int index = 1; index <= metadata.getColumnCount(); index++) {
            if ("ID_ESTADO".equalsIgnoreCase(metadata.getColumnLabel(index))) {
                rol.setEstado(rs.getLong(index));
                break;
            }
        }
        return rol;
    }

    private static LocalDate toLocalDate(java.sql.Date value) {
        return value == null ? null : value.toLocalDate();
    }

    private static Instant toInstant(java.sql.ResultSet rs, String column) throws java.sql.SQLException {
        try {
            Timestamp value = rs.getTimestamp(column);
            return value == null ? null : value.toInstant();
        } catch (java.sql.SQLException ex) {
            if ("S0022".equals(ex.getSQLState()) || ex.getErrorCode() == 17006)
                return null;
            throw ex;
        }
    }

    private static Timestamp toTimestamp(LocalDate value) {
        return value == null ? null : Timestamp.valueOf(value.atStartOfDay());
    }

    private static Usuario mapUsuario(java.sql.ResultSet rs) throws java.sql.SQLException {
        Usuario usuario = new Usuario();
        usuario.setId(rs.getLong("ID_USUARIO"));
        usuario.setNombre(rs.getString("NOMBRE"));
        usuario.setPrimerApellido(rs.getString("PRIMER_APELLIDO"));
        usuario.setSegundoApellido(rs.getString("SEGUNDO_APELLIDO"));
        usuario.setFechaNacimiento(toLocalDate(rs.getDate("FECHA_NACIMIENTO")));
        usuario.setUsername(rs.getString("USERNAME"));
        usuario.setPassword(rs.getString("PASSWORD"));
        usuario.setFechaCreacion(toInstant(rs, "FECHA_CREACION"));
        usuario.setFechaModificacion(toInstant(rs, "FECHA_MODIFICACION"));
        usuario.setFechaEliminacion(toInstant(rs, "FECHA_ELIMINACION"));
        usuario.setTipoUsuario(rs.getLong("ID_TIPO_USUARIO"));
        usuario.setTipoUsuarioNombre(rs.getString("NOMBRE_TIPO_USUARIO"));
        usuario.setEstado(rs.getLong("ID_ESTADO"));
        usuario.setEstadoNombre(rs.getString("NOMBRE_ESTADO"));
        return usuario;
    }

    /**
     * Mapea las columnas del cursor paginado, que intencionalmente no incluye
     * PASSWORD.
     */
    private static Usuario mapUsuarioPaginado(java.sql.ResultSet rs) throws java.sql.SQLException {
        Usuario usuario = new Usuario();
        usuario.setId(rs.getLong("ID_USUARIO"));
        usuario.setNombre(rs.getString("NOMBRE"));
        usuario.setPrimerApellido(rs.getString("PRIMER_APELLIDO"));
        usuario.setSegundoApellido(rs.getString("SEGUNDO_APELLIDO"));
        usuario.setFechaNacimiento(toLocalDate(rs.getDate("FECHA_NACIMIENTO")));
        usuario.setUsername(rs.getString("USERNAME"));
        usuario.setFechaCreacion(toInstant(rs, "FECHA_CREACION"));
        usuario.setFechaModificacion(toInstant(rs, "FECHA_MODIFICACION"));
        usuario.setTipoUsuario(rs.getLong("ID_TIPO_USUARIO"));
        usuario.setTipoUsuarioNombre(rs.getString("NOMBRE_TIPO_USUARIO"));
        usuario.setEstado(rs.getLong("ID_ESTADO"));
        usuario.setEstadoNombre(rs.getString("NOMBRE_ESTADO"));
        return usuario;
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    @SuppressWarnings("unchecked")
    private static <T> List<T> cursor(Map<String, Object> output) {
        return (List<T>) output.get("P_RESULTADO");
    }
}
