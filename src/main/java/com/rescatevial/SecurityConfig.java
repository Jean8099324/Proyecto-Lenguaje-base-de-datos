package com.rescatevial;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Properties;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.rememberme.TokenBasedRememberMeServices;
import org.springframework.security.web.csrf.CsrfFilter;
import com.rescatevial.config.RequestTimingFilter;
import com.rescatevial.service.GitHubOAuth2UserService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;

@Configuration
public class SecurityConfig {
    private static final Logger authLog = LoggerFactory.getLogger("AUTH_FLOW");
    private static final String REMEMBER_ME_KEY_PROPERTY = "remember-me.key";
    private static final Path REMEMBER_ME_KEY_FILE = Path.of(
            System.getProperty("user.home"), ".rescate-vial", "security.properties");

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new LegacyCompatiblePasswordEncoder();
    }

    @Bean(name = "applicationSecurityKey")
    public String applicationSecurityKey(@Value("${APP_SECURITY_REMEMBER_ME_KEY:}") String configuredKey) {
        return configuredKey.isBlank() ? claveLocalRecordarme() : configuredKey;
    }

    @Bean
    public TokenBasedRememberMeServices rememberMeServices(
            UserDetailsService userDetailsService,
            @Qualifier("applicationSecurityKey") String key,
            @Value("${app.cookies.secure:true}") boolean cookiesSeguras) {
        // Una clave fija permite reconocer las cookies después de reiniciar el
        // servidor.
        var services = new TokenBasedRememberMeServices(key, userDetailsService);
        services.setParameter("recordar");
        services.setTokenValiditySeconds(TokenBasedRememberMeServices.TWO_WEEKS_S);
        services.setUseSecureCookie(cookiesSeguras);
        services.setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
        return services;
    }

    private String claveLocalRecordarme() {
        Properties properties = new Properties();
        try {
            if (Files.exists(REMEMBER_ME_KEY_FILE)) {
                try (var input = Files.newInputStream(REMEMBER_ME_KEY_FILE)) {
                    properties.load(input);
                }
                String existingKey = properties.getProperty(REMEMBER_ME_KEY_PROPERTY, "").trim();
                if (!existingKey.isEmpty()) {
                    return existingKey;
                }
            }

            String generatedKey = UUID.randomUUID().toString();
            Files.createDirectories(REMEMBER_ME_KEY_FILE.getParent());
            properties.setProperty(REMEMBER_ME_KEY_PROPERTY, generatedKey);
            try (var output = Files.newOutputStream(REMEMBER_ME_KEY_FILE)) {
                properties.store(output, "Clave local de sesiones recordadas");
            }
            authLog.info("event=remember-me-key-created location={}", REMEMBER_ME_KEY_FILE);
            return generatedKey;
        } catch (Exception exception) {
            authLog.warn("event=remember-me-key-temporary reason={}", exception.getClass().getSimpleName());
            return UUID.randomUUID().toString();
        }
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
            RequestTimingFilter requestTimingFilter,
            TokenBasedRememberMeServices rememberMeServices,
            UserDetailsService userDetailsService,
            GitHubOAuth2UserService githubOAuth2UserService,
            ObjectProvider<ClientRegistrationRepository> clientesOAuth) throws Exception {
        http.authorizeHttpRequests(authorize -> authorize
                .requestMatchers("/", "/login", "/registro", "/registro/verificar", "/registro/reenviar",
                        "/registro/cancelar", "/recuperar-contrasena", "/restablecer-contrasena", "/error",
                        "/api/certificate-status", "/api/deployment-info", "/css/**", "/js/**", "/img/**", "/fav/**",
                        "/webjars/**", "/favicon.ico", "/error/**", "/oauth2/**", "/login/oauth2/**")
                .permitAll()
                // Incluye las rutas internas del registro (enviar-codigo y verificar).
                .requestMatchers("/registro/github", "/registro/github/**").hasAuthority("ROLE_GITHUB_PENDING")
                .requestMatchers("/incidentes/clientes/asociar/**").hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/acerca-de").hasAnyRole("ADMIN", "SERVICIO_CLIENTE", "CLIENT")
                .requestMatchers("/cliente/**").hasAnyRole("ADMIN", "CLIENT")
                // ACCESO EXCLUSIVO AL PORTAL DEL JEFE DE TALLER
                .requestMatchers("/jefe-taller", "/jefe-taller/**").hasRole("JEFE_TALLER")
                // Se conserva el acceso ADMIN existente; el menú administrativo no enlaza al
                // portal técnico.
                .requestMatchers("/tecnico", "/tecnico/**", "/grua", "/grua/**")
                .hasAnyRole("ADMIN", "INSPECTOR", "OPERADOR_DE_GRUA")
                .requestMatchers("/incidentes/clientes/**", "/incidentes/clientes")
                .hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/historial", "/historial/**").hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/usuarios/**").hasRole("ADMIN")
                .requestMatchers("/clientes/**").hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/vehiculos/**").hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/personal/**").hasRole("ADMIN")
                .requestMatchers("/contactos/**").hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/datos-contacto/**").hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/configuracion/**").hasRole("ADMIN")
                .requestMatchers("/talleres", "/talleres/**").hasRole("ADMIN")
                // Servicio al cliente: incidentes, despacho, clientes y sus datos, aseguradoras
                // y chat; sin administración.
                .requestMatchers("/incidentes/**", "/despacho", "/despacho/**",
                        "/aseguradoras", "/aseguradoras/**", "/polizas", "/polizas/**")
                .hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/dashboard",
                        "/detalle-reparaciones/**",
                        "/facturas/**",
                        "/reparaciones/**",
                        "/repuestos/**",
                        "/unidades/**")
                .hasRole("ADMIN")
                .requestMatchers("/api/observacion-temporal/presencia", "/api/observacion-temporal/administradores")
                .hasAnyRole("ADMIN", "SERVICIO_CLIENTE", "CLIENT", "JEFE_TALLER", "INSPECTOR", "OPERADOR_DE_GRUA")
                .requestMatchers("/api/observacion-temporal/panel", "/api/observacion-temporal/eventos")
                .hasRole("ADMIN")
                // Chat interno del equipo. Los clientes usan el chat de soporte (bot y
                // asesores).
                .requestMatchers("/chat", "/api/chat/**").hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/soporte/clientes/**", "/api/soporte/clientes", "/api/soporte/clientes/**")
                .hasAnyRole("ADMIN", "SERVICIO_CLIENTE")
                .requestMatchers("/soporte", "/api/soporte", "/api/soporte/**").hasRole("CLIENT")
                .requestMatchers("/menu/estado").authenticated()
                .anyRequest().hasRole("ADMIN"))
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .successHandler(authenticationSuccessHandler())
                        .failureHandler((request, response, exception) -> {
                            authLog.warn(
                                    "event=authentication-failure traceId={} exceptionType={} redirect=/login?error=true",
                                    request.getAttribute(RequestTimingFilter.TRACE_ID_ATTRIBUTE),
                                    exception.getClass().getSimpleName());
                            response.sendRedirect(request.getContextPath() + "/login?error=true");
                        })
                        .permitAll())
                .rememberMe(remember -> remember.rememberMeServices(rememberMeServices))
                .addFilterBefore(requestTimingFilter, CsrfFilter.class)
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessHandler((request, response, authentication) -> {
                            authLog.info("event=logout-success traceId={} authenticated={} redirect=/login?logout=true",
                                    request.getAttribute(RequestTimingFilter.TRACE_ID_ATTRIBUTE),
                                    authentication != null && authentication.isAuthenticated());
                            response.sendRedirect(request.getContextPath() + "/login?logout=true");
                        })
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID")
                        .permitAll())
                .exceptionHandling(exception -> exception
                        .accessDeniedHandler((request, response, denied) -> {
                            boolean loginCsrf = denied instanceof org.springframework.security.web.csrf.CsrfException
                                    && "POST".equalsIgnoreCase(request.getMethod())
                                    && "/login".equals(request.getServletPath());
                            String destino = loginCsrf ? "/login?csrfError=true" : "/error/403";
                            authLog.warn("event={} traceId={} path={} method={} exceptionType={} redirect={}",
                                    loginCsrf ? "csrf-rejected" : "access-denied",
                                    request.getAttribute(RequestTimingFilter.TRACE_ID_ATTRIBUTE),
                                    request.getServletPath(), request.getMethod(), denied.getClass().getSimpleName(),
                                    destino);
                            if (loginCsrf) {
                                // El formulario de login vencido se recarga para obtener un token nuevo.
                                response.sendRedirect(request.getContextPath() + destino);
                            } else {
                                // Responde 403 real y muestra la página amigable sin cambiar la URL.
                                response.setStatus(jakarta.servlet.http.HttpServletResponse.SC_FORBIDDEN);
                                request.getRequestDispatcher(destino).forward(request, response);
                            }
                        }));
        // El acceso con GitHub solo existe cuando el perfil "github" registra el
        // cliente OAuth.
        if (clientesOAuth.getIfAvailable() != null) {
            http.oauth2Login(oauth2 -> oauth2
                    .loginPage("/login")
                    .userInfoEndpoint(userInfo -> userInfo.userService(githubOAuth2UserService))
                    .successHandler((request, response, authentication) -> {
                        boolean registroPendiente = authentication.getAuthorities().stream()
                                .anyMatch(authority -> "ROLE_GITHUB_PENDING".equals(authority.getAuthority()));
                        if (registroPendiente)
                            response.sendRedirect(request.getContextPath() + "/registro/github");
                        else
                            authenticationSuccessHandler().onAuthenticationSuccess(request, response, authentication);
                    })
                    .failureHandler((request, response, exception) -> {
                        authLog.warn("event=oauth2-authentication-failure traceId={} exceptionType={}",
                                request.getAttribute(RequestTimingFilter.TRACE_ID_ATTRIBUTE),
                                exception.getClass().getSimpleName());
                        response.sendRedirect(request.getContextPath() + "/login?oauthError=true");
                    }));
        }
        // La ventana flotante del chat carga /chat dentro de la misma aplicación.
        http.headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()));
        return http.build();
    }

    @Bean
    public AuthenticationSuccessHandler authenticationSuccessHandler() {
        return (request, response, authentication) -> {
            String destino = paginaInicio(authentication);
            authLog.info("event=authentication-success traceId={} roles={} redirect={}",
                    request.getAttribute(RequestTimingFilter.TRACE_ID_ATTRIBUTE),
                    authentication.getAuthorities().stream()
                            .map(authority -> authority.getAuthority()).sorted().toList(),
                    destino);
            response.sendRedirect(request.getContextPath() + destino);
        };
    }

    public static String paginaInicio(Authentication authentication) {
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            return "/dashboard";
        }
        // PORTAL DEL JEFE DE TALLER
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_JEFE_TALLER".equals(authority.getAuthority()))) {
            return "/jefe-taller/inicio";
        }
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_SERVICIO_CLIENTE".equals(authority.getAuthority()))) {
            return "/despacho";
        }
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_CLIENT".equals(authority.getAuthority()))) {
            return "/cliente/inicio";
        }
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_INSPECTOR".equals(authority.getAuthority()))) {
            return "/tecnico/inicio";
        }
        if (authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_OPERADOR_DE_GRUA".equals(authority.getAuthority()))) {
            return "/grua/servicios";
        }
        return "/error/403";
    }

    /**
     * Los datos iniciales guardan SHA-256 sin prefijo; los registros nuevos usan
     * BCrypt.
     * Este encoder permite autenticar ambos formatos durante la transición.
     */
    private static final class LegacyCompatiblePasswordEncoder implements PasswordEncoder {
        private static final String SHA256_HEX = "(?i)^[0-9a-f]{64}$";
        private final BCryptPasswordEncoder bcrypt = new BCryptPasswordEncoder();

        @Override
        public String encode(CharSequence rawPassword) {
            return bcrypt.encode(rawPassword);
        }

        @Override
        public boolean matches(CharSequence rawPassword, String encodedPassword) {
            if (encodedPassword == null)
                return false;
            if (encodedPassword.matches(SHA256_HEX)) {
                try {
                    byte[] digest = MessageDigest.getInstance("SHA-256")
                            .digest(rawPassword.toString().getBytes(StandardCharsets.UTF_8));
                    String candidate = HexFormat.of().withUpperCase().formatHex(digest);
                    return MessageDigest.isEqual(candidate.getBytes(StandardCharsets.US_ASCII),
                            encodedPassword.toUpperCase().getBytes(StandardCharsets.US_ASCII));
                } catch (NoSuchAlgorithmException ex) {
                    throw new IllegalStateException("SHA-256 no está disponible.", ex);
                }
            }
            return bcrypt.matches(rawPassword, encodedPassword);
        }
    }
}
