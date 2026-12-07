package com.rescatevial.chat;

import jakarta.annotation.PreDestroy;
import java.io.Serializable;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.h2.mvstore.MVMap;
import org.h2.mvstore.MVStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Repository;

@Repository
class ChatRepository {

    private final MVStore almacen;
    private final MVMap<Long, String[]> mensajes;
    private final MVMap<String, Long> participantes;
    private final MVMap<String, Long> solicitudes;
    // Guarda el último id usado, para no repetir ids aunque se borren los mensajes más recientes.
    private final MVMap<String, Long> contadores;
    // Último mensaje leído por cada usuario en cada conversación (usuario/contacto → id): da los no leídos.
    private final MVMap<String, Long> leidos;
    // Mensajes de voz: bytes de la grabación por id de mensaje (el tipo va en el campo 7 del mensaje).
    private final MVMap<Long, byte[]> audios;

    ChatRepository(@Value("${rescatevial.chat.archivo:}") String ruta) {
        var configuracion = new MVStore.Builder().autoCommitDisabled();
        if (!ruta.isBlank()) {
            configuracion.fileName(Path.of(ruta + ".mv.db").toAbsolutePath().toString());
        }
        almacen = configuracion.open();
        mensajes = almacen.openMap("mensajes");
        participantes = almacen.openMap("participantes");
        solicitudes = almacen.openMap("solicitudes");
        contadores = almacen.openMap("contadores");
        leidos = almacen.openMap("leidos");
        audios = almacen.openMap("audios");
    }

    synchronized List<Conversacion> bandeja(long usuario) {
        String prefijo = segmento(usuario);
        List<Conversacion> bandeja = new ArrayList<>();
        String entrada = participantes.ceilingKey(prefijo);
        while (entrada != null && entrada.startsWith(prefijo)) {
            String grupo = entrada.substring(0, 40);
            String ultima = participantes.lowerKey(grupo + ':');
            long id = participantes.get(ultima);
            String[] mensaje = mensajes.get(id);
            boolean propio = mensaje[0].equals(Long.toString(usuario));
            long contacto = Long.parseLong(grupo.substring(20, 39));
            bandeja.add(new Conversacion(contacto, propio ? mensaje[3] : mensaje[1], mensaje[4], id, !propio,
                    esZumbido(mensaje), sinLeer(usuario, grupo)));
            entrada = participantes.ceilingKey(grupo + ':');
        }
        bandeja.sort(Comparator.comparingLong((Conversacion item) -> item.ultimoId()).reversed());
        return bandeja;
    }

    // Mensajes recibidos después del último leído en esta conversación.
    private int sinLeer(long usuario, String grupo) {
        long leido = leidos.getOrDefault(grupo, 0L);
        int cuenta = 0;
        String propio = Long.toString(usuario);
        for (String clave = participantes.higherKey(grupo + segmento(leido)); clave != null && clave.startsWith(grupo);
                clave = participantes.higherKey(clave)) {
            String[] mensaje = mensajes.get(participantes.get(clave));
            if (mensaje != null && !mensaje[0].equals(propio)) cuenta++;
        }
        return cuenta;
    }

    /** El usuario vio la conversación hasta este mensaje. */
    synchronized void marcarLeido(long usuario, long contacto, long hasta) {
        String grupo = segmento(usuario) + segmento(contacto);
        if (hasta <= leidos.getOrDefault(grupo, 0L)) return;
        leidos.put(grupo, hasta);
        almacen.commit();
    }

    synchronized List<Mensaje> mensajes(long usuario, long contacto, long antes) {
        if (contacto < 1 || antes < 1) {
            return List.of();
        }
        String prefijo = segmento(usuario) + segmento(contacto);
        String clave = participantes.lowerKey(prefijo + segmento(antes));
        List<Mensaje> recientes = new ArrayList<>();
        while (recientes.size() < 50 && clave != null && clave.startsWith(prefijo)) {
            long id = participantes.get(clave);
            String[] mensaje = mensajes.get(id);
            recientes.add(new Mensaje(id, mensaje[0].equals(Long.toString(usuario)), mensaje[4], mensaje[5], esZumbido(mensaje),
                    esAudio(mensaje)));
            clave = participantes.lowerKey(clave);
        }
        return recientes.reversed();
    }

    synchronized void enviar(Contacto remitente, Contacto destino, String texto, UUID solicitud, boolean zumbido) {
        enviar(remitente, destino, texto, solicitud, zumbido, null, null);
    }

    synchronized void enviar(Contacto remitente, Contacto destino, String texto, UUID solicitud, boolean zumbido,
            String tipoAudio, byte[] audio) {
        String clave = remitente.id() + "/" + solicitud;
        Long anterior = solicitudes.get(clave);
        if (anterior != null) {
            String[] mensaje = mensajes.get(anterior);
            if (!mensaje[2].equals(Long.toString(destino.id())) || !mensaje[4].equals(texto) || esZumbido(mensaje) != zumbido
                    || esAudio(mensaje) != (audio != null)) {
                throw new DuplicateKeyException("La solicitud ya identifica otro mensaje.");
            }
            return;
        }

        Long ultimo = mensajes.lastKey();
        Long registrado = contadores.get("mensajes");
        long id = Math.incrementExact(Math.max(ultimo == null ? 0 : ultimo, registrado == null ? 0 : registrado));
        try {
            contadores.put("mensajes", id);
            mensajes.put(id, new String[] {Long.toString(remitente.id()), remitente.nombre(),
                    Long.toString(destino.id()), destino.nombre(), texto, Instant.now().toString(), Boolean.toString(zumbido),
                    audio == null ? "" : tipoAudio});
            if (audio != null) audios.put(id, audio);
            participantes.put(segmento(remitente.id()) + segmento(destino.id()) + segmento(id), id);
            participantes.put(segmento(destino.id()) + segmento(remitente.id()) + segmento(id), id);
            solicitudes.put(clave, id);
            almacen.commit();
            almacen.sync();
        } catch (RuntimeException e) {
            almacen.rollback();
            throw e;
        }
    }

    /** Conversación completa, de la más antigua a la más reciente, para respaldarla. */
    synchronized List<Linea> conversacion(long usuario, long contacto) {
        String prefijo = segmento(usuario) + segmento(contacto);
        List<Linea> lineas = new ArrayList<>();
        for (String clave = participantes.ceilingKey(prefijo); clave != null && clave.startsWith(prefijo);
                clave = participantes.higherKey(clave)) {
            String[] mensaje = mensajes.get(participantes.get(clave));
            lineas.add(new Linea(mensaje[0].equals(Long.toString(usuario)), mensaje[1], mensaje[3], mensaje[4],
                    mensaje[5], esZumbido(mensaje)));
        }
        return lineas;
    }

    /**
     * Borra la conversación solo para este usuario; el otro participante conserva la suya.
     * Cada mensaje se elimina del todo cuando ya ninguno de los dos lo tiene.
     */
    synchronized void borrar(long usuario, long contacto) {
        String prefijo = segmento(usuario) + segmento(contacto);
        List<String> claves = new ArrayList<>();
        for (String clave = participantes.ceilingKey(prefijo); clave != null && clave.startsWith(prefijo);
                clave = participantes.higherKey(clave)) {
            claves.add(clave);
        }
        if (claves.isEmpty()) {
            return;
        }
        try {
            leidos.remove(prefijo);
            Set<Long> eliminados = new HashSet<>();
            for (String clave : claves) {
                long id = participantes.remove(clave);
                if (!participantes.containsKey(segmento(contacto) + segmento(usuario) + segmento(id))) {
                    mensajes.remove(id);
                    audios.remove(id);
                    eliminados.add(id);
                }
            }
            if (!eliminados.isEmpty()) {
                List<String> solicitudesBorradas = new ArrayList<>();
                solicitudes.forEach((clave, id) -> {
                    if (eliminados.contains(id)) solicitudesBorradas.add(clave);
                });
                solicitudesBorradas.forEach(solicitudes::remove);
            }
            almacen.commit();
            almacen.sync();
        } catch (RuntimeException e) {
            almacen.rollback();
            throw e;
        }
    }

    /** Conversaciones (de cada usuario) cuyo último mensaje es anterior al límite: ya cumplieron sus 24 horas. */
    synchronized List<Vencida> vencidas(Instant limite) {
        List<Vencida> vencidas = new ArrayList<>();
        String entrada = participantes.firstKey();
        while (entrada != null) {
            String grupo = entrada.substring(0, 40);
            String ultima = participantes.lowerKey(grupo + ':');
            String[] mensaje = mensajes.get(participantes.get(ultima));
            if (mensaje != null && Instant.parse(mensaje[5]).isBefore(limite)) {
                vencidas.add(new Vencida(Long.parseLong(grupo.substring(0, 19)), Long.parseLong(grupo.substring(20, 39))));
            }
            entrada = participantes.ceilingKey(grupo + ':');
        }
        return vencidas;
    }

    /** Grabación de un mensaje de voz, solo si el usuario todavía tiene ese mensaje en su conversación. */
    synchronized Audio audio(long usuario, long id) {
        String[] mensaje = mensajes.get(id);
        if (mensaje == null || !esAudio(mensaje)) return null;
        String propio = Long.toString(usuario);
        String otro = mensaje[0].equals(propio) ? mensaje[2] : mensaje[2].equals(propio) ? mensaje[0] : null;
        if (otro == null || !participantes.containsKey(segmento(usuario) + segmento(Long.parseLong(otro)) + segmento(id))) {
            return null;
        }
        byte[] datos = audios.get(id);
        return datos == null ? null : new Audio(mensaje[7], datos);
    }

    private static boolean esAudio(String[] mensaje) {
        return mensaje.length > 7 && !mensaje[7].isEmpty();
    }

    private static boolean esZumbido(String[] mensaje) {
        return mensaje.length > 6 && Boolean.parseBoolean(mensaje[6]);
    }

    // El mismo ancho mantiene los identificadores numéricos en orden dentro del índice.
    private static String segmento(long id) {
        String valor = Long.toString(id);
        return "0".repeat(19 - valor.length()) + valor + '/';
    }

    @PreDestroy
    synchronized void cerrar() {
        almacen.close();
    }

    record Contacto(long id, String nombre) implements Serializable {}
    record Conversacion(long contacto, String nombre, String ultimoMensaje, long ultimoId, boolean recibido, boolean zumbido,
                        int sinLeer) {}
    record Mensaje(long id, boolean propio, String texto, String enviado, boolean zumbido, boolean audio) {}
    record Audio(String tipo, byte[] datos) {}
    record Vencida(long usuario, long contacto) {}
    record Linea(boolean propio, String remitente, String destinatario, String texto, String enviado, boolean zumbido) {}
}
