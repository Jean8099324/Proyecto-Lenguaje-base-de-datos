package com.rescatevial.config;

import io.appwrite.Client;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppwriteConfig {

    @Bean
    Client appwriteClient(
            @Value("${appwrite.endpoint}") String endpoint,
            @Value("${appwrite.project-id}") String projectId,
            @Value("${appwrite.api-key:}") String apiKey) {
        Client client = new Client()
                .setEndpoint(endpoint)
                .setProject(projectId);

        if (apiKey != null && !apiKey.isBlank()) {
            client.setKey(apiKey);
        }

        return client;
    }
}
