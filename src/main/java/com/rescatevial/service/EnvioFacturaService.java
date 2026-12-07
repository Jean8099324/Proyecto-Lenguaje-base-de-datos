package com.rescatevial.service;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import com.rescatevial.repository.EnvioFacturaRepository;
import com.rescatevial.service.FacturaPdfService.DatosFacturaPdf;
import com.rescatevial.service.FacturaPdfService.LineaFacturaPdf;

/* RESCATE VIAL CR - SERVICIO DE ENVIO DE FACTURAS PDF */
@Service
public class EnvioFacturaService {
        private static final Logger LOGGER = LoggerFactory.getLogger(EnvioFacturaService.class);
        private final EnvioFacturaRepository envioRepository;
        private final FacturaPdfService facturaPdfService;
        private final CorreoService correoService;
        private final TransaccionPagoService transaccionPagoService;
        private final TransactionTemplate transaccion;

        public EnvioFacturaService(EnvioFacturaRepository envioRepository,
                        FacturaPdfService facturaPdfService, CorreoService correoService,
                        TransaccionPagoService transaccionPagoService, PlatformTransactionManager transactionManager) {
                this.envioRepository = envioRepository;
                this.facturaPdfService = facturaPdfService;
                this.correoService = correoService;
                this.transaccionPagoService = transaccionPagoService;
                this.transaccion = new TransactionTemplate(transactionManager);
                this.transaccion.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        }

        public record ResultadoEnvio(Long idEnvio, boolean exitoso, String mensaje) {
        }

        /* GENERAR Y ENVIAR FACTURA DESPUES DE CONFIRMAR EL PAGO */
        @Transactional(propagation = Propagation.NEVER)
        public ResultadoEnvio enviarFactura(Long idTransaccion, Long idFactura, String correoDestino,
                        DatosFacturaPdf datosPdf, List<LineaFacturaPdf> detalles) {
                validarIdentificador(idTransaccion, "transaccion");
                validarIdentificador(idFactura, "factura");
                if (correoDestino == null || correoDestino.isBlank()) {
                        throw new IllegalArgumentException("El cliente no tiene un correo seleccionado.");
                }
                if (datosPdf == null || detalles == null || detalles.isEmpty()) {
                        throw new IllegalArgumentException("La informacion de la factura esta incompleta.");
                }
                if (!transaccionPagoService.facturaPagada(idFactura)) {
                        throw new IllegalStateException("La factura debe estar pagada completamente.");
                }
                String destinatario = correoDestino.trim();
                String asunto = "Factura " + idFactura + " - Rescate Vial CR";
                String nombreArchivo = "Factura-" + idFactura + ".pdf";
                // ESTADO 106 - ENVIO PENDIENTE
                Long idEnvio = transaccion.execute(
                                estado -> envioRepository.insertar(idTransaccion, destinatario, asunto, nombreArchivo));
                validarIdentificador(idEnvio, "envio");
                // ESTADO 107 - ENVIO EN PROCESO
                transaccion.executeWithoutResult(estado -> envioRepository.procesar(idEnvio));
                byte[] pdf;
                try {
                        pdf = facturaPdfService.generarPdf(idFactura, datosPdf, detalles);
                        if (pdf == null || pdf.length == 0)
                                throw new IllegalStateException("No fue posible generar la factura PDF.");
                } catch (Exception ex) {
                        return registrarFallo(idEnvio, "NO FUE POSIBLE GENERAR LA FACTURA PDF", ex);
                }
                // ENVIAR SIN MANTENER ABIERTA UNA TRANSACCION ORACLE
                try {
                        correoService.enviarFacturaPdf(destinatario, asunto, nombreArchivo, pdf);
                } catch (Exception ex) {
                        return registrarFallo(idEnvio, "NO FUE POSIBLE CONFIRMAR EL ENVIO DEL CORREO", ex);
                }
                // ESTADO 108 - ENVIO EXITOSO
                try {
                        transaccion.executeWithoutResult(estado -> envioRepository.confirmar(idEnvio));
                } catch (RuntimeException ex) {
                        LOGGER.error("CORREO ENVIADO SIN CONFIRMACION EN ORACLE | ENVIO: {}", idEnvio, ex);
                        throw new IllegalStateException(
                                        "El correo fue enviado, pero no se pudo confirmar su estado en Oracle.", ex);
                }
                LOGGER.info("FACTURA ENVIADA | FACTURA: {} | ENVIO: {}", idFactura, idEnvio);
                return new ResultadoEnvio(idEnvio, true, "Factura enviada correctamente.");
        }

        /* ESTADO 109 - ENVIO FALLIDO */
        private ResultadoEnvio registrarFallo(Long idEnvio, String mensaje, Exception error) {
                LOGGER.error("ERROR DE ENVIO | ID: {} | MENSAJE: {}", idEnvio, mensaje, error);
                transaccion.executeWithoutResult(estado -> envioRepository.fallar(idEnvio, mensaje));
                return new ResultadoEnvio(idEnvio, false, mensaje);
        }

        private void validarIdentificador(Long id, String nombre) {
                if (id == null || id <= 0)
                        throw new IllegalArgumentException("El identificador de " + nombre + " no es valido.");
        }
}
