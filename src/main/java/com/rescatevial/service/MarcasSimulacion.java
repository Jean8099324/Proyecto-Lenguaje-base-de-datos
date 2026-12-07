package com.rescatevial.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Catálogo de las marcas 🧪: qué parte está simulada, qué problema causa y qué le falta en Oracle.
 * Cada requisito se revisa en los scripts (EstadoScriptsSql) para mostrarlo como ✅ o ❌.
 * Se usa desde fragments/simulado.html: ${@marcasSimulacion.marca('historial')}.
 */
@Service
public class MarcasSimulacion {
    private static final String IA = "SCRIPTS SQL/IA/PROCEDIMIENTOS_FALTANTES_PROPUESTOS_POR_LA_IA.sql";

    private final EstadoScriptsSql scripts;
    private final boolean tecnicoSimulado;
    private final boolean inspeccionesReal;
    private final boolean personalReal;
    private final boolean unidadesReal;
    private final boolean gruaReal;
    private final boolean historialReal;
    private final Map<String, Definicion> catalogo = new LinkedHashMap<>();

    public MarcasSimulacion(EstadoScriptsSql scripts,
                            @Value("${rescatevial.tecnico.simulacion:true}") boolean tecnicoSimulado,
                            @Value("${rescatevial.inspecciones.real:false}") boolean inspeccionesReal,
                            @Value("${rescatevial.taller.personal.real:false}") boolean personalReal,
                            @Value("${rescatevial.taller.unidades.real:false}") boolean unidadesReal,
                            @Value("${rescatevial.grua.real:false}") boolean gruaReal,
                            @Value("${rescatevial.historial.real:false}") boolean historialReal) {
        this.scripts = scripts;
        this.tecnicoSimulado = tecnicoSimulado;
        this.inspeccionesReal = inspeccionesReal;
        this.personalReal = personalReal;
        this.unidadesReal = unidadesReal;
        this.gruaReal = gruaReal;
        this.historialReal = historialReal;

        definir("historial", "Historial de eventos",
                "Los eventos se guardan solo en la memoria de la aplicación.",
                "Cada acción (asignar técnico, iniciar, llegar, finalizar y los pasos de la grúa) anota aquí su evento, "
                        + "pero Oracle no lo guarda. Al reiniciar la aplicación el historial queda vacío, y los incidentes "
                        + "atendidos antes del reinicio no muestran eventos.",
                List.of(tabla("FIDE_TIPOS_EVENTOS_INCIDENTES_TB"),
                        tabla("FIDE_HISTORIALES_INCIDENTES_TB"),
                        proc("FIDE_INSERTAR_HISTORIAL_INCIDENTE_SP"),
                        proc("FIDE_OBTENER_EVENTOS_INCIDENTE_SP"),
                        propiedad("rescatevial.historial.real=true"),
                        nota("Cada procedimiento del módulo (asignar, escoger unidad, salida, llegada, finalizar, grúa) "
                                + "debe llamar a FIDE_INSERTAR_HISTORIAL_INCIDENTE_SP; si no, el historial real queda vacío.")),
                List.of());

        definir("despacho", "Asignación de técnicos",
                "La asignación incidente → técnico se guarda solo en la memoria de la aplicación.",
                "Despacho asigna, pero Oracle no se entera: el incidente sigue sin técnico en la base de datos, "
                        + "otros módulos lo ven como pendiente y al reiniciar se pierden las asignaciones y el orden de atención.",
                List.of(tabla("FIDE_INSPECCIONES_TB"),
                        proc("FIDE_ASIGNAR_INSPECTOR_SP"),
                        proc("FIDE_OBTENER_INSPECCIONES_INSPECTOR_SP"),
                        nota("La aplicación ya está conectada a estos procedimientos (AsignacionTecnicoRepository); "
                                + "se activa con el último paso, junto con la atención del técnico.")),
                List.of());

        definir("atencion", "Atención del técnico",
                "Escoger unidad, Iniciar (salida), Llegué y Finalizar inspección se guardan solo en la memoria de la aplicación.",
                "El técnico avanza el caso, pero en Oracle el incidente queda en su estado anterior, la unidad no sale "
                        + "ocupada y no queda registro de kilometraje, hallazgos ni resultado. Se pierde al reiniciar.",
                List.of(tabla("FIDE_INSPECCIONES_TB"),
                        tabla("FIDE_RESULTADOS_INSPECCIONES_TB"),
                        proc("FIDE_ESCOGER_UNIDAD_INSPECCION_SP"),
                        proc("FIDE_INICIAR_DESPLAZAMIENTO_SP"),
                        proc("FIDE_CONFIRMAR_LLEGADA_INCIDENTE_SP"),
                        proc("FIDE_INICIAR_INSPECCION_SP"),
                        proc("FIDE_FINALIZAR_INSPECCION_SP"),
                        proc("FIDE_OBTENER_RESULTADOS_INSPECCION_ACTIVAS_SP"),
                        proc("FIDE_OBTENER_ULTIMA_UNIDAD_INSPECTOR_FN"),
                        nota("La aplicación ya está conectada a estos procedimientos (TecnicoAtencionRepository); "
                                + "se activa con el último paso, junto con la asignación."),
                        nota("Datos en Oracle: cada unidad técnica debe tener taller (el del técnico) y estar DISPONIBLE; "
                                + "si no, el técnico no puede escoger unidad."),
                        nota("Los incidentes asignados con el flujo anterior (unidad elegida por Despacho, sin inspección) "
                                + "no se pueden atender en este flujo.")),
                List.of());

        definir("grua", "Servicios de grúa",
                "La bolsa de casos D y los servicios de grúa se guardan solo en la memoria de la aplicación.",
                "Tomar el servicio, salir, llegar, cargar y entregar no se escriben en Oracle: la grúa no queda "
                        + "ocupada en la base de datos y al reiniciar se pierden los servicios en curso.",
                List.of(tabla("FIDE_SERVICIOS_GRUAS_TB"),
                        proc("FIDE_SOLICITAR_SERVICIO_GRUA_SP"),
                        proc("FIDE_OBTENER_SERVICIOS_POR_TOMAR_SP"),
                        proc("FIDE_OBTENER_SERVICIOS_OPERADOR_SP"),
                        proc("FIDE_OBTENER_SERVICIO_GRUA_SP"),
                        proc("FIDE_OBTENER_GRUAS_DISPONIBLES_SP"),
                        proc("FIDE_OBTENER_SERVICIOS_GRUA_PENDIENTES_SP"),
                        proc("FIDE_TOMAR_SERVICIO_GRUA_SP"),
                        proc("FIDE_REGISTRAR_SALIDA_GRUA_SP"),
                        proc("FIDE_REGISTRAR_LLEGADA_GRUA_SP"),
                        proc("FIDE_REGISTRAR_CARGA_VEHICULO_SP"),
                        proc("FIDE_REGISTRAR_ENTREGA_TALLER_SP"),
                        propiedad("rescatevial.grua.real=true")),
                List.of());

        definir("tecnico", "Portal del técnico",
                "Las asignaciones y el avance del técnico vienen de la memoria de la aplicación.",
                "Los estados con «(simulado)» no existen en Oracle. Si la aplicación se reinicia, el técnico deja de ver "
                        + "sus incidentes asignados.",
                List.of(), List.of("despacho", "atencion"));

        definir("incidentes", "Estados de los incidentes",
                "Los incidentes vienen de Oracle, pero lo hecho en Despacho, por el técnico y por la grúa no cambia su estado allí.",
                "Aquí se lee Oracle: un incidente ya asignado, atendido o trasladado en la simulación puede seguir "
                        + "apareciendo como REPORTADO o pendiente, y los contadores no lo cuentan.",
                List.of(), List.of("despacho", "atencion", "grua"));

        definir("personal", "Taller del personal",
                "El taller de cada persona se guarda solo en la memoria de la aplicación.",
                "Al reiniciar, las personas quedan sin taller y no ven las unidades de su taller.",
                List.of(columna("FIDE_PERSONAL_TB", "ID_TALLER"),
                        proc("FIDE_OBTENER_TALLERES_USUARIOS_SP"),
                        proc("FIDE_ASIGNAR_TALLER_USUARIO_SP"),
                        propiedad("rescatevial.taller.personal.real=true")),
                List.of());

        definir("unidades", "Taller de las unidades",
                "El taller de cada unidad se guarda solo en la memoria de la aplicación.",
                "Al reiniciar, las unidades quedan sin taller y los técnicos y operadores no pueden usarlas.",
                List.of(columna("FIDE_UNIDADES_TB", "ID_TALLER"),
                        proc("FIDE_OBTENER_TALLERES_UNIDADES_SP"),
                        proc("FIDE_ASIGNAR_TALLER_UNIDAD_SP"),
                        propiedad("rescatevial.taller.unidades.real=true")),
                List.of());
    }

    /** La marca lista para la vista, o null si esa parte ya no está simulada (la marca no se muestra). */
    public Marca marca(String clave) {
        Definicion d = catalogo.get(clave);
        if (d == null) {
            throw new IllegalArgumentException("Marca 🧪 desconocida: " + clave);
        }
        if (!activa(clave)) {
            return null;
        }
        List<Paso> pasos = evaluar(d.requisitos());
        List<Marca> partes = new ArrayList<>();
        for (String incluida : d.incluye()) {
            Marca parte = marca(incluida);
            if (parte != null) partes.add(parte);
        }
        String ultimoPaso = switch (clave) {
            case "personal", "unidades" -> null;
            case "despacho", "atencion", "tecnico" -> "rescatevial.inspecciones.real=true";
            case "grua" -> "rescatevial.grua.real=true";
            case "historial" -> "rescatevial.historial.real=true";
            case "incidentes" -> "rescatevial.inspecciones.real=true y rescatevial.grua.real=true";
            default -> "rescatevial.tecnico.simulacion=false";
        };
        return new Marca(clave, d.titulo(), d.resumen(), d.problema(), pasos, partes, ultimoPaso,
                pasos.stream().filter(p -> p.estado() == Estado.FALTA).count());
    }

    private boolean activa(String clave) {
        return switch (clave) {
            case "personal" -> tecnicoSimulado && !personalReal;
            case "unidades" -> tecnicoSimulado && !unidadesReal;
            case "despacho", "atencion", "tecnico" -> !inspeccionesReal;
            // Los estados los cambian los procedimientos de Oracle de Despacho, atención técnica y grúa.
            case "incidentes" -> !inspeccionesReal || !gruaReal;
            case "grua" -> !gruaReal;
            case "historial" -> !historialReal;
            default -> tecnicoSimulado;
        };
    }

    private List<Paso> evaluar(List<Requisito> requisitos) {
        List<Paso> pasos = new ArrayList<>();
        for (Requisito r : requisitos) {
            pasos.add(switch (r.tipo()) {
                case "TABLA" -> {
                    boolean ok = scripts.tieneTabla(r.nombre());
                    yield new Paso(ok ? Estado.LISTO : Estado.FALTA, "tabla " + r.nombre(),
                            ok ? "TABLAS.sql" : "en TABLAS.sql (propuesta en " + IA + ")");
                }
                case "COLUMNA" -> {
                    boolean ok = scripts.tieneColumna(r.tabla(), r.nombre());
                    yield new Paso(ok ? Estado.LISTO : Estado.FALTA, "columna " + r.nombre() + " en " + r.tabla(),
                            ok ? "TABLAS.sql" : "en TABLAS.sql (propuesta en " + IA + ")");
                }
                case "PROC" -> {
                    String faltan = scripts.faltaProcedimiento(r.nombre());
                    yield new Paso(faltan.isEmpty() ? Estado.LISTO : Estado.FALTA, r.nombre(),
                            faltan.isEmpty() ? "ENCABEZADO.SQL y CUERPO.SQL" : "en " + faltan);
                }
                case "PROPIEDAD" -> new Paso(Estado.FALTA, r.nombre(), "en application.properties (último paso)");
                default -> new Paso(Estado.NOTA, r.nombre(), null);
            });
        }
        return pasos;
    }

    private void definir(String clave, String titulo, String resumen, String problema,
                         List<Requisito> requisitos, List<String> incluye) {
        catalogo.put(clave, new Definicion(titulo, resumen, problema, requisitos, incluye));
    }

    private static Requisito tabla(String nombre) { return new Requisito("TABLA", nombre, null); }
    private static Requisito columna(String tabla, String nombre) { return new Requisito("COLUMNA", nombre, tabla); }
    private static Requisito proc(String nombre) { return new Requisito("PROC", nombre, null); }
    private static Requisito propiedad(String texto) { return new Requisito("PROPIEDAD", texto, null); }
    private static Requisito nota(String texto) { return new Requisito("NOTA", texto, null); }

    private record Definicion(String titulo, String resumen, String problema,
                              List<Requisito> requisitos, List<String> incluye) { }

    private record Requisito(String tipo, String nombre, String tabla) { }

    public enum Estado { LISTO, FALTA, NOTA }

    /** Un requisito ya revisado: estado, qué es y dónde está o dónde falta. */
    public record Paso(Estado estado, String que, String donde) {
        public String icono() {
            return switch (estado) {
                case LISTO -> "✅";
                case FALTA -> "❌";
                case NOTA -> "ℹ️";
            };
        }
    }

    /** Lo que muestra el 🧪: resumen corto (también para el tooltip), problema, requisitos y partes incluidas. */
    public record Marca(String clave, String titulo, String resumen, String problema, List<Paso> pasos,
                        List<Marca> partes, String ultimoPaso, long faltan) {
        public long faltanTotal() {
            return faltan + partes.stream().mapToLong(item -> item.faltanTotal()).sum();
        }

        public String tooltip() {
            long n = faltanTotal();
            return "Simulado: " + resumen + (n > 0 ? " Faltan " + n + " piezas en los scripts SQL." : "");
        }
    }
}
