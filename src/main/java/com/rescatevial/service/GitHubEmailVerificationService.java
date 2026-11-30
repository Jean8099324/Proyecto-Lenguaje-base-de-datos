package com.rescatevial.service;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Service;

/** Verificación de correo del registro con GitHub; la lógica vive en {@link VerificacionCorreoService}. */
@Service
public class GitHubEmailVerificationService {
    private static final String FLUJO = "githubRegistration";

    private final VerificacionCorreoService verificacion;

    public GitHubEmailVerificationService(VerificacionCorreoService verificacion) {
        this.verificacion = verificacion;
    }

    public void enviar(HttpSession session, String correoDestino) {
        verificacion.enviar(session, FLUJO, correoDestino);
    }

    public String verificar(HttpSession session, String correoIngresado, String codigoIngresado) {
        return verificacion.verificar(session, FLUJO, correoIngresado, codigoIngresado);
    }

    public String correoPendiente(HttpSession session) {
        return verificacion.correoPendiente(session, FLUJO);
    }

    public void clear(HttpSession session) {
        verificacion.clear(session, FLUJO);
    }
}
