package com.rescatevial.service;

import io.appwrite.Client;
import io.appwrite.coroutines.CoroutineCallback;
import io.appwrite.exceptions.AppwriteException;
import io.appwrite.models.InputFile;
import io.appwrite.models.Bucket;
import io.appwrite.services.Storage;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class AppwriteEvidenceStorage {
    private final Storage storage;
    private final String bucketId;

    public AppwriteEvidenceStorage(Client client, @Value("${appwrite.bucket-id}") String bucketId) {
        this.storage = new Storage(client);
        this.bucketId = bucketId;
    }

    public void subir(String codigo, String nombreArchivo, String tipoMime, byte[] contenido) {
        CompletableFuture<io.appwrite.models.File> future = new CompletableFuture<>();
        try {
            storage.createFile(bucketId, codigo,
                    InputFile.fromBytes(contenido, nombreArchivo, tipoMime),
                    new CoroutineCallback<>((archivo, error) -> completar(future, archivo, error)));
            esperar(future);
        } catch (AppwriteException e) {
            throw new IllegalStateException("Appwrite rechazó la carga de la foto: " + e.getMessage(), e);
        }
    }

    public byte[] descargar(String codigo) {
        CompletableFuture<byte[]> future = new CompletableFuture<>();
        try {
            storage.getFileView(bucketId, codigo,
                    new CoroutineCallback<>((contenido, error) -> completar(future, contenido, error)));
            return esperar(future);
        } catch (AppwriteException e) {
            throw new IllegalStateException("No se pudo recuperar la foto desde Appwrite.", e);
        }
    }

    public void eliminar(String codigo) {
        CompletableFuture<Object> future = new CompletableFuture<>();
        try {
            storage.deleteFile(bucketId, codigo,
                    new CoroutineCallback<>((resultado, error) -> completar(future, resultado, error)));
            esperar(future);
        } catch (AppwriteException e) {
            throw new IllegalStateException("No se pudo eliminar la foto de Appwrite.", e);
        }
    }

    public Bucket consultarBucket() {
        CompletableFuture<Bucket> future = new CompletableFuture<>();
        try {
            storage.getBucket(bucketId, new CoroutineCallback<>((bucket, error) -> completar(future, bucket, error)));
            return esperar(future);
        } catch (AppwriteException e) {
            throw new IllegalStateException("No se pudo consultar el uso del bucket en Appwrite.", e);
        }
    }

    private static <T> void completar(CompletableFuture<T> future, T resultado, Throwable error) {
        if (error != null) future.completeExceptionally(error);
        else future.complete(resultado);
    }

    private static <T> T esperar(CompletableFuture<T> future) {
        try {
            return future.get(45, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Se interrumpió la comunicación con Appwrite.", e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("Falló la operación de almacenamiento en Appwrite.", e.getCause());
        } catch (TimeoutException e) {
            throw new IllegalStateException("Appwrite no respondió dentro del tiempo esperado.", e);
        }
    }
}
