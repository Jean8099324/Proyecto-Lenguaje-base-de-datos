package com.rescatevial.service;

import com.rescatevial.domain.Taller;
import com.rescatevial.repository.TallerRepository;
import com.rescatevial.repository.IncidenteRepository;
import java.util.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class TallerService {
    private final TallerRepository repository;
    private final IncidenteRepository ubicaciones;
    public TallerService(TallerRepository repository, IncidenteRepository ubicaciones) {
        this.repository = repository;
        this.ubicaciones = ubicaciones;
    }
    public List<Taller> listar() { return repository.findAll(); }
    public Optional<Taller> buscar(Long id) { return repository.findById(id); }
    public List<Taller> disponibles(Long actual) {
        return listar().stream().filter(t -> t.isActivo() || Objects.equals(t.getId(), actual)).toList();
    }
    public void validarAsignacion(Long id, Long actual) {
        if (id == null) return;
        Taller taller = buscar(id).orElseThrow(() -> new IllegalArgumentException("El taller seleccionado no existe."));
        if (!taller.isActivo() && !Objects.equals(id, actual))
            throw new IllegalArgumentException("Seleccione un taller activo.");
    }
    @Transactional
    public void guardar(Taller t) {
        if (t.getId() != null && buscar(t.getId()).isEmpty())
            throw new IllegalArgumentException("El taller ya no existe.");
        if (!Set.of(1L, 2L).contains(t.getIdEstado()))
            throw new IllegalArgumentException("Seleccione un estado válido.");
        if (ubicaciones.findProvinces().stream().noneMatch(p -> Objects.equals(p.getId(), t.getIdProvincia()))
                || ubicaciones.findCantonsByProvince(t.getIdProvincia()).stream()
                        .noneMatch(c -> Objects.equals(c.getId(), t.getIdCanton()))
                || ubicaciones.findDistrictsByCanton(t.getIdCanton()).stream()
                        .noneMatch(d -> Objects.equals(d.getId(), t.getIdDistrito())))
            throw new IllegalArgumentException("Seleccione una provincia, cantón y distrito que correspondan entre sí.");
        repository.save(t);
    }
    @Transactional
    public void desactivar(Long id) {
        buscar(id).orElseThrow(() -> new IllegalArgumentException("El taller no existe."));
        repository.deactivate(id);
    }
}
