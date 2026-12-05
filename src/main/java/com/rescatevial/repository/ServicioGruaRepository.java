package com.rescatevial.repository;

import com.rescatevial.service.ServicioGrua;
import java.sql.Types;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/** Turnos y servicios de grúa usando el paquete Oracle del proyecto (procedimientos propuestos en SCRIPTS SQL/IA). */
@Repository
@ConditionalOnProperty(name = "rescatevial.tecnico.simulacion", havingValue = "false")
public class ServicioGruaRepository implements ServicioGrua {
    private final JdbcTemplate jdbc;

    public ServicioGruaRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /* En Oracle la solicitud la crea FIDE_FINALIZAR_INSPECCION_SP (servicio sin operador). */
    @Override
    public void solicitar(Long incidente, Long taller) {
    }

    @Override
    @Transactional
    public void marcarEntrada(Long operador, Long grua) {
        OraclePackageSupport.call(jdbc, "FIDE_MARCAR_ENTRADA_OPERADOR_SP",
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC),
                new SqlParameter("P_ID_GRUA", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_OPERADOR", operador)
                        .addValue("P_ID_GRUA", grua));
    }

    @Override
    @Transactional
    public void marcarSalida(Long operador) {
        OraclePackageSupport.call(jdbc, "FIDE_MARCAR_SALIDA_OPERADOR_SP",
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC))
                .execute(new MapSqlParameterSource("P_ID_OPERADOR", operador));
    }

    @Override
    @Transactional
    public void tomar(Long incidente, Long operador) {
        ejecutar("FIDE_TOMAR_SERVICIO_GRUA_SP", incidente, operador);
    }

    @Override
    @Transactional
    public void salir(Long incidente, Long operador) {
        ejecutar("FIDE_REGISTRAR_SALIDA_GRUA_SP", incidente, operador);
    }

    @Override
    @Transactional
    public void llegar(Long incidente, Long operador) {
        ejecutar("FIDE_REGISTRAR_LLEGADA_GRUA_SP", incidente, operador);
    }

    @Override
    @Transactional
    public void cargar(Long incidente, Long operador, Long kilometrajeInicial) {
        ejecutar("FIDE_REGISTRAR_CARGA_VEHICULO_SP", incidente, operador, "P_KILOMETRAJE_INICIAL", kilometrajeInicial);
    }

    @Override
    @Transactional
    public void entregar(Long incidente, Long operador, Long kilometrajeFinal) {
        ejecutar("FIDE_REGISTRAR_ENTREGA_TALLER_SP", incidente, operador, "P_KILOMETRAJE_FINAL", kilometrajeFinal);
    }

    private void ejecutar(String sp, Long incidente, Long operador) {
        OraclePackageSupport.call(jdbc, sp,
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_OPERADOR", operador));
    }

    private void ejecutar(String sp, Long incidente, Long operador, String parametro, Long valor) {
        OraclePackageSupport.call(jdbc, sp,
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC),
                new SqlParameter(parametro, Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_ID_OPERADOR", operador)
                        .addValue(parametro, valor));
    }

    /* PENDIENTE: FIDE_OBTENER_SERVICIOS_POR_TOMAR_SP. */
    @Override
    public List<Servicio> porTomar() {
        return List.of();
    }

    /* PENDIENTE: FIDE_OBTENER_SERVICIO_GRUA_SP. */
    @Override
    public Optional<Servicio> servicio(Long incidente) {
        return Optional.empty();
    }

    /* PENDIENTE: FIDE_OBTENER_SERVICIOS_OPERADOR_SP. */
    @Override
    public Optional<Servicio> enCurso(Long operador) {
        return Optional.empty();
    }

    /* PENDIENTE: FIDE_OBTENER_SERVICIOS_OPERADOR_SP. */
    @Override
    public List<Servicio> entregadosDe(Long operador) {
        return List.of();
    }

    /* PENDIENTE: FIDE_OBTENER_TURNOS_GRUA_SP. */
    @Override
    public Optional<Turno> turno(Long operador) {
        return Optional.empty();
    }

    /* PENDIENTE: FIDE_OBTENER_TURNOS_GRUA_SP. */
    @Override
    public List<Turno> turnos() {
        return List.of();
    }

    /* En Oracle la grúa del turno ya tiene estado 10 u 11 y no sale en las unidades disponibles. */
    @Override
    public Set<Long> gruasEnUso() {
        return Set.of();
    }
}
