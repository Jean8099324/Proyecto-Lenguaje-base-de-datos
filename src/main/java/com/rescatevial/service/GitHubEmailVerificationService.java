package com.rescatevial.service;

import jakarta.servlet.http.HttpSession;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Locale;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.stereotype.Service;

@Service
public class GitHubEmailVerificationService {
    private static final String PREFIX = "githubRegistration.";
    private static final long EXPIRY_MILLIS = 10 * 60 * 1000L;
    private static final long RESEND_DELAY_MILLIS = 60 * 1000L;
    private static final int MAX_ATTEMPTS = 5;
    private static final int MAX_SENDS = 5;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final CorreoService correo;
    private final String signingKey = java.util.UUID.randomUUID().toString();

    public GitHubEmailVerificationService(CorreoService correo) {
        this.correo = correo;
    }

    public void enviar(HttpSession session, String correoDestino) {
        String email = normalize(correoDestino);
        long now = System.currentTimeMillis();
        Long sentAt = (Long) session.getAttribute(PREFIX + "sentAt");
        Integer sendCount = (Integer) session.getAttribute(PREFIX + "sendCount");
        if (sentAt != null && now - sentAt < RESEND_DELAY_MILLIS) {
            throw new IllegalArgumentException("Espera un minuto antes de solicitar otro código.");
        }
        if (sendCount != null && sendCount >= MAX_SENDS && sentAt != null && now - sentAt < EXPIRY_MILLIS) {
            throw new IllegalArgumentException("Alcanzaste el límite de códigos. Inténtalo de nuevo en 10 minutos.");
        }

        String code = String.format(Locale.ROOT, "%06d", RANDOM.nextInt(1_000_000));
        correo.enviarCodigoVerificacion(email, code);
        session.setAttribute(PREFIX + "email", email);
        session.setAttribute(PREFIX + "hash", hash(session.getId(), code));
        session.setAttribute(PREFIX + "expiresAt", now + EXPIRY_MILLIS);
        session.setAttribute(PREFIX + "sentAt", now);
        session.setAttribute(PREFIX + "attempts", 0);
        session.setAttribute(PREFIX + "sendCount", sendCount == null || sentAt == null
                || now - sentAt >= EXPIRY_MILLIS ? 1 : sendCount + 1);
    }

    public String verificar(HttpSession session, String correoIngresado, String codigoIngresado) {
        String savedEmail = (String) session.getAttribute(PREFIX + "email");
        String expectedHash = (String) session.getAttribute(PREFIX + "hash");
        Long expiresAt = (Long) session.getAttribute(PREFIX + "expiresAt");
        Integer attempts = (Integer) session.getAttribute(PREFIX + "attempts");
        if (savedEmail == null || expectedHash == null || expiresAt == null
                || System.currentTimeMillis() > expiresAt) {
            clear(session);
            throw new IllegalArgumentException("El código venció. Solicita uno nuevo.");
        }
        if (!savedEmail.equals(normalize(correoIngresado))) {
            throw new IllegalArgumentException("El correo no coincide con el que recibió el código.");
        }
        int currentAttempts = attempts == null ? 0 : attempts;
        if (currentAttempts >= MAX_ATTEMPTS) {
            clear(session);
            throw new IllegalArgumentException("Superaste los intentos permitidos. Solicita un código nuevo.");
        }
        String actualHash = hash(session.getId(), codigoIngresado == null ? "" : codigoIngresado.trim());
        if (!MessageDigest.isEqual(expectedHash.getBytes(StandardCharsets.US_ASCII),
                actualHash.getBytes(StandardCharsets.US_ASCII))) {
            session.setAttribute(PREFIX + "attempts", currentAttempts + 1);
            throw new IllegalArgumentException("El código no es correcto.");
        }
        clear(session);
        return savedEmail;
    }

    public String correoPendiente(HttpSession session) {
        return (String) session.getAttribute(PREFIX + "email");
    }

    public void clear(HttpSession session) {
        for (String key : new String[]{"email", "hash", "expiresAt", "sentAt", "attempts", "sendCount"}) {
            session.removeAttribute(PREFIX + key);
        }
    }

    private String hash(String sessionId, String code) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(signingKey.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] value = mac.doFinal((sessionId + ":" + code).getBytes(StandardCharsets.UTF_8));
            return java.util.HexFormat.of().formatHex(value);
        } catch (Exception exception) {
            throw new IllegalStateException("No se pudo validar el código de correo.", exception);
        }
    }

    private static String normalize(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }
}
