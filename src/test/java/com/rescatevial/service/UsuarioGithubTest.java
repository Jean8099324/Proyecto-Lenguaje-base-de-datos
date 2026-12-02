package com.rescatevial.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.DatoContactoRepository;
import com.rescatevial.repository.UsuarioRepository;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Reglas de las cuentas creadas con GitHub. */
class UsuarioGithubTest {
    private final UsuarioRepository repo = mock(UsuarioRepository.class);
    private final PasswordEncoder encoder = mock(PasswordEncoder.class);
    private final UsuarioService service = new UsuarioService(repo, encoder, mock(DatoContactoRepository.class),
            mock(EstadoService.class), mock(TipoUsuarioService.class));

    private Usuario usuario(Long id, String username, String password) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setUsername(username);
        u.setPassword(password);
        return u;
    }

    @Test
    void cuentaDeGithubSinContrasenaPuedeCrearUna() {
        Usuario sinClave = usuario(9L, "github-123", null);
        Usuario conClave = usuario(9L, "github-123", "hash");
        when(repo.findByUsername("github-123")).thenReturn(Optional.of(sinClave))
                .thenReturn(Optional.of(conClave));
        when(encoder.encode("clave-segura-1")).thenReturn("hash");
        when(encoder.matches("clave-segura-1", "hash")).thenReturn(true);

        service.crearPasswordGithub("github-123", "clave-segura-1", "clave-segura-1");

        verify(repo).updateUsingProcedure(sinClave, "hash");
    }

    @Test
    void noCreaContrasenaSiYaExisteONoEsDeGithub() {
        when(repo.findByUsername("github-123")).thenReturn(Optional.of(usuario(9L, "github-123", "hash")));
        when(repo.findByUsername("ana")).thenReturn(Optional.of(usuario(8L, "ana", null)));
        assertThrows(IllegalArgumentException.class,
                () -> service.crearPasswordGithub("github-123", "clave-segura-1", "clave-segura-1"));
        assertThrows(IllegalArgumentException.class,
                () -> service.crearPasswordGithub("ana", "clave-segura-1", "clave-segura-1"));
        verify(repo, never()).updateUsingProcedure(any(), any());
    }

    @Test
    void elPrefijoGithubEstaReservado() {
        Usuario nuevo = usuario(null, "GitHub-999", "clave-segura-1");
        assertThrows(IllegalArgumentException.class, () -> service.save(nuevo));
        verify(repo, never()).insertUsingProcedure(any(), any());

        when(repo.findById(5L)).thenReturn(Optional.of(usuario(5L, "github-555", null)));
        assertThrows(IllegalArgumentException.class, () -> service.save(usuario(5L, "otro-nombre", null)));

        when(repo.findById(6L)).thenReturn(Optional.of(usuario(6L, "ana", "hash")));
        assertThrows(IllegalArgumentException.class, () -> service.save(usuario(6L, "github-1", null)));
        verify(repo, never()).updateUsingProcedure(any(), any());
    }
}
