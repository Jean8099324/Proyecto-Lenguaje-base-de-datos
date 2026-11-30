package com.rescatevial.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

class LimiteSolicitudesTest {
    private Instant ahora = Instant.parse("2026-11-29T10:00:00Z");
    private final Clock reloj = new Clock() {
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return ahora; }
    };

    @Test
    void bloqueaAlSuperarElMaximoYLiberaAlTerminarLaVentana() {
        var limite = new LimiteSolicitudes(3, Duration.ofMinutes(15), reloj);
        assertTrue(limite.permitir("ana@correo.com"));
        assertTrue(limite.permitir("ana@correo.com"));
        assertTrue(limite.permitir("ana@correo.com"));
        assertFalse(limite.permitir("ana@correo.com"));
        assertTrue(limite.permitir("otro@correo.com"), "Cada clave tiene su propio límite.");

        ahora = ahora.plus(Duration.ofMinutes(15));
        assertTrue(limite.permitir("ana@correo.com"));
    }
}
