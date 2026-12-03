package com.rescatevial.observacion;

import java.time.Duration;
import java.time.Instant;

enum VigenciaActividad {
    RECIENTE, ATENUADA, VENCIDA;

    private static final Duration ATENUAR_SSH = Duration.ZERO;
    private static final Duration VENCER_SSH = Duration.ofSeconds(30);

    static VigenciaActividad desdeSsh(Instant ultimaDeteccion, Instant ahora) {
        return calcular(ultimaDeteccion, ahora, ATENUAR_SSH, VENCER_SSH);
    }

    private static VigenciaActividad calcular(Instant ultimaActividad, Instant ahora,
            Duration atenuar, Duration vencer) {
        Duration transcurrido = Duration.between(ultimaActividad, ahora);
        if (transcurrido.compareTo(atenuar) < 0) {
            return RECIENTE;
        }
        return transcurrido.compareTo(vencer) < 0 ? ATENUADA : VENCIDA;
    }
}
