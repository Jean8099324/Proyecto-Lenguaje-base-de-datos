package com.rescatevial.config;

import java.io.File;
import java.net.Socket;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Inicia BrowserSync (localhost:3000 -> puerto de la app) al ejecutar desde el IDE.
 * No hace nada si la app corre desde un .jar (servidores) o si se desactiva con
 * browsersync.enabled=false. Requiere Node.js (npx) instalado.
 */
@Component
public class BrowserSyncLauncher {

    private static final Logger log = LoggerFactory.getLogger(BrowserSyncLauncher.class);
    private static final int PUERTO = 3000;

    @Value("${browsersync.enabled:true}")
    private boolean habilitado;

    @Value("${server.port:8080}")
    private int puertoApp;

    @EventListener(ApplicationReadyEvent.class)
    public void iniciar() {
        if (!habilitado || ejecutandoDesdeJar()) {
            return;
        }
        boolean windows = System.getProperty("os.name").toLowerCase().contains("win");
        File iniciadorLocal = new File(System.getProperty("user.home"),
                ".rescate-vial/desarrollo-local/Iniciar.ps1");
        if (windows && iniciadorLocal.isFile()) {
            try {
                new ProcessBuilder("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass",
                        "-WindowStyle", "Hidden", "-File", iniciadorLocal.getAbsolutePath(), "-IDE")
                        .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                        .redirectError(ProcessBuilder.Redirect.DISCARD)
                        .start();
                log.info("Entorno En vivo iniciándose en http://localhost:{}", PUERTO);
            } catch (Exception e) {
                log.warn("No se pudo iniciar el entorno En vivo: {}", e.getMessage());
            }
            return;
        }
        if (puertoOcupado()) {
            return;
        }
        List<String> comando = List.of(
                windows ? "npx.cmd" : "npx", "--yes", "browser-sync@3.0.4", "start",
                "--proxy", "localhost:" + puertoApp, "--port", String.valueOf(PUERTO),
                "--no-open", "--no-notify", "--no-ui", "--reload-delay", "300",
                "--files", "target/classes/static/**/*.css", "target/classes/static/**/*.js",
                "target/classes/templates/**/*.html");
        try {
            new ProcessBuilder(comando)
                    .directory(new File(System.getProperty("user.dir")))
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            log.info("BrowserSync iniciándose en http://localhost:{}", PUERTO);
        } catch (Exception e) {
            log.warn("No se pudo iniciar BrowserSync (¿Node.js instalado?): {}", e.getMessage());
        }
    }

    private boolean ejecutandoDesdeJar() {
        String ruta = BrowserSyncLauncher.class.getProtectionDomain().getCodeSource().getLocation().toString();
        return ruta.contains(".jar");
    }

    private boolean puertoOcupado() {
        try (Socket s = new Socket("localhost", PUERTO)) {
            return true;
        } catch (Exception e) {
            return false;
        }
    }
}
