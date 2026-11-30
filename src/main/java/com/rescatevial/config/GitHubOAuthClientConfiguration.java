package com.rescatevial.config;

import java.util.Set;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;

/**
 * Cliente OAuth de GitHub. Solo se activa con el perfil {@code github}; sin él,
 * la aplicación funciona únicamente con usuario y contraseña.
 *
 * <p>No solicita alcances: solo usa la identidad pública (ID y login). Spring Security
 * genera y valida el parámetro {@code state}; además se exige PKCE.</p>
 */
@Configuration
@Profile("github")
public class GitHubOAuthClientConfiguration {

    @Bean
    public ClientRegistrationRepository clientRegistrationRepository(
            @Value("${GITHUB_CLIENT_ID}") String clientId,
            @Value("${GITHUB_CLIENT_SECRET}") String clientSecret,
            @Value("${app.public-url}") String publicUrl) {
        ClientRegistration github = ClientRegistration.withRegistrationId("github")
                .clientId(clientId)
                .clientSecret(clientSecret)
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(publicUrl.replaceAll("/+$", "") + "/login/oauth2/code/{registrationId}")
                .scope(Set.of())
                .authorizationUri("https://github.com/login/oauth/authorize")
                .tokenUri("https://github.com/login/oauth/access_token")
                .userInfoUri("https://api.github.com/user")
                .userNameAttributeName("id")
                .clientName("GitHub")
                .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
                .build();
        return new InMemoryClientRegistrationRepository(github);
    }
}
