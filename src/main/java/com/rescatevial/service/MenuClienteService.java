package com.rescatevial.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/*
 * MENU LATERAL DEL PORTAL DEL CLIENTE
 *
 * DESCRIPCION:
 * DATOS QUE EL MENU MUESTRA EN TODAS LAS PAGINAS DEL CLIENTE.
 * SE CONSULTA DESDE THYMELEAF (${@menuCliente...}) SOLO CUANDO
 * EL MENU SE DIBUJA.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Component("menuCliente")
public class MenuClienteService {

        private static final Logger LOGGER = LoggerFactory.getLogger(MenuClienteService.class);

        private final PortalClienteService portal;
        private final ObjectProvider<FacturacionIncidenteService> facturacion;

        public MenuClienteService(
                        PortalClienteService portal,
                        ObjectProvider<FacturacionIncidenteService> facturacion) {

                this.portal = portal;
                this.facturacion = facturacion;
        }

        /*
         * CANTIDAD DE FACTURAS PENDIENTES DEL CLIENTE ACTUAL.
         * SI NO SE PUEDE CONSULTAR, DEVUELVE 0 Y EL MENU NO MUESTRA EL CIRCULO.
         */
        public long facturasPendientes() {

                FacturacionIncidenteService servicio = facturacion.getIfAvailable();

                if (servicio == null) {
                        return 0;
                }

                try {

                        Long idUsuario = portal.actual(
                                        SecurityContextHolder.getContext().getAuthentication()).getId();

                        return servicio.listarFacturasPorCliente(idUsuario).stream()
                                        .filter(factura -> factura != null
                                                        && factura.getIdFactura() != null
                                                        && factura.isPendiente())
                                        .map(factura -> factura.getIdFactura())
                                        .distinct()
                                        .count();

                } catch (RuntimeException ex) {

                        LOGGER.warn("NO SE PUDO CONTAR LAS FACTURAS PENDIENTES DEL MENU", ex);

                        return 0;
                }
        }
}
