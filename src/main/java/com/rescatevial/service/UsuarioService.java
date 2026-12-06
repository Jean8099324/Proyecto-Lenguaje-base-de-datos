package com.rescatevial.service;

import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Rol;
import com.rescatevial.domain.RegistroCliente;
import com.rescatevial.domain.RegistroClientePendiente;
import com.rescatevial.repository.UsuarioRepository;
import com.rescatevial.repository.DatoContactoRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UsuarioService {
    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final DatoContactoRepository datoContactoRepository;
    private final EstadoService estadoService;
    private final TipoUsuarioService tipoUsuarioService;

    public UsuarioService(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                          DatoContactoRepository datoContactoRepository, EstadoService estadoService,
                          TipoUsuarioService tipoUsuarioService) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.datoContactoRepository = datoContactoRepository;
        this.estadoService = estadoService;
        this.tipoUsuarioService = tipoUsuarioService;
    }

    @Transactional(readOnly = true)
    public List<Usuario> getUsuarios(boolean activo) {
        if (activo) {
            return usuarioRepository.findByActivoTrue();
        }
        return usuarioRepository.findAll();
    }

    @Transactional(readOnly = true)
    public List<Usuario> tecnicosActivos() {
        Long tipoTecnicoId = tipoUsuarioService.listarActivos().stream()
                // Acepta "TECNICO_VIAL" y el nombre anterior "TECNICO VIAL" mientras se renombra en Oracle.
                .filter(tipo -> tipo.getNombreTipoUsuario() != null
                        && "TECNICO_VIAL".equalsIgnoreCase(tipo.getNombreTipoUsuario().trim().replace(' ', '_')))
                .map(tipo -> tipo.getId())
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "No existe un tipo de usuario TECNICO_VIAL activo."));
        return usuarioRepository.findActivosPorTipo(tipoTecnicoId);
    }

    /*
     * Operadores de grúa: usuarios activos de tipo OPERADOR_DE_GRUA, igual que los inspectores (TECNICO_VIAL).
     * El rol OPERADOR_DE_GRUA solo da acceso al portal de grúa. Sin ese tipo en el catálogo no hay operadores.
     */
    @Transactional(readOnly = true)
    public List<Usuario> operadoresGruaActivos() {
        return tipoUsuarioService.listarActivos().stream()
                .filter(tipo -> tipo.getNombreTipoUsuario() != null
                        && "OPERADOR_DE_GRUA".equalsIgnoreCase(tipo.getNombreTipoUsuario().trim()))
                .map(tipo -> tipo.getId())
                .distinct()
                .flatMap(id -> usuarioRepository.findActivosPorTipo(id).stream())
                .toList();
    }

    @Transactional(readOnly = true)
    public UsuarioRepository.PaginaUsuarios getUsuariosPaginados(int numeroPagina, int tamanioPagina) {
        if (numeroPagina < 1 || tamanioPagina < 1) {
            throw new IllegalArgumentException("La página y su tamaño deben ser mayores que cero.");
        }
        return usuarioRepository.findAllPaginado(numeroPagina, tamanioPagina);
    }

    @Transactional(readOnly = true)
    public UsuarioRepository.PaginaUsuarios getClientesPaginados(int numeroPagina, int tamanioPagina) {
        if (numeroPagina < 1 || tamanioPagina < 1) {
            throw new IllegalArgumentException("La página y su tamaño deben ser mayores que cero.");
        }
        return usuarioRepository.findClientesPaginado(numeroPagina, tamanioPagina);
    }

    @Transactional(readOnly = true)
    public List<String> getUsernames() {
        return usuarioRepository.findAllUsernames();
    }

    @Transactional(readOnly = true)
    public Optional<Usuario> getUsuarioPorId(Long id) {
        return usuarioRepository.findById(id);
    }

    @Transactional(readOnly = true)
    public Optional<Usuario> getUsuarioPorUsername(String username) {
        return usuarioRepository.findByUsername(username);
    }

    @Transactional(readOnly = true)
    public Optional<Usuario> getUsuarioActivoParaOAuth(String username) {
        return usuarioRepository.findByUsernameAndActivoTrue(username);
    }

    @Transactional(readOnly = true)
    public boolean tieneCorreoVerificadoOAuth(Long idUsuario) {
        return datoContactoRepository.correos().stream()
                .anyMatch(dato -> java.util.Objects.equals(idUsuario, dato.getIdUsuario()));
    }

    @Transactional
    public Usuario registrarClienteOAuth(String usernameGithub, String nombre, String primerApellido,
                                         String segundoApellido, String correo) {
        String username = usernameGithub == null ? "" : usernameGithub.trim();
        if (!username.matches("[A-Za-z0-9._-]{1,100}")) {
            throw new IllegalArgumentException("El usuario de GitHub no se puede usar como nombre de usuario.");
        }
        var contactos = datoContactoRepository.correos();
        var usuarioExistente = usuarioRepository.findByUsernameAndActivoTrue(username)
                .filter(user -> "CLIENTE".equalsIgnoreCase(user.getTipoUsuarioNombre()));
        if (usuarioRepository.existsByUsername(username)) {
            Usuario existente = usuarioExistente
                    .filter(user -> user.getPassword() == null || user.getPassword().isBlank())
                    .orElseThrow(() -> new IllegalArgumentException("Ese perfil de GitHub ya está registrado."));
            if (correo == null || correo.isBlank()) {
                throw new IllegalArgumentException("Debes verificar un correo para completar el perfil.");
            }
            String email = correo.trim();
            boolean emailUsadoPorOtro = contactos.stream()
                    .anyMatch(dato -> email.equalsIgnoreCase(dato.getValor())
                            && !java.util.Objects.equals(existente.getId(), dato.getIdUsuario()));
            if (emailUsadoPorOtro) throw new IllegalArgumentException("Ese correo ya está asociado a otra cuenta.");
            boolean emailYaAsociado = contactos.stream()
                    .anyMatch(dato -> email.equalsIgnoreCase(dato.getValor())
                            && java.util.Objects.equals(existente.getId(), dato.getIdUsuario()));
            if (!emailYaAsociado) {
                var datoCorreo = new com.rescatevial.domain.DatoContacto();
                datoCorreo.setIdUsuario(existente.getId());
                datoCorreo.setValor(email);
                datoCorreo.setIdEstado(estadoActivo());
                datoContactoRepository.insertarCorreo(datoCorreo);
            }
            return usuarioRepository.findByUsername(username).orElse(existente);
        }
        if (correo != null && !correo.isBlank() && contactos.stream()
                .anyMatch(dato -> correo.trim().equalsIgnoreCase(dato.getValor()))) {
            throw new IllegalArgumentException("Ese correo ya está asociado a otra cuenta.");
        }

        Usuario usuario = new Usuario();
        usuario.setNombre(emptyToNull(nombre));
        usuario.setPrimerApellido(emptyToNull(primerApellido));
        usuario.setSegundoApellido(emptyToNull(segundoApellido));
        usuario.setUsername(username);
        usuario.setCorreo(emptyToNull(correo));
        usuario.setPassword(null); // La autenticación de esta cuenta la controla GitHub.
        usuario.setTipoUsuario(tipoUsuarioCliente());
        usuario.setEstado(estadoActivo());
        usuarioRepository.insertUsingProcedure(usuario, null);

        Usuario creado = usuarioRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("No se pudo recuperar el cliente registrado."));
        if (correo != null && !correo.isBlank()) {
            var datoCorreo = new com.rescatevial.domain.DatoContacto();
            datoCorreo.setIdUsuario(creado.getId());
            datoCorreo.setValor(correo.trim());
            datoCorreo.setIdEstado(estadoActivo());
            datoContactoRepository.insertarCorreo(datoCorreo);
        }
        Long rolCliente = usuarioRepository.findRoleIdByName("CLIENT")
                .orElseThrow(() -> new IllegalStateException("No existe el rol CLIENT en Oracle."));
        usuarioRepository.assignRoleToUser(creado.getId(), rolCliente);
        return usuarioRepository.findByUsername(username)
                .orElseThrow(() -> new IllegalStateException("No se pudo finalizar el registro del cliente."));
    }

    /**
     * Valida el formulario público antes de enviar el código de verificación y devuelve los
     * datos listos para guardarse en la sesión, con la contraseña ya cifrada.
     */
    @Transactional(readOnly = true)
    public RegistroClientePendiente prepararRegistroPublico(RegistroCliente registro) {
        if (!java.util.Objects.equals(registro.getPassword(), registro.getConfirmacion())) {
            throw new IllegalArgumentException("Las contraseñas no coinciden.");
        }
        if (registro.getPassword() == null || registro.getPassword().getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("La contraseña no puede superar 72 bytes.");
        }
        String username = registro.getUsername().trim();
        String correo = registro.getCorreo().trim();
        validarDisponibilidadRegistro(username, correo);
        return new RegistroClientePendiente(registro.getNombre().trim(), registro.getPrimerApellido().trim(),
                emptyToNull(registro.getSegundoApellido()), username, correo,
                passwordEncoder.encode(registro.getPassword()));
    }

    /** Crea la cuenta del cliente una vez que su correo quedó verificado. */
    @Transactional
    public void registrarClientePublico(RegistroClientePendiente registro) {
        // Se valida de nuevo: otra persona pudo tomar el usuario o el correo mientras llegaba el código.
        validarDisponibilidadRegistro(registro.username(), registro.correo());
        Usuario usuario = new Usuario();
        usuario.setNombre(registro.nombre());
        usuario.setPrimerApellido(registro.primerApellido());
        usuario.setSegundoApellido(registro.segundoApellido());
        usuario.setUsername(registro.username());
        usuario.setCorreo(registro.correo());
        usuario.setTipoUsuario(tipoUsuarioCliente());
        usuario.setEstado(estadoActivo());
        usuario.setRolesNombresSeleccionados(java.util.Set.of("CLIENT"));
        validarUsuarioReservado(usuario);
        insertarUsuarioNuevo(usuario, registro.passwordHash(), true);
    }

    private void validarDisponibilidadRegistro(String username, String correo) {
        if (esUsuarioGithub(username)) {
            throw new IllegalArgumentException("Los usuarios que empiezan con \"" + PREFIJO_GITHUB
                    + "\" están reservados para las cuentas de GitHub.");
        }
        if (usuarioRepository.existsByUsername(username)) {
            throw new IllegalArgumentException("Ese usuario ya está registrado.");
        }
        boolean correoEnUso = datoContactoRepository.correos().stream()
                .anyMatch(dato -> correo.equalsIgnoreCase(dato.getValor()));
        if (correoEnUso) {
            throw new IllegalArgumentException("Ese correo ya está registrado.");
        }
    }

    /** Prefijo reservado: solo el registro con GitHub crea usuarios "github-<id de GitHub>". */
    public static final String PREFIJO_GITHUB = "github-";

    public static boolean esUsuarioGithub(String username) {
        return username != null && username.trim().toLowerCase(java.util.Locale.ROOT).startsWith(PREFIJO_GITHUB);
    }

    @Transactional
    public void save(Usuario usuario) {
        validarUsuarioReservado(usuario);
        boolean cliente = usuarioRepository.esPerfilCliente(usuario.getTipoUsuario());
        if (cliente) usuario.setRolesNombresSeleccionados(java.util.Set.of("CLIENT"));
        if (usuario.getId() == null) {// Si el usuario es nuevo
            if (usuario.getPassword() == null || usuario.getPassword().isBlank()) {
                throw new IllegalArgumentException("La contraseña es obligatoria para un usuario nuevo.");
            }
            insertarUsuarioNuevo(usuario, passwordEncoder.encode(usuario.getPassword()), cliente);
            return;
        }

        Usuario usuarioExistente = usuarioRepository.findById(usuario.getId())
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado con ID: " + usuario.getId()));
        if (usuario.getPassword() == null || usuario.getPassword().isBlank()) {
            // Un campo vacío significa conservar el hash actual.
            usuario.setPassword(usuarioExistente.getPassword());
        } else {
            // Solo se reemplaza el hash cuando se ingresó una contraseña nueva.
            usuario.setPassword(passwordEncoder.encode(usuario.getPassword()));
        }
        usuario.setRoles(usuarioExistente.getRoles());
        usuarioRepository.updateUsingProcedure(usuario, usuario.getPassword());
        actualizarRoles(usuarioExistente, rolesSeleccionados(usuario.getRolesNombresSeleccionados()));
    }

    private void insertarUsuarioNuevo(Usuario usuario, String passwordHash, boolean cliente) {
        // Oracle genera el ID; la aplicación solo envía la contraseña cifrada al procedimiento.
        usuarioRepository.insertUsingProcedure(usuario, passwordHash);
        Usuario creado = usuarioRepository.findByUsername(usuario.getUsername())
                .orElseThrow(() -> new IllegalStateException("No se pudo recuperar el usuario creado."));
        if (usuario.getCorreo() != null && !usuario.getCorreo().isBlank()) {
            var correo = new com.rescatevial.domain.DatoContacto();
            correo.setIdUsuario(creado.getId());
            correo.setValor(usuario.getCorreo().trim());
            correo.setIdEstado(estadoActivo());
            datoContactoRepository.insertarCorreo(correo);
        }
        // Los clientes reciben exclusivamente CLIENT, según su perfil.
        if (cliente) {
            actualizarRoles(creado, java.util.Set.of("CLIENT"));
            return;
        }
        var rolesSeleccionados = rolesSeleccionados(usuario.getRolesNombresSeleccionados());
        if (rolesSeleccionados.isEmpty()) rolesSeleccionados = java.util.Set.of("GUEST");
        for (String rol : rolesSeleccionados) {
            asignarRolPorUsername(usuario.getUsername(), rol);
        }
    }

    /**
     * Impide crear a mano un usuario "github-..." (podría suplantar una cuenta de GitHub)
     * y cambiar el usuario de una cuenta de GitHub (dejaría de reconocerse al iniciar sesión).
     */
    private void validarUsuarioReservado(Usuario usuario) {
        String nuevo = usuario.getUsername() == null ? "" : usuario.getUsername().trim();
        if (usuario.getId() == null) {
            if (esUsuarioGithub(nuevo))
                throw new IllegalArgumentException("Los usuarios que empiezan con \"" + PREFIJO_GITHUB
                        + "\" están reservados para las cuentas de GitHub.");
            return;
        }
        String anterior = usuarioRepository.findById(usuario.getId()).map(registrado -> registrado.getUsername()).orElse("");
        if (anterior.equalsIgnoreCase(nuevo)) return;
        if (esUsuarioGithub(anterior))
            throw new IllegalArgumentException("No se puede cambiar el usuario de una cuenta de GitHub.");
        if (esUsuarioGithub(nuevo))
            throw new IllegalArgumentException("Los usuarios que empiezan con \"" + PREFIJO_GITHUB
                    + "\" están reservados para las cuentas de GitHub.");
    }

    /**
     * Permite que una cuenta creada con GitHub agregue una contraseña para entrar también con
     * usuario y contraseña. No pide la contraseña actual porque no existe y la persona ya se
     * identificó con GitHub.
     */
    @Transactional
    public void crearPasswordGithub(String username, String nueva, String confirmacion) {
        Usuario usuario = getUsuarioPorUsername(username).orElseThrow();
        if (!esUsuarioGithub(usuario.getUsername()))
            throw new IllegalArgumentException("Solo las cuentas de GitHub pueden crear una contraseña desde aquí.");
        if (usuario.getPassword() != null && !usuario.getPassword().isBlank())
            throw new IllegalArgumentException("Tu cuenta ya tiene contraseña. Usa la opción para cambiarla.");
        if (nueva == null || nueva.length() < 8 || nueva.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new IllegalArgumentException("La contraseña debe tener al menos 8 caracteres y un máximo de 72 bytes.");
        if (!nueva.equals(confirmacion)) throw new IllegalArgumentException("Las contraseñas no coinciden.");
        usuarioRepository.updateUsingProcedure(usuario, passwordEncoder.encode(nueva));
        // El paquete oculta los errores de escritura: se confirma que Oracle guardó el cambio.
        Usuario actualizado = getUsuarioPorUsername(username).orElseThrow();
        if (!passwordEncoder.matches(nueva, actualizado.getPassword()))
            throw new IllegalStateException("Oracle no confirmó la creación de la contraseña.");
    }

    @Transactional
    public void actualizarNombreDesdeIncidente(Long id, String nombre, String primerApellido, String segundoApellido) {
        Usuario existente = usuarioRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("No se encontro el cliente asociado al vehiculo."));
        existente.setNombre(nombre == null ? "" : nombre.trim());
        existente.setPrimerApellido(primerApellido == null ? "" : primerApellido.trim());
        existente.setSegundoApellido(segundoApellido == null || segundoApellido.isBlank() ? null : segundoApellido.trim());
        usuarioRepository.updateUsingProcedure(existente, existente.getPassword());
    }

    @Transactional
    public void cambiarPasswordPropia(String username, String actual, String nueva, String confirmacion) {
        Usuario usuario = getUsuarioPorUsername(username).orElseThrow();
        if (actual == null || !passwordEncoder.matches(actual, usuario.getPassword()))
            throw new IllegalArgumentException("La contraseña actual no es correcta.");
        if (nueva == null || nueva.length() < 8 || nueva.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72)
            throw new IllegalArgumentException("La nueva contraseña debe tener al menos 8 caracteres y un máximo de 72 bytes.");
        if (!nueva.equals(confirmacion)) throw new IllegalArgumentException("Las contraseñas no coinciden.");
        usuarioRepository.updateUsingProcedure(usuario, passwordEncoder.encode(nueva));
        Usuario actualizado = getUsuarioPorUsername(username).orElseThrow();
        if (!passwordEncoder.matches(nueva, actualizado.getPassword()))
            throw new IllegalStateException("Oracle no confirmó el cambio de contraseña.");
    }

    private static java.util.Set<String> rolesSeleccionados(java.util.Set<String> nombres) {
        if (nombres == null) return java.util.Set.of();
        return nombres.stream().filter(nombre -> nombre != null).map(nombre -> nombre.trim())
                .filter(nombre -> !nombre.isBlank())
                .map(nombre -> nombre.toUpperCase(java.util.Locale.ROOT))
                .collect(java.util.stream.Collectors.toSet());
    }

    private Long tipoUsuarioCliente() {
        return tipoUsuarioService.listarActivos().stream()
                .filter(tipo -> "CLIENTE".equalsIgnoreCase(tipo.getNombreTipoUsuario()))
                .map(tipo -> tipo.getId()).findFirst()
                .orElseThrow(() -> new IllegalStateException("No existe un tipo de usuario CLIENTE activo."));
    }

    private Long estadoActivo() {
        return estadoService.listar().stream()
                .filter(estado -> "ACTIVO".equalsIgnoreCase(estado.getNombreEstado()))
                .map(estado -> estado.getId()).findFirst()
                .orElseThrow(() -> new IllegalStateException("No existe el estado ACTIVO en Oracle."));
    }

    private static String emptyToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private void actualizarRoles(Usuario usuario, java.util.Set<String> nombresSeleccionados) {
        var idsSeleccionados = nombresSeleccionados.stream()
                .map(nombre -> usuarioRepository.findRoleIdByName(nombre)
                        .orElseThrow(() -> new IllegalArgumentException("Rol no encontrado: " + nombre)))
                .collect(java.util.stream.Collectors.toSet());
        for (Rol rol : usuario.getRoles()) {
            if (!idsSeleccionados.contains(rol.getId())) {
                usuarioRepository.removeRoleFromUser(usuario.getId(), rol.getId());
            }
        }
        var idsActuales = usuario.getRoles().stream().map(rol -> rol.getId()).collect(java.util.stream.Collectors.toSet());
        for (Long idRol : idsSeleccionados) {
            if (!idsActuales.contains(idRol)) {
                usuarioRepository.assignRoleToUser(usuario.getId(), idRol);
            }
        }
    }

    @Transactional
    public Usuario asignarRolPorUsername(String username, String nombreRol) {
        Usuario usuario = getUsuarioPorUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado: " + username));
        if (usuarioRepository.esPerfilCliente(usuario.getTipoUsuario())) {
            if (!"CLIENT".equalsIgnoreCase(nombreRol.trim())) {
                throw new IllegalArgumentException("El perfil CLIENTE solo puede tener el rol CLIENT.");
            }
            actualizarRoles(usuario, java.util.Set.of("CLIENT"));
            return getUsuarioPorUsername(username).orElseThrow();
        }
        Long idRol = usuarioRepository.findRoleIdByName(nombreRol)
                .orElseThrow(() -> new IllegalArgumentException("Rol no encontrado: " + nombreRol));
        boolean yaAsignado = usuarioRepository.findRolesByUserId(usuario.getId()).stream()
                .anyMatch(rol -> rol.getId().equals(idRol));
        if (!yaAsignado) {
            usuarioRepository.assignRoleToUser(usuario.getId(), idRol);
        }
        return getUsuarioPorUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado: " + username));
    }

    @Transactional
    public void delete(Long idUsuario) {
        if (!usuarioRepository.existsById(idUsuario)) {
            throw new IllegalArgumentException("Usuario con ID " + idUsuario + " no existe.");
        }
        usuarioRepository.deleteById(idUsuario);
    }

    @Transactional(readOnly = true)
    public List<String> getRolesNombres() {
        return usuarioRepository.findAllRoles().stream().map(rol -> rol.getNombre()).toList();
    }

    @Transactional
    public Usuario eliminarRol(String username, Long idRol) {
        Usuario usuario = getUsuarioPorUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado: " + username));
        if (usuarioRepository.esPerfilCliente(usuario.getTipoUsuario())
                && usuarioRepository.findRoleIdByName("CLIENT").filter(idRol::equals).isPresent()) {
            throw new IllegalArgumentException("El perfil CLIENTE debe conservar el rol CLIENT.");
        }
        usuarioRepository.removeRoleFromUser(usuario.getId(), idRol);
        return getUsuarioPorUsername(username)
                .orElseThrow(() -> new IllegalArgumentException("Usuario no encontrado: " + username));
    }

}
