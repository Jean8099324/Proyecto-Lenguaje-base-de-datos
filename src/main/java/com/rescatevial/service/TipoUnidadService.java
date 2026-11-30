package com.rescatevial.service;

import com.rescatevial.domain.OpcionVehiculo;
import com.rescatevial.repository.TipoUnidadRepository;
import java.util.List;
import org.springframework.stereotype.Service;

@Service
public class TipoUnidadService {
    private final TipoUnidadRepository repository;

    public TipoUnidadService(TipoUnidadRepository repository) {
        this.repository = repository;
    }

    public List<OpcionVehiculo> listar() {
        return repository.findAll();
    }
}
