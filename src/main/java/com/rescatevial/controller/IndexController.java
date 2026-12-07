package com.rescatevial.controller;

import com.rescatevial.chat.ConsumoIA;
import com.rescatevial.SecurityConfig;
import com.rescatevial.service.DashboardService;
import java.util.Locale;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class IndexController {

    private final DashboardService dashboardService;
    private final boolean githubDisponible;

    private final ConsumoIA consumoIA;

    public IndexController(DashboardService dashboardService,
            ObjectProvider<ClientRegistrationRepository> clientesOAuth,
            ConsumoIA consumoIA) {
        this.dashboardService = dashboardService;
        this.consumoIA = consumoIA;
        this.githubDisponible = clientesOAuth.getIfAvailable() != null;
    }

    @GetMapping({ "/", "/login" })
    public String login(Authentication authentication, Model model) {
        if (authentication != null && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)) {
            return "redirect:" + SecurityConfig.paginaInicio(authentication);
        }
        model.addAttribute("githubDisponible", githubDisponible);
        return "auth/login";
    }

    @GetMapping("/acerca-de")
    public String acercaDe(Authentication authentication, Model model) {
        boolean administrador = authentication.getAuthorities().stream()
                .anyMatch(authority -> "ROLE_ADMIN".equals(authority.getAuthority()));
        model.addAttribute("esAdministrador", administrador);
        model.addAttribute("portalCliente", !administrador);
        // El consumo de la IA (costo interno) solo lo ven los administradores.
        if (administrador)
            model.addAttribute("consumoIA", consumoIA.resumen());
        return "acerca-de/index";
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {

        // Saludo según la hora de Costa Rica (el servidor trabaja en UTC).
        int hora = java.time.LocalTime.now(java.time.ZoneId.of("America/Costa_Rica")).getHour();
        model.addAttribute("saludo", hora < 12 ? "Buenos días" : hora < 19 ? "Buenas tardes" : "Buenas noches");

        var datos = dashboardService.cargarDashboard();
        model.addAttribute("dashboardActualizado", java.time.Instant.now().toString());
        long totalUnidades = datos.totalUnidades();
        long disponibles = datos.unidadesDisponibles();
        long asignadas = datos.unidadesAsignadas();
        long enServicio = datos.unidadesEnServicio();
        model.addAttribute("clientesRegistrados", datos.totalClientes());
        model.addAttribute("incidentesRegistrados", datos.totalIncidentes());
        model.addAttribute("unidadesRegistradas", totalUnidades);
        model.addAttribute("incidentesEnAtencion", datos.incidentesEnAtencion());
        model.addAttribute("incidentesRecientes", datos.incidentesRecientes());
        long fueraOperacion = datos.unidadesFueraOperacion();

        model.addAttribute("unidadesDisponibles", disponibles);
        model.addAttribute("unidadesAsignadas", asignadas);
        model.addAttribute("unidadesEnServicio", enServicio);
        model.addAttribute("unidadesFueraOperacion", fueraOperacion);

        // Conserva los tres colores originales; solo calcula proporciones reales.
        double anguloDisponible = totalUnidades > 0 ? 360.0 * disponibles / totalUnidades : 0;
        double anguloAsignadas = totalUnidades > 0
                ? 360.0 * (disponibles + asignadas) / totalUnidades
                : 0;
        double anguloServicio = totalUnidades > 0
                ? 360.0 * (disponibles + asignadas + enServicio) / totalUnidades
                : 0;
        String estiloGrafico = String.format(Locale.ROOT,
                "background: conic-gradient(#2c9b5f 0deg %.3fdeg, "
                        + "#e2a526 %.3fdeg %.3fdeg, #3979c5 %.3fdeg %.3fdeg, "
                        + "#d9dee3 %.3fdeg 360deg)",
                anguloDisponible, anguloDisponible, anguloAsignadas, anguloAsignadas,
                anguloServicio, anguloServicio);
        model.addAttribute("estiloGraficoUnidades", estiloGrafico);

        return "dashboard/index";
    }

    @GetMapping("/api/dashboard")
    @org.springframework.web.bind.annotation.ResponseBody
    public org.springframework.http.ResponseEntity<EstadoDashboard> estadoDashboard() {
        var datos = dashboardService.cargarDashboard();
        return org.springframework.http.ResponseEntity.ok()
                .cacheControl(org.springframework.http.CacheControl.noStore())
                .body(new EstadoDashboard(datos, java.time.Instant.now().toString()));
    }

    public record EstadoDashboard(com.rescatevial.domain.DashboardData datos, String actualizado) {}
}
