package com.rescatevial.service;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;

/**
 * ACCIÓN SIMULADA: taller de cada persona y unidad en la memoria de la aplicación, sin escribir en Oracle.
 * Se pierde al reiniciar. En Oracle: ID_TALLER en FIDE_USUARIOS_TB y FIDE_UNIDADES_TB (SCRIPTS SQL/IA).
 */
@Service
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "true", matchIfMissing = true)
public class PersonalTallerSimulado implements PersonalTaller {
    private final Map<Long, Long> usuarios = new ConcurrentHashMap<>();
    private final Map<Long, Long> unidades = new ConcurrentHashMap<>();

    @Override
    public Optional<Long> tallerDeUsuario(Long usuario) {
        return usuario == null ? Optional.empty() : Optional.ofNullable(usuarios.get(usuario));
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_ASIGNAR_TALLER_USUARIO_SP. */
    @Override
    public void asignarUsuario(Long usuario, Long taller) {
        guardar(usuarios, usuario, taller);
    }

    @Override
    public Optional<Long> tallerDeUnidad(Long unidad) {
        return unidad == null ? Optional.empty() : Optional.ofNullable(unidades.get(unidad));
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_ASIGNAR_TALLER_UNIDAD_SP. */
    @Override
    public void asignarUnidad(Long unidad, Long taller) {
        guardar(unidades, unidad, taller);
    }

    @Override
    public Map<Long, Long> usuarios() {
        return Map.copyOf(usuarios);
    }

    @Override
    public Map<Long, Long> unidades() {
        return Map.copyOf(unidades);
    }

    private static void guardar(Map<Long, Long> mapa, Long id, Long taller) {
        if (id == null) return;
        if (taller == null) mapa.remove(id);
        else mapa.put(id, taller);
    }
}
