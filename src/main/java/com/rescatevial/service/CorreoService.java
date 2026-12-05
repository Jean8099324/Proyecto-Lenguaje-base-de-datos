package com.rescatevial.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

/*
 * MODULO DE CORREOS ELECTRONICOS
 *
 * DESCRIPCION:
 * SERVICIO ENCARGADO DE GESTIONAR
 * EL ENVIO DE CORREOS ELECTRONICOS
 * DEL SISTEMA.
 *
 * FUNCIONALIDADES:
 *
 * - ENVIO DE CREDENCIALES.
 * - RESPALDO DE CONVERSACIONES.
 * - RESTABLECIMIENTO DE CONTRASEÑAS.
 * - CODIGOS DE VERIFICACION.
 * - ENVIO DE FACTURAS PDF.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Service
public class CorreoService {

    private final JavaMailSender mailSender;
    private final String remitente;
    private final String clave;

    public CorreoService(
            JavaMailSender mailSender,
            @Value("${app.mail.from}") String remitente,
            @Value("${spring.mail.password:}") String clave) {

        this.mailSender = mailSender;
        this.remitente = remitente;
        this.clave = clave;
    }

    /*
     * ENVIO DE CREDENCIALES DE ACCESO
     */

    public void enviarCredenciales(
            String destinatario,
            String username,
            String password) {

        if (clave == null || clave.isBlank()) {

            throw new IllegalStateException(
                    "Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }

        SimpleMailMessage mensaje = new SimpleMailMessage();

        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);

        mensaje.setSubject(
                "Credenciales de acceso - Rescate Vial CR");

        mensaje.setText("""
                Hola,

                Se creó su usuario para Rescate Vial CR.

                Usuario: %s
                Contraseña temporal: %s

                Por seguridad, cambie esta contraseña después de iniciar sesión.
                """.formatted(username, password));

        mailSender.send(mensaje);
    }

    /*
     * ENVIO DE RESPALDO DE CONVERSACIONES
     */

    public void enviarRespaldoChat(
            String destinatario,
            String contacto,
            String conversacion) {

        if (clave == null || clave.isBlank()) {

            throw new IllegalStateException(
                    "Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }

        SimpleMailMessage mensaje = new SimpleMailMessage();

        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);

        mensaje.setSubject(
                "Respaldo de tu chat con "
                        + contacto
                        + " - Rescate Vial CR");

        mensaje.setText("""
                Hola,

                Este es el respaldo de tu conversación con %s en Rescate Vial CR.
                Las horas están en hora de Costa Rica.

                %s
                """.formatted(contacto, conversacion));

        mailSender.send(mensaje);
    }

    /*
     * ENVIO DE ENLACE DE RESTABLECIMIENTO
     * DE CONTRASEÑA
     */

    public void enviarEnlaceRestablecimiento(
            String destinatario,
            String enlace) {

        if (clave == null || clave.isBlank()) {

            throw new IllegalStateException(
                    "Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }

        SimpleMailMessage mensaje = new SimpleMailMessage();

        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);

        mensaje.setSubject(
                "Restablecimiento de contraseña - Rescate Vial CR");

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

    /*
     * ENVIO DE CODIGO DE VERIFICACION
     */

    public void enviarCodigoVerificacion(
            String destinatario,
            String codigo) {

        if (clave == null || clave.isBlank()) {

            throw new IllegalStateException(
                    "Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }

        SimpleMailMessage mensaje = new SimpleMailMessage();

        mensaje.setFrom(remitente);
        mensaje.setTo(destinatario);

        mensaje.setSubject(
                "Código de verificación - Rescate Vial CR");

        mensaje.setText("""
                Hola,

                Usa este código para verificar tu correo y completar tu registro en Rescate Vial CR:

                %s

                El código vence en 10 minutos y solo se puede usar una vez.
                Si no solicitaste este código, puedes ignorar este correo.
                """.formatted(codigo));

        mailSender.send(mensaje);
    }

    /*
     * MODULO DE ENVIO DE FACTURAS
     *
     * DESCRIPCION:
     * METODO ENCARGADO DE ENVIAR
     * LA FACTURA PDF AL CORREO
     * ELECTRONICO DEL CLIENTE.
     *
     * EL DOCUMENTO SE RECIBE EN MEMORIA
     * Y SE ADJUNTA AL CORREO SIN NECESIDAD
     * DE CREAR ARCHIVOS TEMPORALES.
     *
     * EL PAGO CORRESPONDE A UNA SIMULACION
     * ACADEMICA SIN COBROS BANCARIOS REALES.
     */

    public void enviarFacturaPdf(
            String destinatario,
            String asunto,
            String nombreArchivo,
            byte[] pdf) throws MessagingException {

        // VALIDAR CONFIGURACION DEL CORREO

        if (clave == null || clave.isBlank()) {

            throw new IllegalStateException(
                    "Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
        }

        // VALIDAR DESTINATARIO

        if (destinatario == null
                || destinatario.isBlank()) {

            throw new IllegalArgumentException(
                    "El correo del destinatario es obligatorio.");
        }

        // VALIDAR ASUNTO

        if (asunto == null
                || asunto.isBlank()) {

            throw new IllegalArgumentException(
                    "El asunto del correo es obligatorio.");
        }

        // VALIDAR NOMBRE DEL ARCHIVO PDF

        if (nombreArchivo == null
                || !nombreArchivo.matches(
                        "(?i)[a-z0-9_-]+\\.pdf")) {

            throw new IllegalArgumentException(
                    "El nombre del archivo PDF no es valido.");
        }

        // VALIDAR DOCUMENTO PDF

        if (pdf == null || pdf.length == 0) {

            throw new IllegalArgumentException(
                    "El documento PDF se encuentra vacio.");
        }

        // CREAR MENSAJE DE CORREO ELECTRONICO

        MimeMessage mensaje = mailSender.createMimeMessage();

        MimeMessageHelper helper = new MimeMessageHelper(
                mensaje,
                true,
                "UTF-8");

        // VALIDAR DIRECCIONES DE CORREO

        helper.setValidateAddresses(true);

        // CONFIGURAR REMITENTE

        helper.setFrom(remitente);

        // CONFIGURAR DESTINATARIO

        helper.setTo(destinatario);

        // CONFIGURAR ASUNTO

        helper.setSubject(asunto);

        // CONTENIDO DEL CORREO ELECTRONICO

        helper.setText("""
                Estimado cliente:

                Le informamos que su pago simulado ha sido
                procesado y confirmado exitosamente en
                nuestro sistema Rescate Vial CR.

                Adjuntamos la factura correspondiente
                a los servicios registrados.

                En el documento encontrará el detalle
                de los servicios, repuestos, importes
                y pagos registrados en nuestro sistema.

                El saldo pendiente de la factura ha sido
                cancelado en su totalidad.

                AVISO IMPORTANTE:

                Rescate Vial CR es un proyecto académico.

                La transacción corresponde a una simulación
                de pago realizada con fines educativos.

                No se ha realizado ningún cobro bancario
                real ni movimiento de dinero.

                El envío de este correo electrónico es real,
                pero la transacción y el documento adjunto
                corresponden a una demostración académica.

                Gracias por utilizar Rescate Vial CR.

                Atentamente,

                Departamento de Facturación
                Rescate Vial CR.
                """, false);

        // ADJUNTAR DOCUMENTO PDF

        helper.addAttachment(
                nombreArchivo,
                new ByteArrayResource(pdf),
                "application/pdf");

        // ENVIAR CORREO ELECTRONICO

        mailSender.send(mensaje);
    }
}
