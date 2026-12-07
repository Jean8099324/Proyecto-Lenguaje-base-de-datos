package com.rescatevial.repository;

import com.rescatevial.service.HistorialIncidente;
import com.rescatevial.service.ServicioGrua;
import com.rescatevial.service.UnidadService;
import com.rescatevial.service.UsuarioService;
import java.sql.Timestamp;
import java.sql.Types;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.SqlOutParameter;
import org.springframework.jdbc.core.SqlParameter;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.simple.SimpleJdbcCall;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicios de grúa en Oracle (FIDE_SERVICIOS_GRUAS_TB y sus procedimientos del
 * paquete principal).
 * Sin turnos: la grúa se escoge al tomar el servicio entre las DISPONIBLES (9)
 * del taller del operador.
 * Flujo: solicitar → tomar (13/3 → 14) → salir con odómetro (15) → llegar (16)
 * → cargar (7) → entregar con odómetro.
 */
@Repository
@ConditionalOnProperty(name = "rescatevial.grua.real", havingValue = "true")
public class ServicioGruaRepository implements ServicioGrua {
    private static final Logger LOGGER = LoggerFactory.getLogger(ServicioGruaRepository.class);
    private static final ZoneId COSTA_RICA = ZoneId.of("America/Costa_Rica");
    /*
     * Igual que la simulación: los primeros 10 km van incluidos y cada adicional
     * queda pendiente de aprobación.
     */
    private static final long KM_INCLUIDOS = 10;
    private static final long PRECIO_KILOMETRO = 800;

    private final JdbcTemplate jdbc;
    private final HistorialIncidente historial;
    private final UsuarioService usuarios;
    private final UnidadService unidades;

    public ServicioGruaRepository(JdbcTemplate jdbc, HistorialIncidente historial, UsuarioService usuarios,
            UnidadService unidades) {
        this.jdbc = jdbc;
        this.historial = historial;
        this.usuarios = usuarios;
        this.unidades = unidades;
    }

    @Override
    public boolean conTurnos() {
        return false;
    }

    /*
     * La inspección con resultado D pide la grúa. El taller de la bolsa es el del
     * incidente en Oracle.
     */
    @Override
    @Transactional
    public void solicitar(Long incidente, Long taller) {
        ejecutar(() -> OraclePackageSupport.call(jdbc, "FIDE_SOLICITAR_SERVICIO_GRUA_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC),
                new SqlParameter("P_OBSERVACIONES_DESPACHO", Types.VARCHAR),
                new SqlParameter("P_ID_TALLER", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_INCIDENTE", incidente)
                        .addValue("P_OBSERVACIONES_DESPACHO", null, Types.VARCHAR)
                        .addValue("P_ID_TALLER", taller, Types.NUMERIC)));
        historial.registrar(incidente, "SOLICITUD_GRUA",
                "Requiere grúa: el caso queda en la bolsa del taller para el primer operador disponible.");
    }

    /*
     * Bolsa de todos los talleres (Despacho). Requiere
     * FIDE_OBTENER_SERVICIOS_GRUA_PENDIENTES_SP.
     */
    @Override
    public List<Servicio> porTomar() {
        try {
            return OraclePackageSupport
                    .rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_SERVICIOS_GRUA_PENDIENTES_SP",
                            OraclePackageSupport.cursor()).execute(new MapSqlParameterSource()))
                    .stream().map(fila -> servicio(fila)).toList();
        } catch (DataAccessException error) {
            LOGGER.warn("No se pudo leer la bolsa de grúa de todos los talleres "
                    + "(¿falta FIDE_OBTENER_SERVICIOS_GRUA_PENDIENTES_SP en el paquete?): {}",
                    error.getMostSpecificCause().getMessage());
            return List.of();
        }
    }

    /* Bolsa del taller del operador, la solicitud más antigua primero. */
    @Override
    public List<Servicio> bolsaDe(Long operador, Long taller) {
        if (operador == null)
            return List.of();
        return OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_SERVICIOS_POR_TOMAR_SP",
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC), OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource("P_ID_OPERADOR", operador)))
                .stream().map(fila -> servicio(fila)).toList();
    }

    /* Servicio vigente del incidente (el más reciente). */
    @Override
    public Optional<Servicio> servicio(Long incidente) {
        if (incidente == null)
            return Optional.empty();
        return OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_SERVICIO_GRUA_SP",
                new SqlParameter("P_ID_INCIDENTE", Types.NUMERIC), OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource("P_ID_INCIDENTE", incidente)))
                .stream().findFirst().map(fila -> servicio(fila));
    }

    /* Servicio tomado y sin entregar del operador. */
    @Override
    public Optional<Servicio> enCurso(Long operador) {
        if (operador == null)
            return Optional.empty();
        return OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_SERVICIOS_OPERADOR_SP",
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC), OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource("P_ID_OPERADOR", operador)))
                .stream().findFirst()
                .flatMap(fila -> servicio(numero(fila.get("ID_INCIDENTE"))));
    }

    /*
     * No hay procedimiento de servicios entregados del operador: la lista queda
     * vacía.
     */
    @Override
    public List<Servicio> entregadosDe(Long operador) {
        return List.of();
    }

    @Override
    public boolean disponible(Long operador) {
        return enCurso(operador).isEmpty();
    }

    @Override
    public List<Grua> gruasParaTomar(Long operador) {
        if (operador == null)
            return List.of();
        return OraclePackageSupport.rows(OraclePackageSupport.call(jdbc, "FIDE_OBTENER_GRUAS_DISPONIBLES_SP",
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC), OraclePackageSupport.cursor())
                .execute(new MapSqlParameterSource("P_ID_OPERADOR", operador)))
                .stream()
                .map(fila -> new Grua(numero(fila.get("ID_UNIDAD")),
                        etiqueta(fila.get("NOMBRE_UNIDAD"), fila.get("PLACA_UNIDAD"), fila.get("NOMBRE_TIPO_UNIDAD"))))
                .toList();
    }

    @Override
    public Optional<Long> ultimaGrua(Long operador) {
        if (operador == null)
            return Optional.empty();
        Object grua = new SimpleJdbcCall(jdbc)
                .withCatalogName(OraclePackageSupport.PAQUETE_ORACLE_RESCATE_VIAL)
                .withFunctionName("FIDE_OBTENER_ULTIMA_GRUA_OPERADOR_FN")
                .withoutProcedureColumnMetaDataAccess()
                .declareParameters(new SqlOutParameter("RESULTADO", Types.NUMERIC),
                        new SqlParameter("P_ID_OPERADOR", Types.NUMERIC))
                .executeFunction(Object.class, new MapSqlParameterSource().addValue("P_ID_OPERADOR", operador));
        return grua instanceof Number n ? Optional.of(n.longValue()) : Optional.empty();
    }

    @Override
    @Transactional
    public void tomar(Long incidente, Long operador, Long grua) {
        if (grua == null) {
            throw new IllegalArgumentException("Selecciona la grúa con la que atenderás el servicio.");
        }
        Servicio s = servicio(incidente).filter(item -> item.porTomar())
                .orElseThrow(() -> new IllegalArgumentException("El servicio ya no está por tomar."));
        ejecutar(() -> OraclePackageSupport.call(jdbc, "FIDE_TOMAR_SERVICIO_GRUA_SP",
                new SqlParameter("P_ID_SERVICIO_GRUA", Types.NUMERIC),
                new SqlParameter("P_ID_OPERADOR", Types.NUMERIC),
                new SqlParameter("P_ID_UNIDAD", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_SERVICIO_GRUA", s.numero())
                        .addValue("P_ID_OPERADOR", operador)
                        .addValue("P_ID_UNIDAD", grua)));
        historial.registrar(incidente, "OPERADOR_ASIGNADO",
                nombre(operador) + " tomó el servicio con la grúa " + etiquetaUnidad(grua) + ".");
    }

    @Override
    @Transactional
    public void salir(Long incidente, Long operador, Long kilometrajeInicial) {
        if (kilometrajeInicial == null || kilometrajeInicial < 0) {
            throw new IllegalArgumentException("Indica el odómetro de la grúa al salir.");
        }
        Servicio s = propio(incidente, operador);
        ejecutar(() -> OraclePackageSupport.call(jdbc, "FIDE_REGISTRAR_SALIDA_GRUA_SP",
                new SqlParameter("P_ID_SERVICIO_GRUA", Types.NUMERIC),
                new SqlParameter("P_KILOMETRAJE_INICIAL", Types.NUMERIC))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_SERVICIO_GRUA", s.numero())
                        .addValue("P_KILOMETRAJE_INICIAL", kilometrajeInicial)));
        historial.registrar(incidente, "GRUA_SALIDA", "El operador salió con la grúa " + s.gruaEtiqueta()
                + ", odómetro " + kilometrajeInicial + " km.");
    }

    @Override
    @Transactional
    public void llegar(Long incidente, Long operador) {
        Servicio s = propio(incidente, operador);
        porServicio("FIDE_REGISTRAR_LLEGADA_GRUA_SP", s.numero());
        historial.registrar(incidente, "GRUA_LLEGADA", "La grúa llegó al sitio.");
    }

    /* El odómetro inicial ya se registró al salir. */
    @Override
    @Transactional
    public void cargar(Long incidente, Long operador, Long kilometrajeInicial) {
        Servicio s = propio(incidente, operador);
        porServicio("FIDE_REGISTRAR_CARGA_VEHICULO_SP", s.numero());
        historial.registrar(incidente, "VEHICULO_CARGADO", "Vehículo cargado. Traslado al taller.");
    }

    @Override
    @Transactional
    public void entregar(Long incidente, Long operador, Long kilometrajeFinal, String observaciones) {
        Servicio s = propio(incidente, operador);
        if (kilometrajeFinal == null || (s.kilometrajeInicial() != null && kilometrajeFinal < s.kilometrajeInicial())) {
            throw new IllegalArgumentException("El kilometraje final debe ser mayor o igual al inicial ("
                    + s.kilometrajeInicial() + ").");
        }
        String nota = observaciones == null || observaciones.isBlank() ? null : observaciones.strip();
        if (nota != null && nota.length() > 500) {
            throw new IllegalArgumentException("Las observaciones admiten hasta 500 caracteres.");
        }
        ejecutar(() -> OraclePackageSupport.call(jdbc, "FIDE_REGISTRAR_ENTREGA_TALLER_SP",
                new SqlParameter("P_ID_SERVICIO_GRUA", Types.NUMERIC),
                new SqlParameter("P_KILOMETRAJE_FINAL", Types.NUMERIC),
                new SqlParameter("P_OBSERVACIONES_OPERADOR", Types.VARCHAR))
                .execute(new MapSqlParameterSource()
                        .addValue("P_ID_SERVICIO_GRUA", s.numero())
                        .addValue("P_KILOMETRAJE_FINAL", kilometrajeFinal)
                        .addValue("P_OBSERVACIONES_OPERADOR", nota, Types.VARCHAR)));
        Servicio f = servicio(incidente).orElse(s);
        historial.registrar(incidente, "ENTREGA_TALLER", "Vehículo entregado en el taller, odómetro "
                + kilometrajeFinal + " km (" + f.kmRecorridos() + " km recorridos"
                + (f.kmAdicionales() > 0 ? ", " + f.kmAdicionales() + " adicionales: ₡" + f.montoPendiente()
                        + " pendientes de aprobación" : "")
                + "). El operador queda disponible.");
    }

    /* En Oracle no hay turnos. */
    @Override
    public void marcarEntrada(Long operador, Long grua) {
        throw new IllegalArgumentException("La grúa se escoge al tomar cada servicio.");
    }

    @Override
    public void marcarSalida(Long operador) {
        throw new IllegalArgumentException("La grúa se escoge al tomar cada servicio.");
    }

    @Override
    public Optional<Turno> turno(Long operador) {
        return Optional.empty();
    }

    @Override
    public List<Turno> turnos() {
        return List.of();
    }

    /*
     * Oracle ya saca de DISPONIBLE (9) las grúas que están atendiendo un servicio.
     */
    @Override
    public Set<Long> gruasEnUso() {
        return Set.of();
    }

    /*
     * El servicio del incidente, solo si lo tiene este operador (los procedimientos
     * no revisan quién llama).
     */
    private Servicio propio(Long incidente, Long operador) {
        return servicio(incidente)
                .filter(item -> operador != null && operador.equals(item.operador()))
                .orElseThrow(() -> new IllegalArgumentException("El servicio no está asignado a este operador."));
    }

    private void porServicio(String procedimiento, long servicio) {
        ejecutar(() -> OraclePackageSupport.call(jdbc, procedimiento,
                new SqlParameter("P_ID_SERVICIO_GRUA", Types.NUMERIC))
                .execute(new MapSqlParameterSource("P_ID_SERVICIO_GRUA", servicio)));
    }

    /*
     * Los errores de regla del paquete (ORA-20xxx) llegan a la pantalla como
     * mensaje para la persona.
     */
    private static void ejecutar(Runnable llamada) {
        try {
            llamada.run();
        } catch (DataAccessException error) {
            throw OraclePackageSupport.errorDeNegocio(error);
        }
    }

    private Servicio servicio(Map<String, Object> fila) {
        Long operador = numero(fila.get("ID_OPERADOR"));
        Long grua = numero(fila.get("ID_UNIDAD"));
        Long kmInicial = numero(fila.get("KILOMETRAJE_INICIAL"));
        Long kmFinal = numero(fila.get("KILOMETRAJE_FINAL"));
        long recorridos = kmInicial == null || kmFinal == null ? 0 : kmFinal - kmInicial;
        long adicionales = Math.max(0, recorridos - KM_INCLUIDOS);
        Long numero = numero(fila.get("ID_SERVICIO_GRUA"));
        return new Servicio(numero == null ? 0 : numero, numero(fila.get("ID_INCIDENTE")),
                numero(fila.get("ID_TALLER")),
                fecha(fila.get("FECHA_SOLICITUD")), operador, operador == null ? null : nombre(operador),
                grua, grua == null ? null : etiquetaUnidad(grua), fecha(fila.get("FECHA_ASIGNACION")),
                fecha(fila.get("FECHA_SALIDA")), fecha(fila.get("FECHA_LLEGADA")), kmInicial,
                fecha(fila.get("FECHA_CARGA")), kmFinal, fecha(fila.get("FECHA_DESCARGA")),
                recorridos, adicionales, adicionales * PRECIO_KILOMETRO, false);
    }

    private String nombre(Long usuario) {
        return usuarios.getUsuarioPorId(usuario)
                .map(u -> (u.getNombre() + " " + (u.getPrimerApellido() == null ? "" : u.getPrimerApellido())).strip())
                .orElse("Operador #" + usuario);
    }

    private String etiquetaUnidad(Long unidad) {
        return unidades.buscar(unidad).map(u -> etiqueta(u.getNombre(), u.getPlaca(), null)).orElse("#" + unidad);
    }

    private static String etiqueta(Object nombre, Object placa, Object tipo) {
        String texto = String.valueOf(nombre == null ? "Grúa" : nombre);
        if (placa != null && !String.valueOf(placa).isBlank())
            texto += " · " + placa;
        if (tipo != null)
            texto += " (" + tipo.toString().toLowerCase(java.util.Locale.ROOT) + ")";
        return texto;
    }

    private static Long numero(Object valor) {
        return valor instanceof Number n ? n.longValue() : null;
    }

    private static LocalDateTime fecha(Object valor) {
        if (valor instanceof Timestamp t)
            return LocalDateTime.ofInstant(t.toInstant(), COSTA_RICA);
        if (valor instanceof java.time.OffsetDateTime o)
            return o.atZoneSameInstant(COSTA_RICA).toLocalDateTime();
        if (valor instanceof LocalDateTime l)
            return l;
        return null;
    }
}
