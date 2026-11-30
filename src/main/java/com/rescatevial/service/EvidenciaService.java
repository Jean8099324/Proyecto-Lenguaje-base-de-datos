package com.rescatevial.service;

import com.rescatevial.domain.ArchivoEvidencia;
import com.rescatevial.domain.EvidenciaIncidente;
import io.appwrite.models.Bucket;
import com.rescatevial.repository.EvidenciaRepository;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

@Service
public class EvidenciaService {
    private static final Logger log = LoggerFactory.getLogger(EvidenciaService.class);
    private static final long ESTADO_ACTIVO = 1L;
    private static final long MAX_PIXELES = 12_000_000L;
    private final EvidenciaRepository repository;
    private final AppwriteEvidenceStorage storage;
    private final IncidenteService incidentes;
    private final long maxBytes;
    private final ConcurrentHashMap<Long, ReentrantLock> locksPorIncidente = new ConcurrentHashMap<>();

    public EvidenciaService(EvidenciaRepository repository, AppwriteEvidenceStorage storage,
                            IncidenteService incidentes,
                            @Value("${app.evidencias.max-file-size-bytes:10485760}") long maxBytes) {
        this.repository = repository;
        this.storage = storage;
        this.incidentes = incidentes;
        this.maxBytes = maxBytes;
    }

    public List<EvidenciaIncidente> listar(Long idIncidente) {
        return repository.listarActivas(idIncidente);
    }

    public Bucket consultarBucket() {
        return storage.consultarBucket();
    }

    public void cargar(Long idIncidente, MultipartFile archivo) {
        if (incidentes.buscar(idIncidente).isEmpty()) throw new IllegalArgumentException("El incidente no existe.");
        ImagenValidada imagen = validar(archivo);
        ReentrantLock lock = locksPorIncidente.computeIfAbsent(idIncidente, ignored -> new ReentrantLock());
        lock.lock();
        try {
            long idEvidencia = repository.siguienteId(idIncidente);
            String codigoAppwrite = UUID.randomUUID().toString();
            try {
                storage.subir(codigoAppwrite, imagen.nombre(), imagen.tipoMime(), imagen.contenido());
            } catch (RuntimeException error) {
                if (esLimiteAlmacenamiento(error)) {
                    throw new IllegalStateException("Appwrite alcanzó el límite de almacenamiento del plan gratuito. Libere espacio o espere al siguiente ciclo para volver a cargar fotos.", error);
                }
                throw error;
            }
            try {
                repository.insertar(idIncidente, idEvidencia, codigoAppwrite, imagen.nombre(),
                        imagen.tipoMime(), imagen.contenido().length, ESTADO_ACTIVO);
            } catch (RuntimeException errorOracle) {
                try {
                    storage.eliminar(codigoAppwrite);
                } catch (RuntimeException errorLimpieza) {
                    errorOracle.addSuppressed(errorLimpieza);
                    log.error("No se pudo limpiar en Appwrite el archivo {} después de fallar el registro Oracle.",
                            codigoAppwrite, errorLimpieza);
                }
                throw errorOracle;
            }
        } finally {
            lock.unlock();
        }
    }

    private static boolean esLimiteAlmacenamiento(Throwable error) {
        for (Throwable actual = error; actual != null; actual = actual.getCause()) {
            String detalle = (actual.getMessage() == null ? "" : actual.getMessage()).toLowerCase(Locale.ROOT);
            if (actual instanceof io.appwrite.exceptions.AppwriteException appwrite
                    && (Integer.valueOf(402).equals(appwrite.getCode())
                    || (appwrite.getType() != null && (appwrite.getType().contains("limit") || appwrite.getType().contains("quota"))))) {
                return true;
            }
            if (detalle.contains("storage quota") || detalle.contains("storage limit")
                    || detalle.contains("resource limit") || detalle.contains("quota exceeded")) return true;
        }
        return false;
    }

    public ArchivoEvidencia descargar(Long idIncidente, Long idEvidencia) {
        EvidenciaIncidente evidencia = buscarActiva(idIncidente, idEvidencia);
        return new ArchivoEvidencia(evidencia.nombreArchivoOriginal(), evidencia.tipoMime(),
                storage.descargar(evidencia.codigoAppwrite()));
    }

    public boolean eliminar(Long idIncidente, Long idEvidencia) {
        String codigo = buscarActiva(idIncidente, idEvidencia).codigoAppwrite();
        repository.desactivar(idIncidente, idEvidencia);
        try {
            storage.eliminar(codigo);
            return true;
        } catch (RuntimeException e) {
            log.error("La evidencia {}/{} quedó inactiva en Oracle, pero no se pudo borrar de Appwrite.",
                    idIncidente, idEvidencia, e);
            return false;
        }
    }

    private EvidenciaIncidente buscarActiva(Long idIncidente, Long idEvidencia) {
        return repository.listarActivas(idIncidente).stream()
                .filter(item -> idEvidencia.equals(item.idEvidencia()))
                .findFirst().orElseThrow(() -> new IllegalArgumentException("La evidencia activa no existe."));
    }

    private ImagenValidada validar(MultipartFile archivo) {
        if (archivo == null || archivo.isEmpty()) throw new IllegalArgumentException("Seleccione una foto.");
        if (archivo.getSize() > maxBytes) throw new IllegalArgumentException("La foto supera el tamaño máximo permitido (10 MB).");
        try {
            byte[] contenido = archivo.getBytes();
            String tipoMime = detectarTipoMime(contenido);
            String nombre = nombreSeguro(archivo.getOriginalFilename(), tipoMime);
            return new ImagenValidada(nombre, tipoMime, contenido);
        } catch (IOException e) {
            throw new IllegalArgumentException("No se pudo leer la foto seleccionada.", e);
        }
    }

    private static String detectarTipoMime(byte[] contenido) throws IOException {
        try (ImageInputStream stream = ImageIO.createImageInputStream(new ByteArrayInputStream(contenido))) {
            if (stream == null) throw new IllegalArgumentException("El archivo no es una imagen JPEG o PNG válida.");
            Iterator<ImageReader> lectores = ImageIO.getImageReaders(stream);
            if (!lectores.hasNext()) throw new IllegalArgumentException("Solo se aceptan fotos JPEG o PNG.");
            ImageReader lector = lectores.next();
            try {
                lector.setInput(stream, true, true);
                String formato = lector.getFormatName().toLowerCase(Locale.ROOT);
                int ancho = lector.getWidth(0);
                int alto = lector.getHeight(0);
                if ((long) ancho * alto > MAX_PIXELES) throw new IllegalArgumentException("La resolución de la foto es demasiado alta.");
                BufferedImage imagen = lector.read(0);
                if (imagen == null || ancho < 1 || alto < 1) throw new IllegalArgumentException("La imagen no se pudo validar.");
                return switch (formato) {
                    case "jpeg", "jpg" -> "image/jpeg";
                    case "png" -> "image/png";
                    default -> throw new IllegalArgumentException("Solo se aceptan fotos JPEG o PNG.");
                };
            } finally {
                lector.dispose();
            }
        }
    }

    private static String nombreSeguro(String original, String tipoMime) {
        String nombre = original == null ? "foto" : original.replace('\\', '/');
        nombre = nombre.substring(nombre.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "").trim();
        if (nombre.isBlank()) nombre = "foto";
        if (nombre.length() > 255) nombre = nombre.substring(nombre.length() - 255);
        String extension = tipoMime.equals("image/png") ? ".png" : ".jpg";
        if (!nombre.toLowerCase(Locale.ROOT).endsWith(extension)) nombre += extension;
        return nombre;
    }

    private record ImagenValidada(String nombre, String tipoMime, byte[] contenido) {}
}
