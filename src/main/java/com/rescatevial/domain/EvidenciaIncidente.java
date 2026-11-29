package com.rescatevial.domain;

public record EvidenciaIncidente(
        Long idIncidente,
        Long idEvidencia,
        String codigoAppwrite,
        String nombreArchivoOriginal,
        String tipoMime,
        Long tamanioBytes,
        String fechaCarga,
        String estado) {
}
