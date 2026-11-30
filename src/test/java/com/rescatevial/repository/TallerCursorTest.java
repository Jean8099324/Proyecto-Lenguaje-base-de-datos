package com.rescatevial.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.*;
import java.nio.file.*;
import java.util.regex.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.SqlParameter;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TallerCursorTest {
    @Test void listadoDeTalleresFuncionaConNombresSinIdsGeograficosNiEstado() throws Exception {
        Map<String, Object> columnas = new HashMap<>();
        columnas.put("ID_TALLER", 4L);
        columnas.put("NOMBRE_TALLER", "Central");
        columnas.put("HORARIO_TALLER", null);
        columnas.put("OTRAS_SENAS", null);
        columnas.put("NOMBRE_PROVINCIA", "Heredia");
        columnas.put("NOMBRE_CANTON", "Belén");
        columnas.put("NOMBRE_DISTRITO", "La Ribera");
        columnas.put("NOMBRE_ESTADO", "INACTIVO");
        ResultSet rs = cursor(columnas);
        var t = TallerRepository.mapListado(rs);
        assertFalse(t.isActivo());
        assertNull(t.getIdProvincia());
        assertNull(t.getIdEstado());
        assertEquals("Heredia, Belén, La Ribera", t.getUbicacion());
        columnas.put("NOMBRE_ESTADO", "ACTIVO");
        assertTrue(TallerRepository.mapListado(rs).isActivo());
    }

    @Test void resuelveIdentificadoresPorNombreDesdeLosCatalogos() {
        List<Map<String, Object>> provincias = List.of(
                Map.of("ID_PROVINCIA", 1, "NOMBRE_PROVINCIA", "San José"),
                Map.of("ID_PROVINCIA", 4, "NOMBRE_PROVINCIA", "Heredia "));
        assertEquals(4L, TallerRepository.buscarId(provincias, "ID_PROVINCIA", "NOMBRE_PROVINCIA", "heredia"));
        assertNull(TallerRepository.buscarId(provincias, "ID_PROVINCIA", "NOMBRE_PROVINCIA", "Limón"));
        assertNull(TallerRepository.buscarId(provincias, "ID_PROVINCIA", "NOMBRE_PROVINCIA", null));
    }

    @Test void listadoDeIncidentesNoExigeIdTaller() throws Exception {
        Map<String, Object> columnas = new HashMap<>();
        columnas.put("ID_INCIDENTE", 5L);
        for (String nombre : List.of("NOMBRE_TALLER", "PLACA", "FECHA_REPORTE", "HORA_REPORTE",
                "DETALLES_INCIDENTE", "NOMBRE_TIPO_INCIDENTE", "NOMBRE_PRIORIDAD", "NOMBRE_ESTADO",
                "NOMBRE_PROVINCIA", "NOMBRE_CANTON", "NOMBRE_DISTRITO", "OTRAS_SENAS"))
            columnas.put(nombre, null);
        columnas.put("NOMBRE_TALLER", "Central");
        var method = IncidenteRepository.class.getDeclaredMethod("mapIncidenteListado", ResultSet.class);
        method.setAccessible(true);
        var incidente = (com.rescatevial.domain.Incidente) method.invoke(null, cursor(columnas));
        assertEquals("Central", incidente.getNombreTaller());
        assertNull(incidente.getIdTaller());
    }

    @Test void ordenDeParametrosCoincideConLosProcedimientosActuales() throws Exception {
        String cuerpo = Files.readString(Path.of("src/main/resources/SCRIPTS SQL/CUERPO.SQL"));
        var method = IncidenteRepository.class.getDeclaredMethod("incidentParameters", boolean.class);
        method.setAccessible(true);
        for (boolean modificar : List.of(false, true)) {
            String nombre = modificar ? "FIDE_MODIFICAR_INCIDENTES_SP" : "FIDE_INSERTAR_INCIDENTES_SP";
            Matcher procedimiento = Pattern.compile("PROCEDURE " + nombre + "\\((.*?)\\)\\s*IS", Pattern.DOTALL).matcher(cuerpo);
            assertTrue(procedimiento.find());
            List<String> parametros = new ArrayList<>();
            Matcher parametro = Pattern.compile("\\b(P_\\w+)\\s+(?:IN|OUT)\\b").matcher(procedimiento.group(1));
            while (parametro.find()) parametros.add(parametro.group(1));
            var java = (SqlParameter[]) method.invoke(null, modificar);
            assertEquals(parametros, Arrays.stream(java).map(parametroSql -> parametroSql.getName()).toList(), nombre);
        }
    }

    private ResultSet cursor(Map<String, Object> columnas) {
        return mock(ResultSet.class, invocation -> {
            if (invocation.getArguments().length == 1 && invocation.getArgument(0) instanceof String nombre) {
                if (!columnas.containsKey(nombre)) throw new SQLException("Columna ausente: " + nombre);
                return columnas.get(nombre);
            }
            return org.mockito.Answers.RETURNS_DEFAULTS.answer(invocation);
        });
    }
}
