package com.rescatevial.service;

import com.rescatevial.domain.VehiculoIncidenteForm;
import com.rescatevial.repository.IncidenteRepository;
import org.junit.jupiter.api.Test;
import jakarta.validation.Validation;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class IncidenteRegistroVehiculoTest {
    @Test
    void formularioAceptaIdUsuarioNulo() {
        var form = new VehiculoIncidenteForm();
        form.setPlaca("902754");
        form.setIdMarca(1L);
        form.setIdModelo(2L);
        form.setIdAnio(3L);
        form.setIdEstado(1L);

        try (var factory = Validation.buildDefaultValidatorFactory()) {
            assertTrue(factory.getValidator().validate(form).isEmpty());
        }
    }

    @Test
    void registrarVehiculoExigeClientePropietario() {
        var repository = mock(IncidenteRepository.class);
        var service = new IncidenteService(repository, mock(EstadoService.class),
                mock(VehiculoService.class), mock(ClienteService.class), mock(TallerService.class));
        var form = new VehiculoIncidenteForm();
        form.setPlaca("902754");
        form.setIdUsuario(null);

        var error = assertThrows(IllegalArgumentException.class, () -> service.registrarVehiculo(form));
        assertEquals("Seleccione el cliente dueño del vehículo.", error.getMessage());
        verify(repository, never()).insertVehicle(any());
    }
}
