package com.rescatevial.service;

import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.DatoContactoRepository;
import com.rescatevial.repository.UsuarioRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Base64;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordResetService {
    private static final long DURACION_SEGUNDOS = 30 * 60;
    private static final String HMAC_ALGORITHM = "HmacSHA256";

    private final UsuarioRepository usuarios;
    private final DatoContactoRepository contactos;
    private final CorreoService correoService;
    private final PasswordEncoder passwordEncoder;
    private final String signingKey;
    /** Máximo 3 correos de recuperación por dirección cada 15 minutos. */
    private final LimiteSolicitudes limite = new LimiteSolicitudes(3, java.time.Duration.ofMinutes(15));

    public PasswordResetService(UsuarioRepository usuarios, DatoContactoRepository contactos,
                                CorreoService correoService, PasswordEncoder passwordEncoder,
                                @Qualifier("applicationSecurityKey") String signingKey) {
        this.usuarios = usuarios;
        this.contactos = contactos;
        this.correoService = correoService;
        this.passwordEncoder = passwordEncoder;
        this.signingKey = signingKey;
    }

    public void solicitarRestablecimiento(String email, String baseUrl) {
        // Si se supera el límite no se envía nada; la respuesta al usuario es la misma.
        if (email == null || !limite.permitir(email.trim().toLowerCase(java.util.Locale.ROOT))) return;
        buscarUsuarioActivoPorCorreo(email).ifPresent(usuario -> {
            String token = crearToken(usuario);
            correoService.enviarEnlaceRestablecimiento(email.trim(),
                    baseUrl + "/restablecer-contrasena?token=" + token);
        });
    }

    public boolean tokenValido(String token) {
        return usuarioDeToken(token) != null;
    }

    @Transactional
    public void restablecerContrasena(String token, String nueva, String confirmacion) {
        Usuario usuario = usuarioDeToken(token);
        if (usuario == null) {
            throw new IllegalArgumentException("El enlace de restablecimiento venció o ya no es válido.");
        }
        validarContrasena(nueva, confirmacion);
        usuarios.updateUsingProcedure(usuario, passwordEncoder.encode(nueva));
    }

    private java.util.Optional<Usuario> buscarUsuarioActivoPorCorreo(String email) {
        if (email == null || email.isBlank()) return java.util.Optional.empty();
        String normalizado = email.trim();
        return contactos.correos().stream()
                .filter(correo -> correo.getValor() != null && correo.getValor().equalsIgnoreCase(normalizado))
                .map(correo -> usuarios.findById(correo.getIdUsuario()))
                .flatMap(opcional -> opcional.stream())
                .filter(usuario -> usuario.getUsername() != null && !usuario.getUsername().isBlank())
                .map(usuario -> usuarios.findByUsernameAndActivoTrue(usuario.getUsername()))
                .flatMap(opcional -> opcional.stream())
                .findFirst();
    }

    private String crearToken(Usuario usuario) {
        long vencimiento = Instant.now().getEpochSecond() + DURACION_SEGUNDOS;
        String username = Base64.getUrlEncoder().withoutPadding()
                .encodeToString(usuario.getUsername().getBytes(StandardCharsets.UTF_8));
        String firma = firmar(username + "." + vencimiento + "." + usuario.getPassword());
        return username + "." + vencimiento + "." + firma;
    }

    private Usuario usuarioDeToken(String token) {
        try {
            String[] partes = token == null ? new String[0] : token.split("\\.");
            if (partes.length != 3) return null;
            long vencimiento = Long.parseLong(partes[1]);
            if (Instant.now().getEpochSecond() > vencimiento) return null;
            String username = new String(Base64.getUrlDecoder().decode(partes[0]), StandardCharsets.UTF_8);
            Usuario usuario = usuarios.findByUsernameAndActivoTrue(username).orElse(null);
            if (usuario == null) return null;
            String firmaEsperada = firmar(partes[0] + "." + vencimiento + "." + usuario.getPassword());
            return MessageDigest.isEqual(firmaEsperada.getBytes(StandardCharsets.US_ASCII),
                    partes[2].getBytes(StandardCharsets.US_ASCII)) ? usuario : null;
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private String firmar(String value) {
        try {
            Mac mac = Mac.getInstance(HMAC_ALGORITHM);
            mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), HMAC_ALGORITHM));
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    mac.doFinal(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo firmar el enlace de restablecimiento.", exception);
        }
    }

    private static void validarContrasena(String nueva, String confirmacion) {
        if (nueva == null || nueva.length() < 8 || nueva.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("La contraseña debe tener entre 8 caracteres y 72 bytes.");
        }
        if (!nueva.equals(confirmacion)) {
            throw new IllegalArgumentException("Las contraseñas no coinciden.");
        }
    }
}
