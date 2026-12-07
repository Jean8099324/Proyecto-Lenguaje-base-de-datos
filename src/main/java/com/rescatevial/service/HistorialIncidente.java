package com.rescatevial.service;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Historial de eventos del incidente: solo se agregan eventos, nunca se corrigen ni se borran.
 * Implementación real: HistorialIncidenteRepository (FIDE_OBTENER_EVENTOS_INCIDENTE_SP; en Oracle
 * cada procedimiento del módulo agrega su propio evento).
 * Implementación simulada: HistorialIncidenteSimulado (memoria de la aplicación).
 */
public interface HistorialIncidente {

    /** Agrega un evento. El usuario y la hora los pone el sistema, no quien llama. */
    void registrar(Long incidente, String tipo, String detalle);

    /** Eventos del incidente, del más reciente al más antiguo. */
    List<Evento> eventos(Long incidente);

    record Evento(LocalDateTime fecha, String tipo, String detalle, String usuario, boolean simulado) {
        public String titulo() {
            return switch (tipo) {
                case "ASIGNADO" -> "Técnico asignado";
                case "INICIADO" -> "Atención iniciada";
                case "LLEGADA" -> "Llegada al sitio";
                case "FINALIZADO" -> "Inspección finalizada";
                case "GRUA_ASIGNADA" -> "Grúa asignada";
                case "SIN_GRUA" -> "Sin operador de grúa";
                case "SOLICITUD_GRUA" -> "Esperando grúa";
                case "OPERADOR_ASIGNADO" -> "Servicio de grúa tomado";
                case "GRUA_SALIDA" -> "Grúa en camino";
                case "GRUA_LLEGADA" -> "Grúa en el sitio";
                case "VEHICULO_CARGADO" -> "Vehículo cargado";
                case "ENTREGA_TALLER" -> "Entregado en el taller";
                // Oracle: NOMBRE_TIPO_EVENTO de FIDE_TIPOS_EVENTOS_INCIDENTES_TB ("UNIDAD ASIGNADA" -> "Unidad asignada").
                default -> tipo.isBlank() ? "Evento"
                        : tipo.substring(0, 1).toUpperCase() + tipo.substring(1).toLowerCase().replace('_', ' ');
            };
        }

        public String icono() {
            return switch (tipo) {
                case "ASIGNADO" -> "bi-person-check";
                case "INICIADO" -> "bi-truck";
                case "LLEGADA" -> "bi-geo-alt-fill";
                case "FINALIZADO" -> "bi-clipboard2-check";
                case "GRUA_ASIGNADA" -> "bi-truck-flatbed";
                case "SIN_GRUA" -> "bi-exclamation-triangle";
                case "SOLICITUD_GRUA" -> "bi-inbox";
                case "OPERADOR_ASIGNADO" -> "bi-person-gear";
                case "GRUA_SALIDA" -> "bi-truck-flatbed";
                case "GRUA_LLEGADA" -> "bi-geo-alt-fill";
                case "VEHICULO_CARGADO" -> "bi-box-arrow-in-up";
                case "ENTREGA_TALLER" -> "bi-tools";
                case "INCIDENTE REPORTADO" -> "bi-flag";
                case "UNIDAD ASIGNADA" -> "bi-person-check";
                case "DESPLAZAMIENTO INICIADO" -> "bi-truck";
                case "LLEGADA AL INCIDENTE" -> "bi-geo-alt-fill";
                case "INSPECCION FINALIZADA" -> "bi-clipboard2-check";
                case "SERVICIO REALIZADO", "VEHICULO RECIBIDO EN TALLER" -> "bi-tools";
                case "INCIDENTE FINALIZADO", "VEHICULO ENTREGADO" -> "bi-check-circle";
                case "INCIDENTE CANCELADO", "PROFORMA RECHAZADA" -> "bi-x-circle";
                case "DIAGNOSTICO INICIADO", "DIAGNOSTICO FINALIZADO" -> "bi-search";
                case "PROFORMA GENERADA", "PROFORMA ENVIADA AL CLIENTE", "PROFORMA APROBADA" -> "bi-file-earmark-text";
                case "PAGO COMPLETO CONFIRMADO" -> "bi-cash-coin";
                case "REPARACION PROGRAMADA", "REPARACION INICIADA", "REPARACION FINALIZADA" -> "bi-wrench";
                case "CLIENTE NOTIFICADO PARA RETIRO" -> "bi-bell";
                default -> "bi-dot";
            };
        }
    }
}
