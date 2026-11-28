package com.rescatevial.service;

import com.rescatevial.domain.Aseguradora;
import com.rescatevial.repository.AseguradoraRepository;
import java.util.List;
import java.util.Optional;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class AseguradoraService {
    private final AseguradoraRepository repository;

    public AseguradoraService(AseguradoraRepository repository) {
        this.repository = repository;
    }

    public List<Aseguradora> listar() { return repository.listar(); }

    public Optional<Aseguradora> buscar(Long id) { return repository.buscar(id); }

    @Transactional
    public void guardar(Aseguradora a) {
        if (a.getId() == null) repository.insertar(a);
        else {
            buscar(a.getId()).orElseThrow(() -> new IllegalArgumentException("La aseguradora no existe."));
            repository.actualizar(a);
        }
    }

    @Transactional
    public void desactivar(Long id) {
        buscar(id).orElseThrow(() -> new IllegalArgumentException("La aseguradora no existe."));
        repository.desactivar(id);
    }
}
