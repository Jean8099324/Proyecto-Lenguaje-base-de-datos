package com.rescatevial.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

/** Comparte con las vistas si el usuario actual puede administrar el sistema. */
@ControllerAdvice
public class MenuAdvice {
    @Value("${rescatevial.tecnico.simulacion:true}")
    private boolean tecnicoSimulado;

    @Value("${rescatevial.taller.personal.real:false}")
    private boolean personalTallerReal;

    @Value("${rescatevial.taller.unidades.real:false}")
    private boolean unidadTallerReal;

    @ModelAttribute("esCliente")
    public boolean esCliente(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(a -> "ROLE_CLIENT".equals(a.getAuthority()));
    }

    @ModelAttribute("sesionAutenticada")
    public boolean sesionAutenticada(Authentication authentication) {
        return authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof org.springframework.security.authentication.AnonymousAuthenticationToken);
    }

    /* true mientras el taller de personas y unidades se guarda en memoria (PersonalTallerSimulado). */
    @ModelAttribute("tallerEnMemoria")
    public boolean tallerEnMemoria() {
        return tecnicoSimulado;
    }

    /* true mientras el taller de las PERSONAS se guarda en memoria (módulo Personal). */
    @ModelAttribute("personalTallerEnMemoria")
    public boolean personalTallerEnMemoria() {
        return tecnicoSimulado && !personalTallerReal;
    }

    /* true mientras el taller de las UNIDADES se guarda en memoria (módulo Unidades). */
    @ModelAttribute("unidadTallerEnMemoria")
    public boolean unidadTallerEnMemoria() {
        return tecnicoSimulado && !unidadTallerReal;
    }

    /* Despacho (servicio al cliente): usa el chat interno y responde el chat de clientes. */
    @ModelAttribute("esDespacho")
    public boolean esDespacho(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_SERVICIO_CLIENTE".equals(authority.getAuthority()));
    }

    @ModelAttribute("esAdministrador")
    public boolean esAdministrador(Authentication authentication) {
        return authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
    }
}
