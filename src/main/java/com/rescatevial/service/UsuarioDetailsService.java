
package com.rescatevial.service;

import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import jakarta.servlet.http.HttpSession;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service("userDetailsService")
public class UsuarioDetailsService implements UserDetailsService {

    private final UsuarioRepository usuarioRepository;
    private final HttpSession session;
    private final JefeTallerService jefeTallerService;

    public UsuarioDetailsService(
            UsuarioRepository usuarioRepository,
            HttpSession session,
            JefeTallerService jefeTallerService) {

        this.usuarioRepository = usuarioRepository;
        this.session = session;
        this.jefeTallerService = jefeTallerService;
    }

    @Override
    public UserDetails loadUserByUsername(String username)
            throws UsernameNotFoundException {

        // CONSULTAR USUARIO ACTIVO
        Usuario usuario = usuarioRepository
                .findByUsernameAndActivoTrue(username)
                .orElseThrow(() -> new UsernameNotFoundException(
                        "Usuario no encontrado o inactivo."));

        // VALIDAR CONTRASENA REGISTRADA
        if (usuario.getPassword() == null
                || usuario.getPassword().isBlank()) {

            throw new UsernameNotFoundException(
                    "Este usuario no tiene acceso habilitado.");
        }

        // CONSULTAR ROLES EXISTENTES
        var roles = usuario.getRoles().stream()
                .map(rol -> new SimpleGrantedAuthority(
                        "ROLE_" + rol.getNombre()
                                .trim()
                                .toUpperCase(Locale.ROOT)))
                .collect(Collectors.toSet());

        // ELIMINAR PERMISOS DE JEFE QUE NO HAN SIDO VALIDADOS
        roles.remove(new SimpleGrantedAuthority(
                "ROLE_JEFE_TALLER"));

        // PROTEGER EL PERFIL DEL CLIENTE
        if ("CLIENTE".equalsIgnoreCase(
                usuario.getTipoUsuarioNombre() == null
                        ? ""
                        : usuario.getTipoUsuarioNombre().trim())) {

            roles = Set.of(
                    new SimpleGrantedAuthority("ROLE_CLIENT"));

        } else if (Long.valueOf(4L).equals(
                usuario.getTipoUsuario())) {

            // VALIDAR DESIGNACION ACTIVA COMO JEFE DE TALLER
            if (jefeTallerService.esJefeTaller(usuario.getId())) {

                roles.add(new SimpleGrantedAuthority(
                        "ROLE_JEFE_TALLER"));
            }
        }

        // OBTENER NOMBRE COMPLETO DEL USUARIO
        String nombreCompleto = Stream.of(
                usuario.getNombre(),
                usuario.getPrimerApellido(),
                usuario.getSegundoApellido())
                .filter(nombre -> nombre != null
                        && !nombre.isBlank())
                .collect(Collectors.joining(" "));

        // OBTENER INICIALES PARA EL AVATAR
        String iniciales = Stream.of(
                usuario.getNombre(),
                usuario.getPrimerApellido())
                .filter(nombre -> nombre != null
                        && !nombre.isBlank())
                .map(nombre -> nombre.substring(0, 1)
                        .toUpperCase(Locale.ROOT))
                .collect(Collectors.joining());

        // LIMPIAR DATOS ANTERIORES DE LA SESION
        session.removeAttribute("nombreUsuario");
        session.removeAttribute("usernameUsuario");
        session.removeAttribute("inicialesUsuario");

        // REGISTRAR DATOS DEL USUARIO EN LA SESION
        session.setAttribute("nombreUsuario", nombreCompleto);
        session.setAttribute("usernameUsuario", usuario.getUsername());
        session.setAttribute("inicialesUsuario", iniciales);

        // RETORNAR USUARIO AUTENTICADO Y SUS PERMISOS
        return new UsuarioPrincipal(
                usuario.getUsername(),
                usuario.getPassword(),
                roles,
                nombreCompleto);
    }
}
