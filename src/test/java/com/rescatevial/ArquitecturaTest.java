package com.rescatevial;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Reglas del proyecto: la base de datos solo se usa mediante el paquete PL/SQL. */
class ArquitecturaTest {
    private static final Path FUENTES = Path.of("src/main/java");
    private static final Pattern SQL_DIRECTO = Pattern.compile(
            "\"\\s*(SELECT|INSERT|UPDATE|DELETE|MERGE)\\s", Pattern.CASE_INSENSITIVE);

    @Test
    void ningunaClaseEjecutaSqlDirecto() throws IOException {
        assertEquals(List.of(), archivosQue(texto -> SQL_DIRECTO.matcher(texto).find()),
                "Use los procedimientos del paquete en lugar de SQL directo.");
    }

    @Test
    void soloLosRepositoriosAccedenALaBaseDeDatos() throws IOException {
        assertEquals(List.of(), archivosQue(texto -> texto.contains("SimpleJdbcCall")
                        || texto.contains("prepareCall("))
                        .stream()
                        .filter(ruta -> !ruta.contains("/repository/") && !ruta.contains("/config/"))
                        .toList(),
                "El acceso a datos pertenece a la capa repository.");
    }

    private static List<String> archivosQue(java.util.function.Predicate<String> condicion) throws IOException {
        try (Stream<Path> rutas = Files.walk(FUENTES)) {
            return rutas.filter(ruta -> ruta.toString().endsWith(".java"))
                    .filter(ruta -> {
                        try {
                            return condicion.test(Files.readString(ruta));
                        } catch (IOException e) {
                            throw new java.io.UncheckedIOException(e);
                        }
                    })
                    .map(ruta -> ruta.toString().replace('\\', '/'))
                    .sorted()
                    .toList();
        }
    }
}
