package com.rescatevial.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.ConceptoServicio;
import com.rescatevial.domain.ServicioIncidente;
import com.rescatevial.repository.ServicioIncidenteRepository;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: SERVICIO PARA ADMINISTRAR
 * LOS CONCEPTOS DE COBRO Y LOS TRABAJOS
 * REALIZADOS EN LOS INCIDENTES.
 */

@Service
public class ServicioIncidenteService {

    private final ServicioIncidenteRepository servicioRepository;
    private final IncidenteService incidenteService;

    // INYECCION DE DEPENDENCIAS
    public ServicioIncidenteService(
            ServicioIncidenteRepository servicioRepository,
            IncidenteService incidenteService) {

        this.servicioRepository = servicioRepository;
        this.incidenteService = incidenteService;
    }

    // ------------------------------------------ CONCEPTOS DE COBRO

    // CONSULTAR TODOS LOS CONCEPTOS DE COBRO
    @Transactional(readOnly = true)
    public List<ConceptoServicio> listarConceptos() {

        return servicioRepository.listarConceptos();
    }

    // CONSULTAR LOS CONCEPTOS ACTIVOS
    @Transactional(readOnly = true)
    public List<ConceptoServicio> listarConceptosActivos() {

        return servicioRepository.listarConceptosActivos();
    }

    // CONSULTAR UN CONCEPTO POR SU ID
    @Transactional(readOnly = true)
    public Optional<ConceptoServicio> buscarConceptoPorId(
            Long idConcepto) {

        validarIdentificador(
                idConcepto,
                "concepto");

        return servicioRepository.buscarConceptoPorId(
                idConcepto);
    }

    // ------------------------------------------ SERVICIOS DE INCIDENTES

    // CONSULTAR TODOS LOS SERVICIOS DE UN INCIDENTE
    @Transactional(readOnly = true)
    public List<ServicioIncidente> listarPorIncidente(
            Long idIncidente) {

        validarIdentificador(
                idIncidente,
                "incidente");

        return servicioRepository.listarPorIncidente(
                idIncidente);
    }

    // CONSULTAR LOS SERVICIOS ACTIVOS
    @Transactional(readOnly = true)
    public List<ServicioIncidente> listarActivosPorIncidente(
            Long idIncidente) {

        validarIdentificador(
                idIncidente,
                "incidente");

        return servicioRepository.listarActivosPorIncidente(
                idIncidente);
    }

    // CONSULTAR UN SERVICIO POR SU ID
    @Transactional(readOnly = true)
    public Optional<ServicioIncidente> buscarServicioPorId(
            Long idIncidente,
            Long idServicio) {

        validarIdentificador(
                idIncidente,
                "incidente");

        validarIdentificador(
                idServicio,
                "servicio");

        return servicioRepository.buscarServicioPorId(
                idIncidente,
                idServicio);
    }

    // CALCULAR EL TOTAL DE LOS SERVICIOS ACTIVOS
    @Transactional(readOnly = true)
    public BigDecimal obtenerTotalServicios(
            Long idIncidente) {

        validarIdentificador(
                idIncidente,
                "incidente");

        return servicioRepository.obtenerTotalServicios(
                idIncidente);
    }

    // ------------------------------------------ REGISTRO DE SERVICIOS

    // REGISTRAR UN SERVICIO REALIZADO EN UN INCIDENTE
    @Transactional(rollbackFor = Exception.class)
    public void registrarServicio(
            Long idIncidente,
            Long idConcepto,
            BigDecimal cantidad) {

        // VALIDAR LOS IDENTIFICADORES
        validarIdentificador(
                idIncidente,
                "incidente");

        validarIdentificador(
                idConcepto,
                "concepto");

        // VALIDAR LA CANTIDAD DEL SERVICIO
        validarCantidad(cantidad);

        // VERIFICAR QUE EL INCIDENTE EXISTA
        incidenteService.buscar(idIncidente)
                .orElseThrow(() -> new IllegalArgumentException(
                        "El incidente indicado no existe."));

        // CONSULTAR EL CONCEPTO DE COBRO
        ConceptoServicio concepto = servicioRepository.buscarConceptoPorId(
                idConcepto)

                .orElseThrow(() -> new IllegalArgumentException(
                        "El concepto de cobro no existe."));

        // VERIFICAR QUE EL CONCEPTO ESTE DISPONIBLE
        if (!concepto.isDisponible()) {

            throw new IllegalArgumentException(
                    "El concepto de cobro no esta disponible.");
        }

        // VALIDAR EL PRECIO REGISTRADO EN ORACLE
        validarPrecio(
                concepto.getPrecioUnitario());

        // CREAR EL SERVICIO DEL INCIDENTE
        ServicioIncidente servicio = new ServicioIncidente();

        servicio.setIdIncidente(
                idIncidente);

        servicio.setIdConcepto(
                idConcepto);

        servicio.setNombreConcepto(
                concepto.getNombreConcepto());

        servicio.setDescripcion(
                concepto.getDescripcion());

        servicio.setCantidad(
                cantidad);

        servicio.setPrecioUnitarioAplicado(
                concepto.getPrecioUnitario());

        servicio.setIdEstado(
                ServicioIncidente.ACTIVO);

        // VALIDAR EL SUBTOTAL DEL SERVICIO
        validarSubtotal(
                servicio.getSubtotal());

        // REGISTRAR MEDIANTE PROCEDIMIENTO ALMACENADO
        servicioRepository.insertar(servicio);
    }

    // ------------------------------------------ SERVICIOS DE TALLER

    // REGISTRAR UN SERVICIO CON SU TARIFA APLICADA
    @Transactional(rollbackFor = Exception.class)
    public void registrarServicioConTarifa(
            Long idIncidente,
            Long idConcepto,
            BigDecimal cantidad,
            BigDecimal precioUnitario) {

        // VALIDAR LOS IDENTIFICADORES
        validarIdentificador(
                idIncidente,
                "incidente");

        validarIdentificador(
                idConcepto,
                "concepto");

        // VALIDAR LA CANTIDAD DEL SERVICIO
        validarCantidad(cantidad);

        // VALIDAR EL PRECIO UNITARIO APLICADO
        validarPrecio(precioUnitario);

        // VERIFICAR QUE EL INCIDENTE EXISTA
        incidenteService.buscar(idIncidente)
                .orElseThrow(() -> new IllegalArgumentException(
                        "El incidente indicado no existe."));

        // CONSULTAR EL CONCEPTO DE COBRO
        ConceptoServicio concepto = servicioRepository.buscarConceptoPorId(
                idConcepto)

                .orElseThrow(() -> new IllegalArgumentException(
                        "El concepto de cobro no existe."));

        // VERIFICAR QUE EL CONCEPTO ESTE DISPONIBLE
        if (!concepto.isDisponible()) {

            throw new IllegalStateException(
                    "El concepto de cobro no esta disponible.");
        }

        // VALIDAR EL SUBTOTAL DEL SERVICIO
        validarSubtotal(
                cantidad.multiply(precioUnitario));

        // CONSULTAR LOS SERVICIOS EXISTENTES
        List<ServicioIncidente> existentes = servicioRepository
                .listarActivosPorIncidente(
                        idIncidente)

                .stream()

                .filter(servicio -> idConcepto.equals(
                        servicio.getIdConcepto()))

                .toList();

        // VERIFICAR SI EL SERVICIO YA ESTA REGISTRADO
        if (!existentes.isEmpty()) {

            // VERIFICAR QUE EXISTA UN UNICO SERVICIO
            if (existentes.size() == 1) {

                ServicioIncidente existente = existentes.get(0);

                // VERIFICAR QUE LOS IMPORTES COINCIDAN
                if (existente.isFacturable()

                        && existente.getCantidad()
                                .compareTo(cantidad) == 0

                        && existente.getPrecioUnitarioAplicado()
                                .compareTo(precioUnitario) == 0) {

                    // REUTILIZAR EL SERVICIO EXISTENTE
                    return;
                }
            }

            // EVITAR REGISTRAR EL MISMO CONCEPTO
            // CON CANTIDADES O PRECIOS DIFERENTES
            throw new IllegalStateException(
                    "El concepto ya tiene un servicio "
                            + "registrado con otros importes.");
        }

        // CREAR EL SERVICIO DEL INCIDENTE
        ServicioIncidente servicio = new ServicioIncidente();

        servicio.setIdIncidente(
                idIncidente);

        servicio.setIdConcepto(
                idConcepto);

        servicio.setNombreConcepto(
                concepto.getNombreConcepto());

        servicio.setDescripcion(
                concepto.getDescripcion());

        servicio.setCantidad(
                cantidad);

        servicio.setPrecioUnitarioAplicado(
                precioUnitario);

        servicio.setIdEstado(
                ServicioIncidente.ACTIVO);

        // VALIDAR EL SUBTOTAL DEL SERVICIO
        validarSubtotal(
                servicio.getSubtotal());

        // REGISTRAR MEDIANTE PROCEDIMIENTO ALMACENADO
        servicioRepository.insertar(servicio);

        // VERIFICAR LOS SERVICIOS REGISTRADOS EN ORACLE
        List<ServicioIncidente> registrados = servicioRepository
                .listarActivosPorIncidente(
                        idIncidente)

                .stream()

                .filter(registro -> idConcepto.equals(
                        registro.getIdConcepto()))

                .toList();

        // VERIFICAR QUE EXISTA UN UNICO REGISTRO
        if (registrados.size() != 1) {

            throw new IllegalStateException(
                    "No se pudo verificar el registro del servicio.");
        }

        // OBTENER EL SERVICIO REGISTRADO
        ServicioIncidente registrado = registrados.get(0);

        // VERIFICAR LOS DATOS REGISTRADOS
        if (!registrado.isFacturable()

                || registrado.getCantidad()
                        .compareTo(cantidad) != 0

                || registrado.getPrecioUnitarioAplicado()
                        .compareTo(precioUnitario) != 0) {

            throw new IllegalStateException(
                    "Los datos del servicio registrado "
                            + "no coinciden con los importes indicados.");
        }
    }

    // ------------------------------------------ VALIDACIONES

    // VALIDAR IDENTIFICADORES
    private static void validarIdentificador(
            Long id,
            String nombre) {

        if (id == null || id <= 0) {

            throw new IllegalArgumentException(
                    "El identificador de "
                            + nombre
                            + " no es valido.");
        }
    }

    // VALIDAR LA CANTIDAD DEL SERVICIO
    private static void validarCantidad(
            BigDecimal cantidad) {

        if (cantidad == null
                || cantidad.signum() <= 0) {

            throw new IllegalArgumentException(
                    "La cantidad debe ser mayor que cero.");
        }

        if (cantidad.stripTrailingZeros().scale() > 2) {

            throw new IllegalArgumentException(
                    "La cantidad no puede tener mas de dos decimales.");
        }

        if (cantidad.compareTo(
                new BigDecimal("99999999.99")) > 0) {

            throw new IllegalArgumentException(
                    "La cantidad supera el limite permitido.");
        }
    }

    // VALIDAR EL PRECIO UNITARIO
    private static void validarPrecio(
            BigDecimal precio) {

        if (precio == null
                || precio.signum() < 0) {

            throw new IllegalArgumentException(
                    "El precio del servicio no es valido.");
        }

        if (precio.stripTrailingZeros().scale() > 4) {

            throw new IllegalArgumentException(
                    "El precio no puede tener mas de cuatro decimales.");
        }

        if (precio.compareTo(
                new BigDecimal("999999.9999")) > 0) {

            throw new IllegalArgumentException(
                    "El precio supera el limite permitido.");
        }
    }

    // VALIDAR EL SUBTOTAL PARA LA FACTURACION
    private static void validarSubtotal(
            BigDecimal subtotal) {

        if (subtotal == null
                || subtotal.signum() < 0) {

            throw new IllegalArgumentException(
                    "El subtotal del servicio no es valido.");
        }

        if (subtotal.stripTrailingZeros().scale() > 4) {

            throw new IllegalArgumentException(
                    "El subtotal no puede tener mas de cuatro decimales.");
        }

        if (subtotal.compareTo(
                new BigDecimal("999999.9999")) > 0) {

            throw new IllegalArgumentException(
                    "El subtotal supera el limite de facturacion.");
        }
    }
}