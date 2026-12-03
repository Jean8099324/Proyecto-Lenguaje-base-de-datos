package com.rescatevial.observacion;

import com.rescatevial.observacion.PresenciaTemporal.Estado;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VigenciaActividadTest {

    private static final Instant INICIO = Instant.parse("2026-12-02T12:00:00Z");

    /** Guarda los avisos de entrada y salida que harían sonar la puerta. */
    private static final class AvisosAnotados extends EventosConexiones {
        final List<String> avisos = new ArrayList<>();

        @Override
        void publicarUsuarios(Set<String> entradas, Set<String> salidas) {
            entradas.forEach(cuenta -> avisos.add("entra " + cuenta));
            salidas.forEach(cuenta -> avisos.add("sale " + cuenta));
        }
    }

    private static Estado estado(PresenciaTemporal presencia, Instant ahora) {
        return presencia.consultar(ahora).getFirst().estado();
    }

    private static void latir(PresenciaTemporal presencia, String pestana, String sesion, long inactivo, Instant ahora) {
        presencia.registrar("usuario", "Usuario de prueba", "UP", true, pestana, sesion, inactivo, ahora);
    }

    @Test
    void pasaAAusenteALosDosMinutosSinActividadYSaleSiDejanDeLlegarLatidos() {
        var avisos = new AvisosAnotados();
        var presencia = new PresenciaTemporal("", avisos);
        latir(presencia, "p1", "s1", 0, INICIO);
        assertEquals(List.of("entra usuario"), avisos.avisos);
        assertEquals(Estado.CONECTADO, estado(presencia, INICIO));

        latir(presencia, "p1", "s1", 119, INICIO.plusSeconds(119));
        assertEquals(Estado.CONECTADO, estado(presencia, INICIO.plusSeconds(119)));
        latir(presencia, "p1", "s1", 120, INICIO.plusSeconds(120));
        assertEquals(Estado.AUSENTE, estado(presencia, INICIO.plusSeconds(120)));
        assertEquals(List.of(new PresenciaTemporal.Administrador("UP", Estado.AUSENTE)),
                presencia.administradoresConectados(INICIO.plusSeconds(120)));
        // Sigue ausente mientras no haya actividad y vuelve a conectado apenas la hay.
        latir(presencia, "p1", "s1", 600, INICIO.plusSeconds(600));
        assertEquals(Estado.AUSENTE, estado(presencia, INICIO.plusSeconds(600)));
        Instant vuelve = INICIO.plusSeconds(601);
        latir(presencia, "p1", "s1", 0, vuelve);
        assertEquals(Estado.CONECTADO, estado(presencia, vuelve));
        assertEquals(List.of("entra usuario"), avisos.avisos);

        // Navegador cerrado de golpe o internet caído: a los 15 s sin latidos sale.
        presencia.revisar(vuelve.plusSeconds(14));
        assertEquals(Estado.CONECTADO, estado(presencia, vuelve.plusSeconds(14)));
        Instant salida = vuelve.plusSeconds(15);
        presencia.revisar(salida);
        assertEquals(List.of("entra usuario", "sale usuario"), avisos.avisos);
        var saliendo = presencia.consultar(salida).getFirst();
        assertTrue(saliendo.conectado());
        assertEquals(Estado.SALIENDO, saliendo.estado());
        assertEquals(Estado.SALIENDO, estado(presencia, salida.plusSeconds(29)));
        assertEquals(Estado.DESCONECTADO, estado(presencia, salida.plusSeconds(30)));
        assertFalse(presencia.consultar(salida.plusSeconds(30)).getFirst().conectado());
        assertTrue(presencia.administradoresConectados(salida.plusSeconds(30)).isEmpty());
        assertTrue(presencia.consultar(vuelve.plusSeconds(86_400)).isEmpty());
    }

    @Test
    void recargarNoEsSalirPeroCerrarLaPestanaOLaSesionSi() {
        var avisos = new AvisosAnotados();
        var presencia = new PresenciaTemporal("", avisos);
        latir(presencia, "p1", "s1", 0, INICIO);
        // Recarga: la pestaña vieja avisa que se cierra y la nueva late antes de 3 s.
        presencia.salirPestana("usuario", "p1", INICIO.plusSeconds(1));
        latir(presencia, "p2", "s1", 0, INICIO.plusSeconds(2));
        presencia.revisar(INICIO.plusSeconds(4));
        assertEquals(Estado.CONECTADO, estado(presencia, INICIO.plusSeconds(4)));
        assertEquals(List.of("entra usuario"), avisos.avisos);

        // Cierra la última pestaña: sale a los 3 s.
        presencia.salirPestana("usuario", "p2", INICIO.plusSeconds(5));
        presencia.revisar(INICIO.plusSeconds(7));
        assertEquals(Estado.CONECTADO, estado(presencia, INICIO.plusSeconds(7)));
        presencia.revisar(INICIO.plusSeconds(8));
        assertEquals(Estado.SALIENDO, estado(presencia, INICIO.plusSeconds(8)));
        assertEquals(List.of("entra usuario", "sale usuario"), avisos.avisos);

        // Vuelve a entrar y cierra sesión: sale en el mismo instante.
        latir(presencia, "p3", "s2", 0, INICIO.plusSeconds(60));
        assertEquals(Estado.CONECTADO, estado(presencia, INICIO.plusSeconds(60)));
        presencia.cerrarSesion("otra", INICIO.plusSeconds(61));
        assertEquals(Estado.CONECTADO, estado(presencia, INICIO.plusSeconds(61)));
        presencia.cerrarSesion("s2", INICIO.plusSeconds(61));
        assertEquals(Estado.SALIENDO, estado(presencia, INICIO.plusSeconds(61)));
        assertEquals(List.of("entra usuario", "sale usuario", "entra usuario", "sale usuario"), avisos.avisos);
    }

    @Test
    void unaConexionSshSeAtenuaYDesapareceSoloTrasDejarDeDetectarse() {
        var ssh = new ConexionesSshTemporales(new EventosConexiones());
        String conexion = "192.0.2.15";
        var muestra = Optional.of(List.of(conexion));
        ssh.actualizar(Optional.of(List.of(conexion, conexion)), INICIO);
        assertEquals(1, ssh.consultar(INICIO).conexiones().size());
        Instant ultimaDeteccion = INICIO.plusSeconds(360);
        ssh.actualizar(muestra, ultimaDeteccion);
        var activa = ssh.consultar(ultimaDeteccion).conexiones().getFirst();
        assertTrue(activa.activa());
        assertFalse(activa.atenuada());

        // El contador empieza cuando se detecta que la conexión se cerró, no en la última detección activa.
        Instant cierre = ultimaDeteccion.plusSeconds(5);
        ssh.actualizar(Optional.of(List.of()), cierre);
        var cerrada = ssh.consultar(cierre).conexiones().getFirst();
        assertFalse(cerrada.activa());
        assertTrue(cerrada.atenuada());
        assertTrue(ssh.consultar(cierre.plusSeconds(29)).conexiones().getFirst().atenuada());
        assertTrue(ssh.consultar(cierre.plusSeconds(30)).conexiones().isEmpty());

        Instant reaparece = cierre.plusSeconds(31);
        ssh.actualizar(muestra, reaparece);
        assertTrue(ssh.consultar(reaparece).conexiones().getFirst().activa());
    }
}
