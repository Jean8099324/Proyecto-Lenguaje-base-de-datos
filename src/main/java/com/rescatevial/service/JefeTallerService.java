package com.rescatevial.service;

import com.rescatevial.domain.JefeTaller;
import com.rescatevial.domain.IncidenteTaller;
import com.rescatevial.domain.RepuestoDiagnostico;
import com.rescatevial.repository.JefeTallerRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JefeTallerService {
    private final JefeTallerRepository jefeTallerRepository;

    public JefeTallerService(JefeTallerRepository jefeTallerRepository) {
        this.jefeTallerRepository = jefeTallerRepository;
    }

    public Optional<JefeTaller> obtenerPorUsuario(Long idUsuario) {
        return jefeTallerRepository.obtenerPorUsuario(idUsuario);
    }

    public boolean esJefeTaller(Long idUsuario) {
        return obtenerPorUsuario(idUsuario).isPresent();
    }

    public List<IncidenteTaller> consultarIncidentes(Long idUsuario) {
        return jefeTallerRepository.consultarIncidentes(idUsuario);
    }

    @Transactional(rollbackFor = Exception.class)
    public void recibirVehiculo(Long idIncidente, Long idUsuario) {
        jefeTallerRepository.recibirVehiculo(idIncidente, idUsuario);
    }

    @Transactional(rollbackFor = Exception.class)
    public void iniciarDiagnostico(Long idIncidente, Long idUsuario) {
        jefeTallerRepository.iniciarDiagnostico(idIncidente, idUsuario);
    }

    @Transactional(rollbackFor = Exception.class)
    public void iniciarReparacion(Long idIncidente, Long idUsuario) {
        jefeTallerRepository.iniciarReparacion(idIncidente, idUsuario);
    }

    @Transactional(rollbackFor = Exception.class)
    public void finalizarReparacion(Long idIncidente, Long idUsuario) {
        jefeTallerRepository.finalizarReparacion(idIncidente, idUsuario);
    }

    @Transactional(rollbackFor = Exception.class)
    public void entregarVehiculo(Long idIncidente, Long idUsuario) {
        jefeTallerRepository.entregarVehiculo(idIncidente, idUsuario);
    }

    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> consultarGestion(Long idIncidente, Long idUsuario) {
        return jefeTallerRepository.consultarGestion(idIncidente, idUsuario);
    }

    @Transactional(rollbackFor = Exception.class)
    public void consumirRepuesto(Long idIncidente, Long idUsuario, Long idReserva) {
        jefeTallerRepository.consumirRepuesto(idIncidente, idUsuario, idReserva);
    }

    @Transactional(readOnly = true)
    public List<RepuestoDiagnostico> consultarRepuestos(Long idIncidente, Long idUsuario) {
        return jefeTallerRepository.consultarRepuestos(idIncidente, idUsuario);
    }

    @Transactional(readOnly = true)
    public List<Long> consultarEntregables(Long idUsuario) {
        return jefeTallerRepository.consultarEntregables(idUsuario);
    }

    @Transactional(readOnly = true)
    public List<java.util.Map<String, Object>> consultarHistorialReparaciones(Long idUsuario) {
        return jefeTallerRepository.consultarHistorialReparaciones(idUsuario);
    }

    @Transactional(rollbackFor = Exception.class)
    public Long generarProforma(Long idIncidente, Long idUsuario, String descripcion,
            java.math.BigDecimal horas, java.time.LocalDate fechaEntrega,
            List<Long> idsRepuestos, List<Long> cantidades) {
        if (descripcion == null || descripcion.isBlank() || descripcion.length() > 500
                || horas == null || horas.signum() <= 0 || fechaEntrega == null
                || fechaEntrega.isBefore(java.time.LocalDate.now(java.time.ZoneId.of("America/Costa_Rica")))) {
            throw new IllegalArgumentException("Complete el diagnostico, las horas y la fecha de entrega valida.");
        }
        if (idsRepuestos.size() != cantidades.size())
            throw new IllegalArgumentException("La seleccion de repuestos no es valida.");
        List<RepuestoDiagnostico> disponibles = consultarRepuestos(idIncidente, idUsuario);
        java.util.Map<Long, Long> seleccion = new java.util.TreeMap<>();
        for (int i = 0; i < idsRepuestos.size(); i++) {
            Long id = idsRepuestos.get(i);
            Long cantidad = cantidades.get(i);
            if (id == null || cantidad == null || cantidad < 0 || seleccion.containsKey(id))
                throw new IllegalArgumentException("Cantidad o repuesto no valido.");
            RepuestoDiagnostico repuesto = disponibles.stream().filter(r -> id.equals(r.idRepuesto())).findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Repuesto no compatible."));
            if (cantidad > Math.max(0, repuesto.cantidadDisponible()))
                throw new IllegalArgumentException("Existencias insuficientes para " + repuesto.nombre());
            seleccion.put(id, cantidad);
        }
        Long idProforma = jefeTallerRepository.registrarDiagnostico(idIncidente, idUsuario, descripcion.trim(), horas,
                fechaEntrega);
        for (var entrada : seleccion.entrySet())
            if (entrada.getValue() > 0)
                jefeTallerRepository.registrarRepuesto(idIncidente, idUsuario, idProforma, entrada.getKey(),
                        entrada.getValue());
        jefeTallerRepository.finalizarDiagnostico(idIncidente, idUsuario, idProforma);
        return idProforma;
    }
}
