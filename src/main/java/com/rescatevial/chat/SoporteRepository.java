package com.rescatevial.chat;

import jakarta.annotation.PreDestroy;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.h2.mvstore.MVMap;
import org.h2.mvstore.MVStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;

/**
 * Chat de soporte de los clientes: una conversación por cliente con el bot y,
 * si lo pide, con los asesores
 * (administradores y despacho). Se guarda igual que el chat interno; se moverá
 * a Oracle junto con él.
 */
@Repository
class SoporteRepository {

    enum Autor {
        CLIENTE, BOT, ASESOR
    }

    /**
     * BOT: atiende el bot. ESPERA: pidió asesor. ASESOR: un asesor respondió.
     * ATENDIDO: se dio por resuelto.
     */
    enum Estado {
        BOT, ESPERA, ASESOR, ATENDIDO
    }

    private final MVStore almacen;
    // id → {cliente, autor, nombre del autor, texto, instante, opciones "1|2|3",
    // texto del enlace, url del enlace}
    private final MVMap<Long, String[]> mensajes;
    // cliente → {nombre del cliente, estado, id del asesor, nombre del asesor}
    private final MVMap<Long, String[]> conversaciones;
    // cliente/id → id: los mensajes de cada cliente en orden.
    private final MVMap<String, Long> indice;
    private final MVMap<String, Long> solicitudes;
    // "c/cliente" → último leído por el cliente; "<asesor>/cliente" → último leído
    // por ese asesor.
    private final MVMap<String, Long> leidos;
    private final MVMap<String, Long> contadores;
    private final MVMap<String, long[]> usoIA;

    SoporteRepository(@Value("${rescatevial.chat.archivo:}") String ruta) {
        var configuracion = new MVStore.Builder().autoCommitDisabled();
        if (!ruta.isBlank()) {
            configuracion.fileName(Path.of(ruta + "-soporte.mv.db").toAbsolutePath().toString());
        }
        almacen = configuracion.open();
        mensajes = almacen.openMap("mensajes");
        conversaciones = almacen.openMap("conversaciones");
        indice = almacen.openMap("indice");
        solicitudes = almacen.openMap("solicitudes");
        leidos = almacen.openMap("leidos");
        contadores = almacen.openMap("contadores");
        usoIA = almacen.openMap("usoIA");
    }

    synchronized Conversacion conversacion(long cliente) {
        String[] datos = conversaciones.get(cliente);
        if (datos == null)
            return null;
        return new Conversacion(cliente, datos[0], Estado.valueOf(datos[1]),
                datos[2].isEmpty() ? null : Long.valueOf(datos[2]), datos[3]);
    }

    synchronized void guardar(long cliente, String nombre, Estado estado, Long asesor, String nombreAsesor) {
        conversaciones.put(cliente, new String[] { nombre, estado.name(), asesor == null ? "" : asesor.toString(),
                nombreAsesor == null ? "" : nombreAsesor });
        almacen.commit();
    }

    /**
     * Agrega un mensaje; con la misma solicitud repetida (reintento) no se duplica
     * y devuelve false.
     */
    synchronized boolean agregar(long cliente, Autor autor, String nombre, String texto, List<String> opciones,
            Enlace enlace, UUID solicitud) {
        String clave = solicitud == null ? null : cliente + "/" + autor + "/" + solicitud;
        if (clave != null && solicitudes.containsKey(clave))
            return false;
        long id = contadores.getOrDefault("mensajes", 0L) + 1;
        contadores.put("mensajes", id);
        mensajes.put(id, new String[] { Long.toString(cliente), autor.name(), nombre, texto, Instant.now().toString(),
                opciones == null ? "" : String.join("|", opciones),
                enlace == null ? "" : enlace.texto(), enlace == null ? "" : enlace.url() });
        indice.put(segmento(cliente) + segmento(id), id);
        if (clave != null)
            solicitudes.put(clave, id);
        almacen.commit();
        return true;
    }

    synchronized List<Mensaje> mensajes(long cliente) {
        String prefijo = segmento(cliente);
        List<Mensaje> lista = new ArrayList<>();
        for (String clave = indice.ceilingKey(prefijo); clave != null
                && clave.startsWith(prefijo); clave = indice.higherKey(clave)) {
            long id = indice.get(clave);
            lista.add(mensaje(id, mensajes.get(id)));
        }
        return lista;
    }

    /**
     * Conversaciones que pidieron asesor (en espera, atendiéndose o ya atendidas),
     * la más reciente primero.
     */
    synchronized List<Resumen> paraAsesores(long asesor) {
        List<Resumen> lista = new ArrayList<>();
        conversaciones.forEach((cliente, datos) -> {
            Estado estado = Estado.valueOf(datos[1]);
            if (estado == Estado.BOT)
                return;
            Mensaje ultimo = ultimo(cliente);
            if (ultimo == null)
                return;
            lista.add(new Resumen(cliente, datos[0], estado, datos[3], ultimo.texto(), ultimo.autor(), ultimo.id(),
                    sinLeer(asesor + "/" + cliente, cliente, Autor.CLIENTE)));
        });
        lista.sort(Comparator.comparingLong((Resumen item) -> item.ultimoId()).reversed());
        return lista;
    }

    /**
     * Para el aviso del cliente: último mensaje y cuántos de bot o asesor no ha
     * visto.
     */
    synchronized int sinLeerCliente(long cliente) {
        return sinLeer("c/" + cliente, cliente, null);
    }

    synchronized long ultimoId(long cliente) {
        Mensaje ultimo = ultimo(cliente);
        return ultimo == null ? 0 : ultimo.id();
    }

    synchronized void marcarLeido(String lector, long cliente) {
        long ultimo = ultimoId(cliente);
        if (ultimo > leidos.getOrDefault(lector + "/" + cliente, 0L)) {
            leidos.put(lector + "/" + cliente, ultimo);
            almacen.commit();
        }
    }

    /**
     * Clientes cuyo último mensaje es anterior al límite: su chat cumplió las 24
     * horas.
     */
    synchronized List<Long> vencidas(Instant limite) {
        List<Long> lista = new ArrayList<>();
        for (Long cliente : conversaciones.keySet()) {
            Mensaje ultimo = ultimo(cliente);
            // Conservar los avisos de reparación no leídos hasta que el cliente los revise.
            long leido = leidos.getOrDefault("c/" + cliente, 0L);
            if (mensajes(cliente).stream().anyMatch(m -> m.id() > leido && m.autor() == Autor.BOT
                    && m.texto().startsWith("Vehículo listo para revisión.")))
                continue;
            if (ultimo == null || Instant.parse(ultimo.enviado()).isBefore(limite))
                lista.add(cliente);
        }
        return lista;
    }

    synchronized void borrar(long cliente) {
        String prefijo = segmento(cliente);
        List<String> claves = new ArrayList<>();
        for (String clave = indice.ceilingKey(prefijo); clave != null
                && clave.startsWith(prefijo); clave = indice.higherKey(clave)) {
            claves.add(clave);
        }
        for (String clave : claves) {
            mensajes.remove(indice.remove(clave));
        }
        conversaciones.remove(cliente);
        // El iterador de MVMap no permite quitar: se juntan las claves y luego se
        // borran.
        new ArrayList<>(solicitudes.keySet()).stream().filter(clave -> clave.startsWith(cliente + "/"))
                .forEach(solicitudes::remove);
        new ArrayList<>(leidos.keySet()).stream().filter(clave -> clave.endsWith("/" + cliente))
                .forEach(leidos::remove);
        almacen.commit();
    }

    // Mensajes posteriores al último leído; autor null = todo lo que no escribió el
    // cliente.
    private int sinLeer(String lector, long cliente, Autor autor) {
        long leido = leidos.getOrDefault(lector, 0L);
        String prefijo = segmento(cliente);
        int cuenta = 0;
        for (String clave = indice.higherKey(prefijo + segmento(leido)); clave != null
                && clave.startsWith(prefijo); clave = indice.higherKey(clave)) {
            String quien = mensajes.get(indice.get(clave))[1];
            if (autor == null ? !Autor.CLIENTE.name().equals(quien) : autor.name().equals(quien))
                cuenta++;
        }
        return cuenta;
    }

    private Mensaje ultimo(long cliente) {
        String prefijo = segmento(cliente);
        String clave = indice.lowerKey(prefijo + ':');
        if (clave == null || !clave.startsWith(prefijo))
            return null;
        long id = indice.get(clave);
        return mensaje(id, mensajes.get(id));
    }

    private static Mensaje mensaje(long id, String[] datos) {
        List<String> opciones = datos[5].isEmpty() ? List.of() : List.of(datos[5].split("\\|"));
        Enlace enlace = datos[6].isEmpty() ? null : new Enlace(datos[6], datos[7]);
        return new Mensaje(id, Autor.valueOf(datos[1]), datos[2], datos[3], datos[4], opciones, enlace);
    }

    private static String segmento(long id) {
        String valor = Long.toString(id);
        return "0".repeat(19 - valor.length()) + valor + '/';
    }

    // Uso del asistente por hora (aaaa-mm-ddThh, zona de Costa Rica): {llamadas IA,
    // entrada, salida, caché leída, caché escrita,
    // milisegundos de espera acumulados, respuestas resueltas por reglas sin IA,
    // costo en millonésimas de dólar}. Histórico: no se borra con los chats.
    static final int LLAMADAS = 0, ENTRADA = 1, SALIDA = 2, CACHE_LEIDA = 3, CACHE_ESCRITA = 4, MILISEGUNDOS = 5,
            REGLAS = 6, COSTO_MICRO = 7;

    synchronized void sumarUsoIA(long entrada, long salida, long cacheLeida, long cacheEscrita, long milisegundos,
            long costoMicro) {
        String hora = ahora();
        long[] dia = franja(hora);
        dia[LLAMADAS]++;
        dia[ENTRADA] += entrada;
        dia[SALIDA] += salida;
        dia[CACHE_LEIDA] += cacheLeida;
        dia[CACHE_ESCRITA] += cacheEscrita;
        dia[MILISEGUNDOS] += milisegundos;
        dia[COSTO_MICRO] += costoMicro;
        usoIA.put(hora, dia);
    }

    synchronized void contarRespuestaReglas() {
        String hora = ahora();
        long[] dia = franja(hora);
        dia[REGLAS]++;
        usoIA.put(hora, dia);
    }

    /** Hora (aaaa-mm-ddThh) → contadores de esa hora, en orden. */
    synchronized java.util.SortedMap<String, long[]> usoIAPorHora() {
        var copia = new java.util.TreeMap<String, long[]>();
        usoIA.forEach((fecha, datos) -> copia.put(fecha, datos.clone()));
        return copia;
    }

    private long[] franja(String fecha) {
        long[] guardado = usoIA.get(fecha);
        long[] dia = new long[COSTO_MICRO + 1];
        if (guardado != null)
            System.arraycopy(guardado, 0, dia, 0, Math.min(guardado.length, dia.length));
        return dia;
    }

    private static String ahora() {
        return java.time.LocalDateTime.now(java.time.ZoneId.of("America/Costa_Rica")).toString().substring(0, 13);
    }

    @PreDestroy
    synchronized void cerrar() {
        almacen.close();
    }

    record Conversacion(long cliente, String nombre, Estado estado, Long asesor, String nombreAsesor) {
    }

    record Enlace(String texto, String url) {
    }

    record Mensaje(long id, Autor autor, String nombre, String texto, String enviado, List<String> opciones,
            Enlace enlace) {
    }

    record Resumen(long cliente, String nombre, Estado estado, String asesor, String ultimoMensaje, Autor ultimoAutor,
            long ultimoId, int sinLeer) {
    }
}
