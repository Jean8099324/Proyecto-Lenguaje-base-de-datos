package com.rescatevial.service;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import org.springframework.beans.factory.annotation.Value;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;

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
                        String nombre,
                        String contacto,
                        String conversacion) {

                if (clave == null || clave.isBlank()) {

                        throw new IllegalStateException(
                                        "Configure MAIL_PASSWORD con una clave de aplicación de Gmail.");
                }

                String saludo = saludo(nombre);
                String texto = """
                                %s

                                Este es el respaldo de tu conversación con %s en Rescate Vial CR.
                                Las horas están en hora de Costa Rica.

                                %s
                                """.formatted(saludo, contacto, conversacion);

                try {
                        // HTML con el logo incrustado (cid) y versión de texto para clientes sin HTML.
                        MimeMessage mensaje = mailSender.createMimeMessage();
                        MimeMessageHelper helper = new MimeMessageHelper(mensaje, true, "UTF-8");
                        helper.setFrom(remitente);
                        helper.setTo(destinatario);
                        helper.setSubject("Respaldo de tu chat con " + contacto + " - Rescate Vial CR");
                        helper.setText(texto, htmlRespaldoChat(saludo, contacto, conversacion));
                        helper.addInline("logo", new ClassPathResource("static/img/logo-factura.png"), "image/png");
                        mailSender.send(mensaje);
                } catch (MessagingException e) {
                        throw new IllegalStateException("No se pudo preparar el correo de respaldo.", e);
                }
        }

        // Líneas del respaldo: "===== Nombre =====" abre una conversación; "[fecha
        // hora] Autor: texto" es un mensaje;
        // cualquier otra línea continúa el mensaje anterior (mensajes de varias
        // líneas).
        private static final Pattern LINEA_MENSAJE = Pattern.compile("^\\[([^\\]]+)] ([^:]{1,120}): (.*)$");
        private static final Pattern LINEA_SECCION = Pattern.compile("^===== (.+) =====$");

        // "Hola, Andrea:" con el primer nombre en formato de nombre propio; sin nombre,
        // "Hola:".
        private static String saludo(String nombre) {
                String primero = nombre == null ? "" : nombre.strip().split("\s+")[0];
                if (primero.isEmpty())
                        return "Hola:";
                return "Hola, " + primero.substring(0, 1).toUpperCase() + primero.substring(1).toLowerCase() + ":";
        }

        private static String htmlRespaldoChat(String saludo, String contacto, String conversacion) {
                StringBuilder cuerpo = new StringBuilder();
                StringBuilder actual = null;
                for (String linea : conversacion.split("\\R")) {
                        Matcher seccion = LINEA_SECCION.matcher(linea);
                        Matcher mensaje = LINEA_MENSAJE.matcher(linea);
                        if (seccion.matches()) {
                                cerrarMensaje(cuerpo, actual);
                                actual = null;
                                cuerpo.append("<tr><td style=\"padding:18px 0 6px;font-size:13px;font-weight:700;color:#1f3347;"
                                                + "border-bottom:1px solid #e8eef3\">")
                                                .append(HtmlUtils.htmlEscape(seccion.group(1))).append("</td></tr>");
                        } else if (mensaje.matches()) {
                                cerrarMensaje(cuerpo, actual);
                                boolean propio = mensaje.group(2).equals("Yo");
                                actual = new StringBuilder();
                                actual.append("<tr><td style=\"padding:6px 0\" align=\"")
                                                .append(propio ? "right" : "left").append("\">")
                                                .append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"max-width:85%;\">")
                                                .append("<tr><td style=\"padding:9px 12px;border-radius:12px;background:")
                                                .append(propio ? "#e8f1f8" : "#f3f5f8").append(";\">")
                                                .append("<div style=\"font-size:12px;color:#5b6f82;margin-bottom:3px\"><strong style=\"color:#1f3347\">")
                                                .append(HtmlUtils.htmlEscape(propio ? "Tú" : mensaje.group(2)))
                                                .append("</strong> · ")
                                                .append(HtmlUtils.htmlEscape(mensaje.group(1))).append("</div>")
                                                .append("<div style=\"font-size:14px;line-height:1.45;color:#1f3347\">")
                                                .append(HtmlUtils.htmlEscape(mensaje.group(3)));
                        } else if (actual != null && !linea.isBlank()) {
                                actual.append("<br>").append(HtmlUtils.htmlEscape(linea));
                        }
                }
                cerrarMensaje(cuerpo, actual);
                return """
                                <!DOCTYPE html><html lang="es"><head><meta charset="UTF-8"></head>
                                <body style="margin:0;padding:0;background:#f2f5f8;font-family:'Segoe UI',Arial,sans-serif">
                                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="background:#f2f5f8;padding:24px 12px">
                                <tr><td align="center">
                                <table role="presentation" width="100%%" cellpadding="0" cellspacing="0" style="max-width:600px;background:#ffffff;border-radius:14px;overflow:hidden">
                                  <tr><td style="background:#102a43;padding:20px 24px">
                                    <table role="presentation" cellpadding="0" cellspacing="0"><tr>
                                      <td><img src="cid:logo" width="44" height="44" alt="Rescate Vial CR" style="display:block;border-radius:10px"></td>
                                      <td style="padding-left:12px;color:#ffffff;font-size:18px;font-weight:700">Rescate Vial CR
                                        <div style="font-size:12px;font-weight:400;color:#c3d3e2">Gestión de Asistencia Vial</div></td>
                                    </tr></table>
                                  </td></tr>
                                  <tr><td style="padding:24px 24px 8px">
                                    <p style="margin:0 0 14px;font-size:16px;color:#1f3347">%s</p>
                                    <h1 style="margin:0 0 6px;font-size:20px;color:#1f3347">Respaldo de tu conversación</h1>
                                    <p style="margin:0;font-size:14px;line-height:1.5;color:#5b6f82">Esta es la copia de tu chat con
                                      <strong style="color:#1f3347">%s</strong>. Las horas están en hora de Costa Rica.</p>
                                  </td></tr>
                                  <tr><td style="padding:8px 24px 24px">
                                    <table role="presentation" width="100%%" cellpadding="0" cellspacing="0">%s</table>
                                  </td></tr>
                                  <tr><td style="padding:16px 24px;background:#f7f9fb;border-top:1px solid #e8eef3;font-size:12px;line-height:1.5;color:#8a9bab">
                                    Recibiste este correo como respaldo de tu chat en Rescate Vial CR.<br>
                                    Rescate Vial CR es un proyecto académico del curso SC-504 Lenguaje de Datos.
                                  </td></tr>
                                </table>
                                </td></tr></table>
                                </body></html>
                                """
                                .formatted(HtmlUtils.htmlEscape(saludo), HtmlUtils.htmlEscape(contacto), cuerpo);
        }

        private static void cerrarMensaje(StringBuilder cuerpo, StringBuilder actual) {
                if (actual != null)
                        cuerpo.append(actual).append("</div></td></tr></table></td></tr>");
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

                String texto = """
                                Estimado cliente:

                                Le informamos que su pago ha sido
                                procesado y confirmado exitosamente en
                                nuestro sistema Rescate Vial CR.

                                Adjuntamos la factura correspondiente
                                a los servicios registrados.

                                En el documento encontrará el detalle
                                de los servicios, repuestos, importes
                                y pagos registrados en nuestro sistema.

                                Gracias por utilizar Rescate Vial CR.

                                Atentamente,

                                Departamento de Facturación
                                Rescate Vial CR.
                                """;

                String html = """
                                <!DOCTYPE html><html lang="es"><head><meta charset="UTF-8"></head>
                                <body style="margin:0;padding:0;background:#f2f5f8;font-family:'Segoe UI',Arial,sans-serif">
                                <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="background:#f2f5f8;padding:24px 12px">
                                <tr><td align="center">
                                <table role="presentation" width="100%" cellpadding="0" cellspacing="0" style="max-width:600px;background:#ffffff;border-radius:14px;overflow:hidden">
                                  <tr><td style="background:#102a43;padding:20px 24px">
                                    <table role="presentation" cellpadding="0" cellspacing="0"><tr>
                                      <td><img src="cid:logo" width="44" height="44" alt="Rescate Vial CR" style="display:block;border-radius:10px"></td>
                                      <td style="padding-left:12px;color:#ffffff;font-size:18px;font-weight:700">Rescate Vial CR
                                        <div style="font-size:12px;font-weight:400;color:#c3d3e2">Gestión de Asistencia Vial</div></td>
                                    </tr></table>
                                  </td></tr>
                                  <tr><td style="padding:24px;font-size:15px;line-height:1.6;color:#1f3347">
                                    <p>Estimado cliente:</p>
                                    <p>Le informamos que su pago ha sido procesado y confirmado exitosamente en nuestro sistema Rescate Vial CR.</p>
                                    <p>Adjuntamos la factura correspondiente a los servicios registrados.</p>
                                    <p>En el documento encontrará el detalle de los servicios, repuestos, importes y pagos registrados en nuestro sistema.</p>
                                    <p>Gracias por utilizar Rescate Vial CR.</p>
                                    <p>Atentamente,</p>
                                    <p><strong>Departamento de Facturación</strong><br>Rescate Vial CR.</p>
                                  </td></tr>
                                </table>
                                </td></tr></table>
                                </body></html>
                                """;

                helper.setText(texto, html);

                // INCORPORAR LOGO INSTITUCIONAL

                helper.addInline(
                                "logo",
                                new ClassPathResource("static/img/logo-factura.png"),
                                "image/png");

                // ADJUNTAR DOCUMENTO PDF

                helper.addAttachment(
                                nombreArchivo,
                                new ByteArrayResource(pdf),
                                "application/pdf");

                // ENVIAR CORREO ELECTRONICO

                mailSender.send(mensaje);
        }
}
