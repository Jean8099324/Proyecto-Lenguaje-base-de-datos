package com.rescatevial.service;

import com.rescatevial.domain.TipoUsuario;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.UsuarioRepository;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class OperadoresGruaTest {
    @Test
    void soloIncluyeUsuariosDelTipoOperadorDeGrua() {
        var tipos = mock(TipoUsuarioService.class);
        var usuarios = mock(UsuarioRepository.class);
        var servicio = new UsuarioService(usuarios, null, null, null, tipos);
        var operadorTipo = tipo(1L, " OPERADOR_DE_GRUA ");
        var operador = new Usuario();
        operador.setId(10L);
        when(tipos.listarActivos()).thenReturn(List.of(operadorTipo,
                tipo(2L, "MECANICO"), tipo(3L, "CLIENTE"), tipo(4L, null)));
        when(usuarios.findActivosPorTipo(1L)).thenReturn(List.of(operador));

        assertEquals(List.of(operador), servicio.operadoresGruaActivos());
        verify(usuarios, never()).findActivosPorTipo(2L);
        verify(usuarios, never()).findActivosPorTipo(3L);
        verify(usuarios, never()).findActivosPorTipo(4L);
    }

    private TipoUsuario tipo(Long id, String nombre) {
        var tipo = new TipoUsuario();
        tipo.setId(id);
        tipo.setNombreTipoUsuario(nombre);
        return tipo;
    }
}
