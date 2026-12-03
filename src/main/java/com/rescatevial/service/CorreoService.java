package com.rescatevial.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class CorreoService {
    private final JavaMailSender mailSender;
    private final String remitente;
    private final String clave;

    public CorreoService(JavaMailSender mailSender,
                         @Value("${app.mail.from}") String remitente,
                         @Value("${spring.mail.password:}") String clave) {
        this.mailSender = mailSender;
        this.remitente = remitente;
        this.clave = clave;
    }

    public void enviarCredenciales(String destinatario, String username, String password) {
        if (clave == null || clave.isBlank()) {
            throw new IllegalStateException("Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);
        mensaje.setSubject("Credenciales de acceso - Rescate Vial CR");
        mensaje.setText("""
                Hola,

                Se creó su usuario para Rescate Vial CR.

                Usuario: %s
                Contraseña temporal: %s

                Por seguridad, cambie esta contraseña después de iniciar sesión.
                """.formatted(username, password));
        mailSender.send(mensaje);
    }

    public void enviarRespaldoChat(String destinatario, String contacto, String conversacion) {
        if (clave == null || clave.isBlank()) {
            throw new IllegalStateException("Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);
        mensaje.setSubject("Respaldo de tu chat con " + contacto + " - Rescate Vial CR");
        mensaje.setText("""
                Hola,

                Este es el respaldo de tu conversación con %s en Rescate Vial CR.
                Las horas están en hora de Costa Rica.

                %s
                """.formatted(contacto, conversacion));
        mailSender.send(mensaje);
    }

    public void enviarEnlaceRestablecimiento(String destinatario, String enlace) {
        if (clave == null || clave.isBlank()) {
            throw new IllegalStateException("Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);
        mensaje.setSubject("Restablecimiento de contraseña - Rescate Vial CR");
        mensaje.setText("""
                Hola,

                Recibimos una solicitud para restablecer la contraseña de su cuenta de Rescate Vial CR.

                Use este enlace para crear una nueva contraseña:
                %s

                El enlace vence en 30 minutos y deja de funcionar una vez que cambie la contraseña.
                Si no realizó esta solicitud, puede ignorar este correo.
                """.formatted(enlace));
        mailSender.send(mensaje);
    }

    public void enviarCodigoVerificacion(String destinatario, String codigo) {
        if (clave == null || clave.isBlank()) {
            throw new IllegalStateException("Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }
        SimpleMailMessage mensaje = new SimpleMailMessage();
        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);
        mensaje.setSubject("Código de verificación - Rescate Vial CR");
        mensaje.setText("""
                Hola,

                Usa este código para verificar tu correo y completar tu registro en Rescate Vial CR:

                %s

                El código vence en 10 minutos y solo se puede usar una vez.
                Si no solicitaste este código, puedes ignorar este correo.
                """.formatted(codigo));
        mailSender.send(mensaje);
    }

}
