package com.rescatevial.config;

import io.appwrite.Client;
import io.appwrite.coroutines.CoroutineCallback;
import io.appwrite.exceptions.AppwriteException;
import io.appwrite.services.Storage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class AppwriteStartupCheck implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AppwriteStartupCheck.class);

    private final Client client;
    private final String bucketId;
    private final String apiKey;

    public AppwriteStartupCheck(
            Client client,
            @Value("${appwrite.bucket-id}") String bucketId,
            @Value("${appwrite.api-key:}") String apiKey) {
        this.client = client;
        this.bucketId = bucketId;
        this.apiKey = apiKey;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (apiKey == null || apiKey.isBlank()) {
            log.info("Appwrite configurado; se omite la comprobación del bucket porque APPWRITE_API_KEY no está definida.");
            return;
        }

        try {
            new Storage(client).getBucket(bucketId, new CoroutineCallback<>((bucket, error) -> {
                if (error != null) {
                    log.error("No se pudo conectar con el bucket de Appwrite ({}): {}", bucketId, error.getMessage());
                    return;
                }
                log.info("Conexión con Appwrite confirmada. Bucket disponible: {}", bucket.getName());
            }));
        } catch (AppwriteException e) {
            log.error("No se pudo iniciar la comprobación del bucket Appwrite ({}): {}", bucketId, e.getMessage());
        }
    }
}
