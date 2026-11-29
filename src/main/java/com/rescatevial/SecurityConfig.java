package com.rescatevial;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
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

@Configuration
public class SecurityConfig {
    private static final Logger authLog = LoggerFactory.getLogger("AUTH_FLOW");

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new LegacyCompatiblePasswordEncoder();
    }

    @Bean
    public TokenBasedRememberMeServices rememberMeServices(
            UserDetailsService userDetailsService,
            @Value("${APP_SECURITY_REMEMBER_ME_KEY:}") String configuredKey) {
        // Una clave fija permite reconocer las cookies después de reiniciar el servidor.
        String key = configuredKey.isBlank() ? UUID.randomUUID().toString() : configuredKey;
        var services = new TokenBasedRememberMeServices(key, userDetailsService);
        services.setParameter("recordar");
        services.setTokenValiditySeconds(TokenBasedRememberMeServices.TWO_WEEKS_S);
        services.setCookieCustomizer(cookie -> cookie.setAttribute("SameSite", "Lax"));
        return services;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   RequestTimingFilter requestTimingFilter,
                                                   TokenBasedRememberMeServices rememberMeServices) throws Exception {
        http.authorizeHttpRequests(authorize -> authorize
                .requestMatchers("/", "/login", "/error", "/api/certificate-status", "/api/deployment-info", "/css/**", "/js/**", "/img/**", "/fav/**",
                        "/webjars/**", "/favicon.ico", "/error/**")
                .permitAll()
                .requestMatchers("/incidentes/clientes/asociar/**").hasRole("ADMIN")
                .requestMatchers("/acerca-de").hasAnyRole("ADMIN", "CLIENT")
                .requestMatchers("/cliente/**").hasAnyRole("ADMIN", "CLIENT")
                .requestMatchers("/incidentes/clientes/**", "/incidentes/clientes").hasRole("ADMIN")
                .requestMatchers("/usuarios/**").hasRole("ADMIN")
                .requestMatchers("/clientes/**").hasRole("ADMIN")
                .requestMatchers("/vehiculos/**").hasRole("ADMIN")
                .requestMatchers("/personal/**").hasRole("ADMIN")
                .requestMatchers("/contactos/**").hasRole("ADMIN")
                .requestMatchers("/datos-contacto/**").hasRole("ADMIN")
                .requestMatchers("/configuracion/**").hasRole("ADMIN")
                .requestMatchers("/talleres", "/talleres/**").hasRole("ADMIN")
                .requestMatchers("/dashboard",
                        "/incidentes/**",
                        "/despacho/**",
                        "/detalle-reparaciones/**",
                        "/facturas/**",
                        "/reparaciones/**",
                        "/repuestos/**",
                        "/unidades/**").hasRole("ADMIN")
                .requestMatchers("/menu/estado").authenticated()
                .anyRequest().hasRole("ADMIN"))
                .formLogin(form -> form
                        .loginPage("/login")
                        .loginProcessingUrl("/login")
                        .successHandler(authenticationSuccessHandler())
                        .failureHandler((request, response, exception) -> {
                            authLog.warn("event=authentication-failure traceId={} exceptionType={} redirect=/login?error=true",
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
                                    request.getServletPath(), request.getMethod(), denied.getClass().getSimpleName(), destino);
                            response.sendRedirect(request.getContextPath() + destino);
                        }));
        return http.build();
    }

    @Bean
    public AuthenticationSuccessHandler authenticationSuccessHandler() {
        return (request, response, authentication) -> {
            String destino = paginaInicio(authentication);
            authLog.info("event=authentication-success traceId={} roles={} redirect={}",
                    request.getAttribute(RequestTimingFilter.TRACE_ID_ATTRIBUTE),
                    authentication.getAuthorities().stream()
                            .map(authority -> authority.getAuthority()).sorted().toList(), destino);
            response.sendRedirect(request.getContextPath() + destino);
        };
    }

    public static String paginaInicio(Authentication authentication) {
        if (authentication.getAuthorities().stream().anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()))) {
            return "/dashboard";
        }
        if (authentication.getAuthorities().stream().anyMatch(authority -> "ROLE_CLIENT".equals(authority.getAuthority()))) {
            return "/cliente/inicio";
        }
        return "/error/403";
    }

    /**
     * Los datos iniciales guardan SHA-256 sin prefijo; los registros nuevos usan BCrypt.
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
            if (encodedPassword == null) return false;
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
