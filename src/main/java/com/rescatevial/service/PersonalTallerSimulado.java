package com.rescatevial.service;

import com.rescatevial.repository.PersonalTallerRepository;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/**
 * ACCIÓN SIMULADA: taller de cada persona y unidad en la memoria de la aplicación, sin escribir en Oracle.
 * Se pierde al reiniciar. En Oracle: ID_TALLER en FIDE_USUARIOS_TB y FIDE_UNIDADES_TB (SCRIPTS SQL/IA).
 * Con rescatevial.taller.personal.real=true el taller de las PERSONAS ya va a Oracle
 * (FIDE_ASIGNAR_TALLER_USUARIO_SP y FIDE_OBTENER_TALLERES_USUARIOS_SP).
 * Con rescatevial.taller.unidades.real=true el de las UNIDADES también
 * (FIDE_ASIGNAR_TALLER_UNIDAD_SP y FIDE_OBTENER_TALLERES_UNIDADES_SP).
 */
@Service
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "true", matchIfMissing = true)
public class PersonalTallerSimulado implements PersonalTaller {
    private final Map<Long, Long> usuarios = new ConcurrentHashMap<>();
    private final Map<Long, Long> unidades = new ConcurrentHashMap<>();
    /* Taller de personas y de unidades en Oracle; null = en memoria. */
    private final PersonalTaller personasReal;
    private final PersonalTaller unidadesReal;

    public PersonalTallerSimulado() {
        this.personasReal = null;
        this.unidadesReal = null;
    }

    @Autowired
    public PersonalTallerSimulado(JdbcTemplate jdbc,
            @Value("${rescatevial.taller.personal.real:false}") boolean personasEnOracle,
            @Value("${rescatevial.taller.unidades.real:false}") boolean unidadesEnOracle) {
        PersonalTaller oracle = personasEnOracle || unidadesEnOracle ? new PersonalTallerRepository(jdbc) : null;
        this.personasReal = personasEnOracle ? oracle : null;
        this.unidadesReal = unidadesEnOracle ? oracle : null;
    }

    @Override
    public Optional<Long> tallerDeUsuario(Long usuario) {
        if (personasReal != null) return personasReal.tallerDeUsuario(usuario);
        return usuario == null ? Optional.empty() : Optional.ofNullable(usuarios.get(usuario));
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_ASIGNAR_TALLER_USUARIO_SP. */
    @Override
    public void asignarUsuario(Long usuario, Long taller) {
        if (personasReal != null) {
            personasReal.asignarUsuario(usuario, taller);
            return;
        }
        guardar(usuarios, usuario, taller);
    }

    @Override
    public Optional<Long> tallerDeUnidad(Long unidad) {
        if (unidadesReal != null) return unidadesReal.tallerDeUnidad(unidad);
        return unidad == null ? Optional.empty() : Optional.ofNullable(unidades.get(unidad));
    }

    /* ACCIÓN SIMULADA: equivale a FIDE_ASIGNAR_TALLER_UNIDAD_SP. */
    @Override
    public void asignarUnidad(Long unidad, Long taller) {
        if (unidadesReal != null) {
            unidadesReal.asignarUnidad(unidad, taller);
            return;
        }
        guardar(unidades, unidad, taller);
    }

    @Override
    public Map<Long, Long> usuarios() {
        if (personasReal != null) return personasReal.usuarios();
        return Map.copyOf(usuarios);
    }

    @Override
    public Map<Long, Long> unidades() {
        if (unidadesReal != null) return unidadesReal.unidades();
        return Map.copyOf(unidades);
    }

    private static void guardar(Map<Long, Long> mapa, Long id, Long taller) {
        if (id == null) return;
        if (taller == null) mapa.remove(id);
        else mapa.put(id, taller);
    }
}
