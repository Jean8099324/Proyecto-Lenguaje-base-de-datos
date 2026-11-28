package com.rescatevial.service;

import com.rescatevial.domain.Poliza;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.repository.PolizaRepository;
import com.rescatevial.repository.VehiculoRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PolizaService {
    private final PolizaRepository repository;
    private final AseguradoraService aseguradoras;
    private final VehiculoRepository vehiculos;

    public PolizaService(PolizaRepository repository, AseguradoraService aseguradoras,
            VehiculoRepository vehiculos) {
        this.repository = repository;
        this.aseguradoras = aseguradoras;
        this.vehiculos = vehiculos;
    }

    public List<Poliza> listar() { return repository.listar(); }

    public Optional<Poliza> buscar(Long id) { return repository.buscar(id); }

    public List<Vehiculo> vehiculos() { return vehiculos.listar(); }

    @Transactional
    public void guardar(Poliza p) {
        if (p.getFechaInicio().isAfter(p.getFechaVencimiento()))
            throw new IllegalArgumentException("La fecha de vencimiento no puede ser anterior al inicio.");
        var aseguradora = aseguradoras.buscar(p.getIdAseguradora())
                .orElseThrow(() -> new IllegalArgumentException("La aseguradora seleccionada no existe."));
        if (p.getId() == null && !aseguradora.isActiva())
            throw new IllegalArgumentException("Seleccione una aseguradora activa.");
        if (vehiculos.buscar(p.getIdVehiculo()).isEmpty())
            throw new IllegalArgumentException("El vehículo seleccionado no existe.");
        if (p.getId() == null) repository.insertar(p);
        else {
            buscar(p.getId()).orElseThrow(() -> new IllegalArgumentException("La póliza no existe."));
            repository.actualizar(p);
        }
    }

    @Transactional
    public void desactivar(Long id) {
        buscar(id).orElseThrow(() -> new IllegalArgumentException("La póliza no existe."));
        repository.desactivar(id);
    }
}
