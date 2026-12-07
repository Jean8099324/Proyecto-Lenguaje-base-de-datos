package com.rescatevial.service;

import java.time.LocalDate;
import java.util.Optional;
import java.util.Set;

/**
 * Acciones del técnico sobre su asignación.
 * Implementación real: TecnicoAtencionRepository (Oracle).
 * Implementación simulada: TecnicoAtencionSimulada (memoria de la aplicación).
 * Se elige con rescatevial.inspecciones.real (false por defecto: simulada).
 */
public interface TecnicoAtencion {

    /* Tarifa de la unidad técnica (tipo 3) copiada de Oracle; la real la da FIDE_OBTENER_TARIFA_POR_TIPO_UNIDAD_SP. */
    long KM_INCLUIDOS = 10;
    long PRECIO_KILOMETRO = 600;

    /* Iniciar = Salir: el técnico elige la unidad con la que sale hacia el incidente. */
    void registrarSalida(Long incidente, Long responsable, Long unidad, Long kilometrajeInicial);

    /* Última unidad que usó el técnico, para sugerirla al iniciar. */
    Optional<Long> ultimaUnidad(Long responsable);

    /* Unidades ocupadas por salidas que Oracle todavía no conoce (solo en simulación). */
    Set<Long> unidadesEnUso();

    Optional<SalidaUnidad> salida(Long incidente);

    void registrarLlegada(Long incidente, Long responsable, Long kilometrajeFinal);

    Optional<LlegadaUnidad> llegada(Long incidente);

    /*
     * Finalizar la inspección: hallazgos, resultado A/B/C/D y taller (C y D).
     * En D el caso entra a la bolsa de servicios de grúa (ServicioGrua.solicitar).
     * La unidad técnica queda libre y el técnico puede iniciar el siguiente de su orden.
     */
    void finalizar(Long incidente, Long responsable, Finalizacion datos);

    Optional<InspeccionFinalizada> finalizacion(Long incidente);

    /* Datos que envía el inspector al finalizar. */
    /* kilometrajeFinal: odómetro de llegada; solo se pide aquí si la llegada ya no está en memoria (Oracle lo guarda al finalizar). */
    /* solicitarGrua: en D, false cuando no hay grúas disponibles (el caso pasa a servicio al cliente, no a la bolsa). */
    record Finalizacion(String hallazgos, String resultado, Long taller, Long kilometrajeFinal, boolean solicitarGrua) {
        public Finalizacion(String hallazgos, String resultado, Long taller, Long kilometrajeFinal) {
            this(hallazgos, resultado, taller, kilometrajeFinal, true);
        }

        public Finalizacion(String hallazgos, String resultado, Long taller) {
            this(hallazgos, resultado, taller, null, true);
        }
    }

    record InspeccionFinalizada(Long incidente, String hallazgos, String resultado, Long taller,
            LocalDate fecha, String hora, boolean simulada) {

        /* Estado al que pasa el incidente (Oracle: 6 → 13; C → 17; D sigue en 13 hasta que un operador lo toma). */
        public long estado() {
            return "C".equals(resultado) ? 17L : 13L;
        }

        public String etiquetaEstado() {
            return switch (resultado) {
                case "C" -> "CLIENTE TRASLADANDO VEHÍCULO";
                case "D" -> "ESPERANDO GRÚA";
                default -> "INSPECCIÓN FINALIZADA";
            };
        }

        public String etiquetaResultado() {
            return etiquetaResultado(resultado);
        }

        public static String etiquetaResultado(String resultado) {
            return switch (resultado) {
                case "A" -> "A · Resuelto en el sitio";
                case "B" -> "B · No resuelto, paga solo la inspección";
                case "C" -> "C · El cliente va al taller por sus medios";
                case "D" -> "D · Requiere grúa";
                default -> resultado;
            };
        }
    }

    record LlegadaUnidad(Long kilometrajeFinal, long kmRecorridos, long kmAdicionales,
            long montoPendiente, LocalDate fecha, String hora, boolean simulada) {}

    record SalidaUnidad(Long responsable, Long unidad, Long kilometrajeInicial, LocalDate fecha, String hora, boolean simulada) {}
}
