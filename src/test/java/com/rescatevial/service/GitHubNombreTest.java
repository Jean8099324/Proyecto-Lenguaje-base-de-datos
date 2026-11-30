package com.rescatevial.service;

import static com.rescatevial.service.GitHubOAuth2UserService.nombreYApellidos;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class GitHubNombreTest {
    private static final String[] VACIO = {null, null, null};

    @Test
    void usaElNombreSiTraeAlMenosUnApellido() {
        assertArrayEquals(new String[]{"Xavier", "Rojas", "Mora"}, nombreYApellidos("Xavier Rojas Mora"));
        assertArrayEquals(new String[]{"Juan Carlos", "Rojas", "Mora"}, nombreYApellidos("  Juan  Carlos Rojas Mora "));
        assertArrayEquals(new String[]{"Ana", "Mora", null}, nombreYApellidos("Ana Mora"));
    }

    @Test
    void quedaEnBlancoSinNombrePublicoOSinApellido() {
        assertArrayEquals(VACIO, nombreYApellidos(null));
        assertArrayEquals(VACIO, nombreYApellidos("   "));
        assertArrayEquals(VACIO, nombreYApellidos("antoniocrtob-cyber"));
    }

    @Test
    void recortaACienCaracteres() {
        assertEquals(100, nombreYApellidos("N".repeat(150) + " Mora")[0].length());
    }
}
