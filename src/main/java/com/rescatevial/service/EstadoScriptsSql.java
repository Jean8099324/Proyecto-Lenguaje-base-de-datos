package com.rescatevial.service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

/**
 * Revisa los scripts de SCRIPTS SQL para las listas ✅/❌ de lo que falta antes de pasar algo simulado a Oracle.
 * Solo lee el texto de los archivos: no dice si ya se compiló en la base de datos.
 * Se usa desde las plantillas: ${@estadoScriptsSql.faltaProcedimiento('FIDE_..._SP')}.
 */
@Service
public class EstadoScriptsSql {
    private static final String CARPETA = "SCRIPTS SQL/";

    /* Archivos donde falta el procedimiento ("" si ya está en ENCABEZADO.SQL y CUERPO.SQL). */
    public String faltaProcedimiento(String nombre) {
        Pattern patron = Pattern.compile("(?:PROCEDURE|FUNCTION)\\s+" + Pattern.quote(nombre) + "\\b", Pattern.CASE_INSENSITIVE);
        List<String> faltan = new ArrayList<>();
        if (!patron.matcher(leer("ENCABEZADO.SQL")).find()) faltan.add("ENCABEZADO.SQL");
        if (!patron.matcher(leer("CUERPO.SQL")).find()) faltan.add("CUERPO.SQL");
        return String.join(" y ", faltan);
    }

    /* true si el procedimiento está en otro script (por ejemplo, un paquete aparte como MODULO_HISTORIAL.sql). */
    public boolean tieneProcedimientoEn(String nombre, String archivo) {
        return Pattern.compile("(?:PROCEDURE|FUNCTION)\\s+" + Pattern.quote(nombre) + "\\b", Pattern.CASE_INSENSITIVE)
                .matcher(leer(archivo)).find();
    }

    /* true si la columna aparece en el CREATE TABLE de la tabla en TABLAS.sql. */
    public boolean tieneColumna(String tabla, String columna) {
        Matcher bloque = Pattern.compile("CREATE\\s+TABLE\\s+(?:\\w+\\.)?" + Pattern.quote(tabla) + "\\s*\\((.*?)\\);",
                Pattern.CASE_INSENSITIVE | Pattern.DOTALL).matcher(leer("TABLAS.sql"));
        if (bloque.find() && Pattern.compile("^\\s*" + Pattern.quote(columna) + "\\b",
                Pattern.CASE_INSENSITIVE | Pattern.MULTILINE).matcher(bloque.group(1)).find()) {
            return true;
        }
        /* También cuenta si se agrega después con ALTER TABLE ... ADD. */
        return Pattern.compile("ALTER\\s+TABLE\\s+(?:\\w+\\.)?" + Pattern.quote(tabla) + "\\s+ADD\\s*\\(?\\s*"
                + Pattern.quote(columna) + "\\b", Pattern.CASE_INSENSITIVE).matcher(leer("TABLAS.sql")).find();
    }

    /* true si TABLAS.sql crea la tabla. */
    public boolean tieneTabla(String tabla) {
        return Pattern.compile("CREATE\\s+TABLE\\s+(?:\\w+\\.)?" + Pattern.quote(tabla) + "\\s*\\(",
                Pattern.CASE_INSENSITIVE).matcher(leer("TABLAS.sql")).find();
    }

    private String leer(String archivo) {
        try (InputStream entrada = new ClassPathResource(CARPETA + archivo).getInputStream()) {
            return new String(entrada.readAllBytes(), StandardCharsets.ISO_8859_1);
        } catch (IOException e) {
            return "";
        }
    }
}
