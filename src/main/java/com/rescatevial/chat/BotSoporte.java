package com.rescatevial.chat;

import com.rescatevial.chat.SoporteRepository.Autor;
import com.rescatevial.chat.SoporteRepository.Enlace;
import com.rescatevial.domain.ConceptoServicio;
import com.rescatevial.domain.FacturacionIncidente;
import com.rescatevial.domain.Incidente;
import com.rescatevial.service.FacturacionIncidenteService;
import com.rescatevial.service.IncidenteService;
import com.rescatevial.service.ServicioIncidenteService;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.text.Normalizer;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Inteligencia del bot de soporte. Primero reglas: entiende frases y sinónimos (tolera faltas de ortografía) y
 * responde con los datos reales del cliente (incidente, facturas, tarifas). Lo que no entiende pasa a la IA
 * de respaldo, si está configurada.
 */
@Component
class BotSoporte {

    private static final Logger LOGGER = LoggerFactory.getLogger(BotSoporte.class);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy")
            .withZone(ZoneId.of("America/Costa_Rica"));

    static final List<String> MENU = List.of(
            "Estado de mi incidente", "Reportar un incidente nuevo", "Mis facturas y pagos",
            "Mis vehículos", "Horario y contacto", "Hablar con un asesor");
    static final List<String> MENU_COMERCIAL = List.of("Ver tarifas", "Sí, que un asesor me contacte", "Volver al menú");
    static final String CONTACTAR = "Sí, que un asesor me contacte";

    enum Intencion {
        SALUDO, GRACIAS, MENU, ASESOR, CONTACTAR, ESTADO, TIEMPO, REPORTAR, TARIFAS, SERVICIOS, FACTURAS,
        FORMAS_PAGO, VEHICULOS, HORARIO, COMERCIAL, DESCONOCIDA
    }

    /** Respuesta lista para guardar: texto, opciones, enlace y si se pasa a un asesor. */
    record Respuesta(String texto, List<String> opciones, Enlace enlace, boolean asesor, boolean ia) {
        static Respuesta de(String texto, List<String> opciones, Enlace enlace) {
            return new Respuesta(texto, opciones, enlace, false, false);
        }
    }

    // Palabras y frases por intención (sin tildes, en minúscula). El orden importa: lo más específico primero.
    private static final Map<Intencion, List<String>> CLAVES = new LinkedHashMap<>();
    static {
        CLAVES.put(Intencion.CONTACTAR, List.of("si que un asesor me contacte", "que me contacten", "contactenme",
                "me pueden llamar", "llamenme", "quiero que me llamen"));
        CLAVES.put(Intencion.ASESOR, List.of("asesor", "humano", "persona real", "agente", "operador", "ejecutivo",
                "hablar con alguien", "atencion al cliente", "queja", "reclamo"));
        CLAVES.put(Intencion.MENU, List.of("volver al menu", "menu", "opciones", "ayuda"));
        CLAVES.put(Intencion.TIEMPO, List.of("cuanto tarda", "cuanto dura", "cuanto falta", "cuanto demora",
                "tiempo de llegada", "en cuanto llega", "a que hora llega", "demora", "tardan", "ya viene",
                "donde viene", "cobertura", "cubren", "llegan a", "zonas", "zona"));
        CLAVES.put(Intencion.TARIFAS, List.of("ver tarifas", "tarifa", "tarifas", "precio", "precios", "costo",
                "costos", "cuanto cuesta", "cuanto cobran", "cuanto vale", "cotizar", "cotizacion", "presupuesto"));
        CLAVES.put(Intencion.COMERCIAL, List.of("plan", "planes", "membresia", "suscripcion", "afiliar", "afiliarme",
                "empresa", "flotilla", "flota", "convenio", "contratar", "contrato", "descuento", "promocion",
                "corporativo", "seguro"));
        CLAVES.put(Intencion.FORMAS_PAGO, List.of("formas de pago", "como pago", "como puedo pagar", "metodos de pago",
                "tarjeta", "sinpe", "efectivo", "transferencia"));
        CLAVES.put(Intencion.FACTURAS, List.of("factura", "facturas", "pago", "pagos", "pagar", "deuda", "debo",
                "saldo", "cobro", "recibo", "comprobante"));
        CLAVES.put(Intencion.REPORTAR, List.of("reportar", "nuevo incidente", "accidente", "choque", "chocaron",
                "varado", "me quede", "pinchazo", "llanta", "bateria", "sin gasolina", "combustible", "no arranca",
                "necesito una grua", "necesito grua", "emergencia", "ayuda urgente"));
        CLAVES.put(Intencion.ESTADO, List.of("estado", "seguimiento", "mi incidente", "mi caso", "mi solicitud",
                "como va", "incidente"));
        CLAVES.put(Intencion.SERVICIOS, List.of("servicios", "que ofrecen", "que hacen", "que servicios",
                "grua", "gruas", "cerrajeria", "taller", "remolque"));
        CLAVES.put(Intencion.VEHICULOS, List.of("vehiculo", "vehiculos", "carro", "carros", "placa", "moto", "auto"));
        CLAVES.put(Intencion.HORARIO, List.of("horario", "horarios", "abierto", "atienden", "telefono", "contacto",
                "a que hora", "hora"));
        CLAVES.put(Intencion.GRACIAS, List.of("gracias", "muchas gracias", "excelente", "perfecto", "listo"));
        CLAVES.put(Intencion.SALUDO, List.of("hola", "buenas", "buenos dias", "buenas tardes", "buenas noches", "saludos"));
    }
    private static final Set<String> CORTAS = Set.of("si", "no", "ok");

    private final IncidenteService incidentes;
    private final FacturacionIncidenteService facturacion;
    private final ServicioIncidenteService servicios;
    private final AsistenteIA ia;

    BotSoporte(IncidenteService incidentes, FacturacionIncidenteService facturacion,
            ServicioIncidenteService servicios, AsistenteIA ia) {
        this.incidentes = incidentes;
        this.facturacion = facturacion;
        this.servicios = servicios;
        this.ia = ia;
    }

    boolean iaDisponible() {
        return ia.disponible();
    }

    /** "Gemini" si la IA está activa; null si solo hay reglas. */
    String proveedorIA() {
        return ia.nombreProveedor();
    }

    // ---------- Comprensión ----------

    static String normalizar(String texto) {
        return Normalizer.normalize(texto == null ? "" : texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9ñ ]", " ").replaceAll("\\s+", " ").strip();
    }

    /** Intención del mensaje: número u opción exacta del menú, frases conocidas y palabras con faltas leves. */
    static Intencion interpretar(String texto) {
        return evaluar(texto).getKey();
    }

    /** La intención más probable y sus puntos (2 = una palabra suelta; 3 o más = frase o varias pistas). */
    static Map.Entry<Intencion, Integer> evaluar(String texto) {
        String t = normalizar(texto);
        if (t.isEmpty()) return Map.entry(Intencion.DESCONOCIDA, 0);
        if (t.matches("[1-6]")) return Map.entry(porOpcion(MENU.get(t.charAt(0) - '1')), 10);
        for (String opcion : MENU) if (t.equals(normalizar(opcion))) return Map.entry(porOpcion(opcion), 10);
        String[] palabras = t.split(" ");
        Intencion mejor = Intencion.DESCONOCIDA;
        int puntos = 0;
        for (var entrada : CLAVES.entrySet()) {
            int suma = 0;
            for (String clave : entrada.getValue()) {
                if (clave.contains(" ") ? (" " + t + " ").contains(" " + clave + " ") : contienePalabra(palabras, clave)) {
                    suma += clave.contains(" ") ? 3 : 2; // las frases pesan más que una palabra suelta
                }
            }
            if (suma > puntos) {
                puntos = suma;
                mejor = entrada.getKey();
            }
        }
        return Map.entry(mejor, puntos);
    }

    private static Intencion porOpcion(String opcion) {
        return switch (MENU.indexOf(opcion)) {
            case 0 -> Intencion.ESTADO;
            case 1 -> Intencion.REPORTAR;
            case 2 -> Intencion.FACTURAS;
            case 3 -> Intencion.VEHICULOS;
            case 4 -> Intencion.HORARIO;
            default -> Intencion.ASESOR;
        };
    }

    // Palabra exacta, o con una falta leve (una letra de más, de menos o cambiada) si tiene 5 letras o más.
    private static boolean contienePalabra(String[] palabras, String clave) {
        for (String palabra : palabras) {
            if (palabra.equals(clave)) return true;
            if (clave.length() >= 5 && !CORTAS.contains(palabra) && Math.abs(palabra.length() - clave.length()) <= 1
                    && distancia(palabra, clave) <= 1) return true;
        }
        return false;
    }

    private static int distancia(String a, String b) {
        int[] previa = new int[b.length() + 1];
        int[] actual = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) previa[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            actual[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cambio = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                actual[j] = Math.min(Math.min(actual[j - 1] + 1, previa[j] + 1), previa[j - 1] + cambio);
            }
            int[] temporal = previa;
            previa = actual;
            actual = temporal;
        }
        return previa[b.length()];
    }

    // ---------- Respuestas con reglas ----------

    /** Respuesta por reglas; vacío si no entendió (entonces se consulta a la IA). */
    Optional<Respuesta> porReglas(long cliente, String nombre, String texto, String contexto) {
        var evaluacion = evaluar(texto);
        Intencion intencion = evaluacion.getKey();
        String t = normalizar(texto);
        // En una pregunta larga, una sola palabra suelta ("carro", "ayuda") o un saludo no dicen la intención real:
        // si la IA está disponible, responde ella con el contexto completo.
        boolean larga = t.split("\\s+").length > 5;
        boolean generica = intencion == Intencion.SALUDO || intencion == Intencion.GRACIAS || intencion == Intencion.MENU;
        if (larga && (generica || evaluacion.getValue() < 3) && iaDisponible()) return Optional.empty();
        return Optional.ofNullable(switch (intencion) {
            case SALUDO -> Respuesta.de("¡Hola, " + nombre + "! ¿En qué te ayudo hoy?", MENU, null);
            case GRACIAS -> Respuesta.de("¡Con gusto! Si necesitas algo más, aquí estoy.", MENU, null);
            case MENU -> Respuesta.de("Claro, estas son las opciones:", MENU, null);
            case ASESOR -> new Respuesta("Listo, te comunico con un asesor. Escribe tu consulta y te responderemos en breve.",
                    null, null, true, false);
            case CONTACTAR -> new Respuesta("¡Perfecto! Un asesor revisará tu consulta y te contactará en breve. "
                    + "Si quieres, déjanos aquí más detalles (empresa, cantidad de vehículos o servicio que te interesa).",
                    null, null, true, false);
            case ESTADO -> Respuesta.de(estadoIncidente(cliente), MENU, null);
            case TIEMPO -> Respuesta.de(tiempo(cliente), MENU,
                    new Enlace("Reportar incidente", contexto + "/cliente/inicio"));
            case REPORTAR -> Respuesta.de("Si estás varado o tuviste un accidente, repórtalo ya desde tu portal: "
                    + "con la placa y tu ubicación asignamos la unidad disponible más cercana. "
                    + "Si hay heridos, llama primero al 9-1-1.", MENU,
                    new Enlace("Reportar incidente", contexto + "/cliente/inicio"));
            case TARIFAS -> Respuesta.de(tarifas(t), MENU_COMERCIAL, null);
            case SERVICIOS -> Respuesta.de(serviciosDisponibles(t), MENU_COMERCIAL, null);
            case COMERCIAL -> Respuesta.de("¡Qué bueno que te interese! Atendemos a personas y empresas con grúa, "
                    + "asistencia en carretera y taller. Un asesor puede prepararte una propuesta a la medida "
                    + "(por ejemplo, para una flotilla). ¿Quieres que te contacte?", MENU_COMERCIAL, null);
            case FACTURAS -> Respuesta.de(facturas(cliente), MENU,
                    new Enlace("Ver mis facturas", contexto + "/cliente/facturas"));
            case FORMAS_PAGO -> Respuesta.de("Puedes pagar tus facturas en línea con tarjeta desde tu portal, en "
                    + "«Mis facturas». Si necesitas otra forma de pago, un asesor te ayuda.", MENU,
                    new Enlace("Ir a pagar", contexto + "/cliente/facturas"));
            case VEHICULOS -> Respuesta.de("Tus vehículos están en la página de inicio del portal; ahí también "
                    + "puedes registrar uno nuevo para reportar más rápido.", MENU,
                    new Enlace("Ver mis vehículos", contexto + "/cliente/inicio"));
            case HORARIO -> Respuesta.de("La asistencia vial funciona las 24 horas, todos los días. Si estás en "
                    + "carretera, reporta el incidente desde tu portal para atenderte cuanto antes.", MENU, null);
            case DESCONOCIDA -> null;
        });
    }

    Respuesta noEntendi() {
        return Respuesta.de("No estoy seguro de haberte entendido. Elige una opción o escríbelo de otra forma:",
                MENU, null);
    }

    // ---------- IA de respaldo ----------

    /** Lo que las reglas no entendieron, con los datos reales del cliente como contexto. */
    Optional<Respuesta> porIA(long cliente, String nombre, String texto, List<SoporteRepository.Mensaje> anteriores,
            String contexto) {
        if (!ia.disponible()) return Optional.empty();
        List<String> historial = new ArrayList<>();
        for (var mensaje : anteriores.subList(Math.max(0, anteriores.size() - 9), Math.max(0, anteriores.size() - 1))) {
            historial.add((mensaje.autor() == Autor.CLIENTE ? "Cliente: " : "Asistente: ") + mensaje.texto());
        }
        String datos = "<datos_cliente>\nNombre: " + nombre
                + "\nÚltimo incidente: " + estadoIncidente(cliente)
                + "\nFacturas: " + facturas(cliente)
                + "\n</datos_cliente>\n<tarifas>\n" + listaTarifas(12) + "\n</tarifas>";
        return ia.responder(datos, historial, texto).map(r -> new Respuesta(r.texto(),
                r.asesor() ? List.of("Hablar con un asesor", "Volver al menú") : MENU,
                null, false, true));
    }

    // ---------- Datos reales ----------

    String estadoIncidente(long cliente) {
        try {
            Incidente ultimo = ultimoIncidente(cliente);
            if (ultimo == null) return "No tienes incidentes registrados. Si necesitas asistencia, elige «Reportar un incidente nuevo».";
            String fecha = ultimo.getFechaReporte() == null ? "" : " del " + FECHA.format(ultimo.getFechaReporte());
            String tipo = ultimo.getTipoEtiqueta() == null ? "" : " (" + ultimo.getTipoEtiqueta() + ")";
            String estado = ultimo.getEstadoEtiqueta() == null ? "en proceso" : ultimo.getEstadoEtiqueta().toLowerCase(Locale.ROOT);
            return "Tu incidente más reciente es el #" + ultimo.getId() + tipo + fecha + " y está " + estado + ".";
        } catch (RuntimeException e) {
            LOGGER.warn("No se pudo consultar el incidente del cliente {} para el bot", cliente, e);
            return "No pude consultar tus incidentes en este momento. Inténtalo de nuevo o habla con un asesor.";
        }
    }

    private Incidente ultimoIncidente(long cliente) {
        return incidentes.listarPorCliente(cliente).stream()
                .max(Comparator.comparing(Incidente::getId, Comparator.nullsFirst(Comparator.naturalOrder())))
                .orElse(null);
    }

    // No hay tiempos medidos en el sistema: se responde con el estado real, sin inventar minutos.
    private String tiempo(long cliente) {
        String base = "El tiempo de llegada depende de tu ubicación y de la unidad disponible más cercana; "
                + "al reportar, la asignamos de inmediato y puedes seguir el avance aquí.";
        try {
            Incidente ultimo = ultimoIncidente(cliente);
            if (ultimo != null && ultimo.getEstadoEtiqueta() != null
                    && !normalizar(ultimo.getEstadoEtiqueta()).matches(".*(cerrad|finaliz|complet|cancel|atendid|resuelt).*")) {
                return "Tu incidente #" + ultimo.getId() + " está " + ultimo.getEstadoEtiqueta().toLowerCase(Locale.ROOT)
                        + ". " + base;
            }
        } catch (RuntimeException e) {
            LOGGER.debug("Sin incidente para el tiempo de llegada", e);
        }
        return base;
    }

    private String facturas(long cliente) {
        try {
            List<FacturacionIncidente> lista = facturacion.listarFacturasPorCliente(cliente);
            List<FacturacionIncidente> pendientes = lista.stream()
                    .filter(f -> f != null && !f.isAnulada() && f.isPendiente()).toList();
            if (pendientes.isEmpty()) {
                return lista.isEmpty() ? "No tienes facturas registradas." : "No tienes facturas pendientes; todo está al día.";
            }
            BigDecimal saldo = pendientes.stream().map(FacturacionIncidente::getSaldoPendiente)
                    .filter(java.util.Objects::nonNull).reduce(BigDecimal.ZERO, BigDecimal::add);
            return "Tienes " + (pendientes.size() == 1 ? "1 factura pendiente" : pendientes.size() + " facturas pendientes")
                    + " por un saldo de " + colones(saldo) + ". Puedes pagarla en línea desde tu portal.";
        } catch (RuntimeException e) {
            LOGGER.warn("No se pudieron consultar las facturas del cliente {} para el bot", cliente, e);
            return "No pude consultar tus facturas en este momento.";
        }
    }

    private List<ConceptoServicio> conceptos() {
        try {
            return servicios.listarConceptosActivos().stream()
                    .filter(c -> c != null && c.getNombreConcepto() != null && c.isPrecioValido()).toList();
        } catch (RuntimeException e) {
            LOGGER.warn("No se pudieron consultar las tarifas para el bot", e);
            return List.of();
        }
    }

    private String listaTarifas(int maximo) {
        List<ConceptoServicio> lista = conceptos();
        if (lista.isEmpty()) return "(sin tarifas disponibles)";
        StringBuilder texto = new StringBuilder();
        lista.stream().limit(maximo).forEach(c -> texto.append("- ").append(c.getNombreConcepto()).append(": ")
                .append(colones(c.getPrecioUnitario())).append('\n'));
        return texto.toString().strip();
    }

    // Si nombra un servicio (p. ej. "grúa"), su tarifa; si no, las principales.
    private String tarifas(String consulta) {
        List<ConceptoServicio> lista = conceptos();
        if (lista.isEmpty()) return "En este momento no tengo las tarifas a mano. Un asesor puede cotizarte de inmediato.";
        List<ConceptoServicio> nombrados = lista.stream().filter(c -> coincide(consulta, c.getNombreConcepto())).toList();
        List<ConceptoServicio> mostrar = nombrados.isEmpty() ? lista.stream().limit(5).toList() : nombrados.stream().limit(3).toList();
        StringBuilder texto = new StringBuilder(nombrados.isEmpty() ? "Estas son algunas tarifas base: " : "La tarifa base es: ");
        for (int i = 0; i < mostrar.size(); i++) {
            ConceptoServicio c = mostrar.get(i);
            texto.append(i == 0 ? "" : "; ").append(c.getNombreConcepto()).append(", ").append(colones(c.getPrecioUnitario()));
        }
        return texto.append(". El total final depende del servicio realizado e impuestos. ¿Quieres una cotización con un asesor?").toString();
    }

    private String serviciosDisponibles(String consulta) {
        List<ConceptoServicio> lista = conceptos();
        if (lista.isEmpty()) return "Ofrecemos grúa, asistencia en carretera y taller. Un asesor te da el detalle.";
        List<ConceptoServicio> nombrados = lista.stream().filter(c -> coincide(consulta, c.getNombreConcepto())).toList();
        if (!nombrados.isEmpty()) return tarifas(consulta);
        String nombres = String.join(", ", lista.stream().limit(6).map(ConceptoServicio::getNombreConcepto)
                .map(n -> n.toLowerCase(Locale.ROOT)).toList());
        return "Ofrecemos, entre otros: " + nombres + ". ¿Te interesa alguno en particular?";
    }

    private static boolean coincide(String consulta, String nombre) {
        for (String palabra : normalizar(nombre).split(" ")) {
            if (palabra.length() >= 4 && contienePalabra(consulta.split(" "), palabra)) return true;
        }
        return false;
    }

    private static String colones(BigDecimal monto) {
        NumberFormat formato = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-CR"));
        formato.setMaximumFractionDigits(0);
        return "₡" + formato.format(monto == null ? BigDecimal.ZERO : monto);
    }
}
