package com.rescatevial.chat;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class NotificacionReparacionService {
    private static final Logger LOGGER = LoggerFactory.getLogger(NotificacionReparacionService.class);
    private final JdbcTemplate jdbc;
    private final SoporteRepository soporte;
    private final TransactionTemplate transaccion;

    public NotificacionReparacionService(JdbcTemplate jdbc, SoporteRepository soporte,
            PlatformTransactionManager gestor) {
        this.jdbc = jdbc;
        this.soporte = soporte;
        this.transaccion = new TransactionTemplate(gestor);
    }

    // Recupera también reparaciones finalizadas antes de instalar esta integración.
    @Scheduled(initialDelay = 5000, fixedDelay = 10000)
    public void revisarReparaciones() {
        try {
            List<Long> pendientes = jdbc.queryForList("""
                    SELECT I.ID_INCIDENTE
                    FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_INCIDENTES_TB I
                    WHERE I.ID_ESTADO = 26
                    AND EXISTS (SELECT 1 FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_HISTORIALES_INCIDENTES_TB H
                        WHERE H.ID_INCIDENTE = I.ID_INCIDENTE AND H.ID_TIPO_EVENTO = 19 AND H.ID_ESTADO = 1)
                    AND NOT EXISTS (SELECT 1 FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_HISTORIALES_INCIDENTES_TB H
                        WHERE H.ID_INCIDENTE = I.ID_INCIDENTE AND H.ID_TIPO_EVENTO = 20 AND H.ID_ESTADO = 1)
                    ORDER BY I.ID_INCIDENTE
                    """, Long.class);
            for (Long id : pendientes) {
                try {
                    transaccion.executeWithoutResult(estado -> notificar(id));
                } catch (RuntimeException error) {
                    LOGGER.warn("Notificación pendiente para incidente {}", id, error);
                }
            }
        } catch (RuntimeException error) {
            LOGGER.warn("No se pudieron consultar las notificaciones de reparación", error);
        }
    }

    private void notificar(long id) {
        // Bloquear el incidente y verificar nuevamente para evitar envíos concurrentes.
        Integer estado = jdbc.queryForObject("""
                SELECT ID_ESTADO FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_INCIDENTES_TB
                WHERE ID_INCIDENTE = ? FOR UPDATE
                """, Integer.class, id);
        if (estado == null || estado != 26)
            return;
        Integer enviados = jdbc.queryForObject("""
                SELECT COUNT(*) FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_HISTORIALES_INCIDENTES_TB
                WHERE ID_INCIDENTE = ? AND ID_TIPO_EVENTO = 20 AND ID_ESTADO = 1
                """, Integer.class, id);
        if (enviados == null || enviados > 0)
            return;
        var datos = jdbc.queryForMap("""
                SELECT I.ID_USUARIO, U.NOMBRE, V.PLACA, T.NOMBRE_TALLER
                FROM PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_INCIDENTES_TB I
                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_USUARIOS_TB U ON U.ID_USUARIO = I.ID_USUARIO
                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_VEHICULOS_TB V ON V.ID_VEHICULO = I.ID_VEHICULO
                JOIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_TALLERES_TB T ON T.ID_TALLER = I.ID_TALLER
                WHERE I.ID_INCIDENTE = ? AND U.ID_ESTADO = 1
                """, id);
        long cliente = ((Number) datos.get("ID_USUARIO")).longValue();
        String nombre = java.util.Objects.toString(datos.get("NOMBRE"), "Cliente");
        String placa = java.util.Objects.toString(datos.get("PLACA"), "sin placa registrada");
        String taller = java.util.Objects.toString(datos.get("NOMBRE_TALLER"), "taller asignado");
        String mensaje = "Vehículo listo para revisión. ¡Hola, " + nombre + "! La reparación de tu vehículo "
                + placa + " (incidente #" + id + ") ha finalizado. Puedes acercarte a " + taller
                + " para revisar los trabajos realizados. Después de confirmar tu conformidad, podrás gestionar el pago y retiro. "
                + "¡Gracias por confiar en Rescate Vial CR!";
        UUID solicitud = UUID.nameUUIDFromBytes(("reparacion-finalizada:" + id).getBytes(StandardCharsets.UTF_8));
        synchronized (soporte) {
            if (soporte.conversacion(cliente) == null) {
                soporte.guardar(cliente, nombre, SoporteRepository.Estado.BOT, null, null);
            }
            soporte.agregar(cliente, SoporteRepository.Autor.BOT, SoporteController.BOT,
                    mensaje, null, null, solicitud);
        }
        jdbc.update("BEGIN PROYECTO_FINAL_RESCATE_VIAL_CR.FIDE_PROYECTO_FINAL_RESCATE_VIAL_CR_PCK."
                + "FIDE_INSERTAR_HISTORIAL_INCIDENTE_SP(?,20,?); END;", id,
                "AVISO DE VEHICULO LISTO REGISTRADO EN CHAT DE SOPORTE. PENDIENTE DE LECTURA DEL CLIENTE.");
    }
}
