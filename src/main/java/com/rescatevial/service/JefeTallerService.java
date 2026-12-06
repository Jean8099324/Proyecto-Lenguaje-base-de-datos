package com.rescatevial.service;

import com.rescatevial.domain.JefeTaller;
import com.rescatevial.domain.IncidenteTaller;
import com.rescatevial.repository.JefeTallerRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class JefeTallerService {

    private final JefeTallerRepository jefeTallerRepository;

    public JefeTallerService(
            JefeTallerRepository jefeTallerRepository) {

        this.jefeTallerRepository = jefeTallerRepository;
    }

    // OBTENER LOS DATOS DEL JEFE DE TALLER

    public Optional<JefeTaller> obtenerPorUsuario(Long idUsuario) {

        return jefeTallerRepository.obtenerPorUsuario(idUsuario);
    }

    // VERIFICAR SI EL USUARIO ES JEFE DE TALLER

    public boolean esJefeTaller(Long idUsuario) {

        return obtenerPorUsuario(idUsuario).isPresent();
    }

    // CONSULTAR INCIDENTES ASIGNADOS AL JEFE DE TALLER

    public List<IncidenteTaller> consultarIncidentes(Long idUsuario) {

        return jefeTallerRepository.consultarIncidentes(idUsuario);
    }

    // REGISTRAR RECEPCION DEL VEHICULO EN EL TALLER

    @Transactional(rollbackFor = Exception.class)
    public void recibirVehiculo(
            Long idIncidente,
            Long idUsuario) {

        jefeTallerRepository.recibirVehiculo(
                idIncidente,
                idUsuario);
    }

    // INICIAR DIAGNOSTICO RESPETANDO EL ORDEN FIFO

    @Transactional(rollbackFor = Exception.class)
    public void iniciarDiagnostico(
            Long idIncidente,
            Long idUsuario) {

        jefeTallerRepository.iniciarDiagnostico(
                idIncidente,
                idUsuario);
    }
}