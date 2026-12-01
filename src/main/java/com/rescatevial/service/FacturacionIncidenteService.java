package com.rescatevial.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.DetalleProforma;
import com.rescatevial.domain.DetalleReparacion;
import com.rescatevial.domain.FacturacionIncidente;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Proforma;
import com.rescatevial.domain.Reparacion;
import com.rescatevial.domain.Repuesto;
import com.rescatevial.domain.ServicioIncidente;

/*
 * PROYECTO RESCATE VIAL CR
 *
 * DESCRIPCION: SERVICIO PARA INTEGRAR LOS
 * INCIDENTES, SERVICIOS, REPARACIONES,
 * REPUESTOS, PROFORMAS Y FACTURAS
 * MEDIANTE PROCEDIMIENTOS ALMACENADOS DE ORACLE.
 */

@Service
public class FacturacionIncidenteService {

        private final IncidenteService incidenteService;
        private final ServicioIncidenteService servicioIncidenteService;
        private final ProformaService proformaService;
        private final ReparacionService reparacionService;
        private final DetalleReparacionService detalleReparacionService;
        private final RepuestoService repuestoService;

        // CONSTANTES DE FACTURACION

        private static final Long ESTADO_ACTIVO = 1L;

        private static final Long CONCEPTO_MANO_OBRA_TALLER = 6L;

        private static final BigDecimal LIMITE_IMPORTE = new BigDecimal("999999.9999");

        // INYECCION DE DEPENDENCIAS

        public FacturacionIncidenteService(
                        IncidenteService incidenteService,
                        ServicioIncidenteService servicioIncidenteService,
                        ProformaService proformaService,
                        ReparacionService reparacionService,
                        DetalleReparacionService detalleReparacionService,
                        RepuestoService repuestoService) {

                this.incidenteService = incidenteService;

                this.servicioIncidenteService = servicioIncidenteService;

                this.proformaService = proformaService;

                this.reparacionService = reparacionService;

                this.detalleReparacionService = detalleReparacionService;

                this.repuestoService = repuestoService;
        }

        // ------------------------------------------ CONSULTAS

        // CONSULTAR LOS SERVICIOS ACTIVOS DEL INCIDENTE

        @Transactional(readOnly = true)
        public List<ServicioIncidente> listarServicios(
                        Long idIncidente) {

                validarIncidente(idIncidente);

                return servicioIncidenteService
                                .listarActivosPorIncidente(idIncidente);
        }

        // CONSULTAR LAS PROFORMAS DEL INCIDENTE

        @Transactional(readOnly = true)
        public List<Proforma> listarProformas(
                        Long idIncidente) {

                validarIncidente(idIncidente);

                return proformaService.listarPorIncidente(
                                idIncidente);
        }

        // CONSULTAR LAS FACTURAS DEL INCIDENTE

        @Transactional(readOnly = true)
        public List<FacturacionIncidente> listarFacturas(
                        Long idIncidente) {

                validarIncidente(idIncidente);

                return incidenteService.facturacion(
                                idIncidente);
        }

        /*
         * CONSULTAR LAS FACTURAS DEL CLIENTE
         *
         * DESCRIPCION:
         * RECUPERA LA FACTURACION DE TODOS LOS
         * INCIDENTES ASOCIADOS AL CLIENTE.
         *
         * UTILIZA LA CONSULTA AGRUPADA PARA EVITAR
         * REPETIR LOS PROCEDIMIENTOS ALMACENADOS
         * DE VENTAS, FACTURAS, ESTADOS Y PAGOS.
         *
         * EL IDENTIFICADOR DEL CLIENTE DEBE PROVENIR
         * DE LA SESION AUTENTICADA.
         *
         * LA VALIDACION DE PERTENENCIA SE REALIZA
         * MEDIANTE EL SERVICIO DE INCIDENTES.
         *
         * NO ALMACENA INFORMACION FINANCIERA EN CACHE.
         */

        @Transactional(readOnly = true)
        public List<FacturacionIncidente> listarFacturasPorCliente(
                        Long idUsuario) {

                // VALIDAR IDENTIFICADOR DEL CLIENTE

                validarIdentificador(
                                idUsuario,
                                "cliente");

                // CONSULTAR FACTURACION AGRUPADA

                List<FacturacionIncidente> facturacion = incidenteService.facturacionPorCliente(
                                idUsuario);

                // VALIDAR RESULTADO DE LA CONSULTA

                if (facturacion == null) {

                        throw new IllegalStateException(
                                        "No se pudo consultar "
                                                        + "la facturacion del cliente.");
                }

                // DEVOLVER UNICAMENTE REGISTROS CON FACTURA

                return facturacion.stream()

                                .filter(registro -> registro.getIdFactura() != null)

                                .toList();
        }

        // CONSULTAR EL TOTAL DE LOS SERVICIOS

        @Transactional(readOnly = true)
        public BigDecimal obtenerTotalServicios(
                        Long idIncidente) {

                validarIncidente(idIncidente);

                return servicioIncidenteService
                                .obtenerTotalServicios(idIncidente);
        }

        // CONSULTAR LAS REPARACIONES DEL INCIDENTE

        @Transactional(readOnly = true)
        public List<Reparacion> listarReparaciones(
                        Long idIncidente) {

                validarIncidente(idIncidente);

                return reparacionService.getReparaciones()

                                .stream()

                                .filter(reparacion -> idIncidente.equals(
                                                reparacion.getIdIncidente()))

                                .toList();
        }

        // CONSULTAR LOS REPUESTOS DE UNA REPARACION

        @Transactional(readOnly = true)
        public List<DetalleReparacion> listarRepuestosReparacion(
                        Long idReparacion) {

                validarIdentificador(
                                idReparacion,
                                "reparacion");

                return detalleReparacionService.getDetalles()

                                .stream()

                                .filter(detalle -> idReparacion.equals(
                                                detalle.getIdReparacion()))

                                .filter(detalle -> ESTADO_ACTIVO.equals(
                                                detalle.getEstado()))

                                .toList();
        }

        // ------------------------------------------ PROFORMAS

        // GENERAR UNA PROFORMA DE SERVICIOS EN CARRETERA

        @Transactional(rollbackFor = Exception.class)
        public Proforma generarProformaServicios(
                        Long idIncidente) {

                Incidente incidente = validarIncidente(idIncidente);

                validarNuevaProforma(
                                incidente,
                                idIncidente);

                // VERIFICAR QUE NO REQUIERA COSTOS DEL TALLER

                if (incidente.getIdTaller() != null
                                || !listarReparaciones(idIncidente).isEmpty()) {

                        throw new IllegalStateException(
                                        "El incidente requiere integrar "
                                                        + "los costos del taller.");
                }

                // OBTENER LOS SERVICIOS DEL INCIDENTE

                List<DetalleProforma> detalles = obtenerDetallesServicios(idIncidente);

                // VALIDAR Y GENERAR LA PROFORMA

                return crearProforma(
                                idIncidente,
                                detalles);
        }

        // GENERAR UNA PROFORMA COMPLETA DEL INCIDENTE

        @Transactional(rollbackFor = Exception.class)
        public Proforma generarProformaCompleta(
                        Long idIncidente) throws SQLException {

                // VALIDAR EL INCIDENTE

                Incidente incidente = validarIncidente(idIncidente);

                // VALIDAR QUE SE PUEDA GENERAR UNA PROFORMA

                validarNuevaProforma(
                                incidente,
                                idIncidente);

                // CONSULTAR LAS REPARACIONES

                List<Reparacion> reparaciones = listarReparaciones(idIncidente);

                // VERIFICAR LOS INCIDENTES TRASLADADOS AL TALLER

                if (incidente.getIdTaller() != null
                                && reparaciones.isEmpty()) {

                        throw new IllegalStateException(
                                        "El incidente no tiene "
                                                        + "reparaciones registradas.");
                }

                // REGISTRAR LA MANO DE OBRA DEL TALLER

                if (!reparaciones.isEmpty()) {

                        registrarManoObraTaller(
                                        idIncidente,
                                        reparaciones);
                }

                // OBTENER LOS SERVICIOS REGISTRADOS

                List<DetalleProforma> detalles = obtenerDetallesServicios(idIncidente);

                // AGREGAR LOS REPUESTOS UTILIZADOS

                for (Reparacion reparacion : reparaciones) {

                        detalles.addAll(
                                        obtenerDetallesRepuestos(
                                                        reparacion.getId()));
                }

                // GENERAR LA PROFORMA COMPLETA

                return crearProforma(
                                idIncidente,
                                detalles);
        }

        // ------------------------------------------ MANO DE OBRA

        // CONSOLIDAR Y REGISTRAR LA MANO DE OBRA DEL TALLER

        private void registrarManoObraTaller(
                        Long idIncidente,
                        List<Reparacion> reparaciones) {

                BigDecimal totalManoObra = BigDecimal.ZERO;

                // RECORRER LAS REPARACIONES DEL INCIDENTE

                for (Reparacion reparacion : reparaciones) {

                        validarIdentificador(
                                        reparacion.getId(),
                                        "reparacion");

                        // VERIFICAR QUE LA REPARACION ESTE FINALIZADA

                        if (reparacion.getFechaFinReparacion() == null) {

                                throw new IllegalStateException(
                                                "Existen reparaciones "
                                                                + "que no han finalizado.");
                        }

                        // OBTENER LAS HORAS TRABAJADAS

                        BigDecimal horas = reparacion.getHorasTrabajadas();

                        // OBTENER LA TARIFA APLICADA

                        BigDecimal tarifa = reparacion.getTarifaHora();

                        // VALIDAR LAS HORAS

                        if (horas == null
                                        || horas.signum() < 0) {

                                throw new IllegalStateException(
                                                "Las horas trabajadas no son validas.");
                        }

                        // VALIDAR LA TARIFA

                        validarImporte(
                                        tarifa,
                                        "tarifa de mano de obra");

                        // CALCULAR EL COSTO DE MANO DE OBRA

                        BigDecimal costoCalculado = horas.multiply(tarifa);

                        validarImporte(
                                        costoCalculado,
                                        "costo de mano de obra");

                        // VERIFICAR EL COSTO REGISTRADO

                        if (reparacion.getCostoServicio() != null

                                        && reparacion.getCostoServicio()
                                                        .compareTo(costoCalculado) != 0) {

                                throw new IllegalStateException(
                                                "El costo registrado de la reparacion "
                                                                + "no coincide con las horas "
                                                                + "y la tarifa aplicada.");
                        }

                        // ACUMULAR EL COSTO DE MANO DE OBRA

                        totalManoObra = totalManoObra.add(costoCalculado);
                }

                // VALIDAR EL TOTAL DE MANO DE OBRA

                validarImporte(
                                totalManoObra,
                                "total de mano de obra");

                // REGISTRAR UN UNICO CONCEPTO DE MANO DE OBRA

                if (totalManoObra.signum() > 0) {

                        servicioIncidenteService
                                        .registrarServicioConTarifa(

                                                        idIncidente,

                                                        CONCEPTO_MANO_OBRA_TALLER,

                                                        BigDecimal.ONE,

                                                        totalManoObra);

                } else {

                        // EVITAR COBRAR MANO DE OBRA NO JUSTIFICADA

                        boolean existeManoObra = servicioIncidenteService
                                        .listarActivosPorIncidente(
                                                        idIncidente)

                                        .stream()

                                        .anyMatch(servicio -> CONCEPTO_MANO_OBRA_TALLER
                                                        .equals(
                                                                        servicio.getIdConcepto())

                                                        && servicio.getSubtotal()
                                                                        .signum() > 0);

                        if (existeManoObra) {

                                throw new IllegalStateException(
                                                "Existe mano de obra registrada "
                                                                + "que no coincide con "
                                                                + "los costos de reparacion.");
                        }
                }
        }

        // ------------------------------------------ DETALLES DE SERVICIOS

        // CONVERTIR LOS SERVICIOS EN DETALLES DE PROFORMA

        private List<DetalleProforma> obtenerDetallesServicios(
                        Long idIncidente) {

                List<ServicioIncidente> servicios = servicioIncidenteService
                                .listarActivosPorIncidente(
                                                idIncidente);

                List<DetalleProforma> detalles = new ArrayList<>();

                // RECORRER LOS SERVICIOS

                for (ServicioIncidente servicio : servicios) {

                        // VALIDAR EL SERVICIO

                        if (!servicio.isFacturable()) {

                                throw new IllegalStateException(
                                                "Existe un servicio "
                                                                + "con datos no validos.");
                        }

                        // VALIDAR EL NOMBRE DEL CONCEPTO

                        if (servicio.getNombreConcepto() == null
                                        || servicio.getNombreConcepto().isBlank()) {

                                throw new IllegalStateException(
                                                "El servicio no tiene "
                                                                + "un concepto de cobro valido.");
                        }

                        // VALIDAR EL SUBTOTAL

                        validarImporte(
                                        servicio.getSubtotal(),
                                        "subtotal del servicio");

                        // CREAR EL DETALLE

                        DetalleProforma detalle = new DetalleProforma();

                        detalle.setIdConcepto(
                                        servicio.getIdConcepto());

                        detalle.setIdRepuesto(null);

                        detalle.setDescripcion(
                                        servicio.getNombreConcepto());

                        detalle.setCantidad(
                                        servicio.getCantidad());

                        detalle.setPrecioUnitario(
                                        servicio.getPrecioUnitarioAplicado());

                        detalle.setIdEstado(
                                        ESTADO_ACTIVO);

                        // AGREGAR EL DETALLE

                        detalles.add(detalle);
                }

                return detalles;
        }

        // ------------------------------------------ DETALLES DE REPUESTOS

        // CONVERTIR LOS REPUESTOS EN DETALLES DE PROFORMA

        private List<DetalleProforma> obtenerDetallesRepuestos(
                        Long idReparacion) throws SQLException {

                List<DetalleReparacion> repuestos = listarRepuestosReparacion(
                                idReparacion);

                List<DetalleProforma> detalles = new ArrayList<>();

                // RECORRER LOS REPUESTOS UTILIZADOS

                for (DetalleReparacion registro : repuestos) {

                        // VALIDAR EL IDENTIFICADOR DEL REPUESTO

                        validarIdentificador(
                                        registro.getIdRepuesto(),
                                        "repuesto");

                        // CONSULTAR LA INFORMACION DEL REPUESTO

                        Repuesto repuesto = repuestoService.buscarPorId(
                                        registro.getIdRepuesto());

                        // VERIFICAR QUE EL REPUESTO EXISTA

                        if (repuesto == null) {

                                throw new IllegalStateException(
                                                "No se encontro el repuesto "
                                                                + registro.getIdRepuesto());
                        }

                        // VALIDAR EL NOMBRE DEL REPUESTO

                        if (repuesto.getNombreRepuesto() == null
                                        || repuesto.getNombreRepuesto().isBlank()) {

                                throw new IllegalStateException(
                                                "El repuesto no tiene "
                                                                + "un nombre valido.");
                        }

                        // OBTENER LA CANTIDAD UTILIZADA

                        BigDecimal cantidad = registro.getCantidadRepuestos();

                        // OBTENER EL PRECIO APLICADO EN LA REPARACION

                        BigDecimal precio = registro.getPrecioUnitarioAplicado();

                        // VALIDAR LA CANTIDAD

                        if (cantidad == null
                                        || cantidad.signum() <= 0) {

                                throw new IllegalStateException(
                                                "La cantidad de repuestos "
                                                                + "no es valida.");
                        }

                        // VALIDAR EL PRECIO APLICADO

                        validarImporte(
                                        precio,
                                        "precio del repuesto");

                        // VALIDAR EL SUBTOTAL

                        validarImporte(
                                        cantidad.multiply(precio),
                                        "subtotal del repuesto");

                        // CREAR EL DETALLE DE LA PROFORMA

                        DetalleProforma detalle = new DetalleProforma();

                        detalle.setIdConcepto(null);

                        detalle.setIdRepuesto(
                                        repuesto.getIdRepuesto());

                        detalle.setDescripcion(
                                        repuesto.getNombreRepuesto());

                        detalle.setCantidad(cantidad);

                        detalle.setPrecioUnitario(precio);

                        detalle.setIdEstado(
                                        ESTADO_ACTIVO);

                        // AGREGAR EL REPUESTO A LA PROFORMA

                        detalles.add(detalle);
                }

                return detalles;
        }

        // ------------------------------------------ CREACION DE PROFORMA

        // VALIDAR LOS DETALLES Y CREAR LA PROFORMA

        private Proforma crearProforma(
                        Long idIncidente,
                        List<DetalleProforma> detalles) {

                // VERIFICAR QUE EXISTAN CONCEPTOS DE COBRO

                if (detalles == null
                                || detalles.isEmpty()) {

                        throw new IllegalStateException(
                                        "El incidente no tiene "
                                                        + "servicios o repuestos para facturar.");
                }

                // CALCULAR EL TOTAL DE LA PROFORMA

                BigDecimal total = detalles.stream()

                                .map(DetalleProforma::getSubtotal)

                                .reduce(
                                                BigDecimal.ZERO,
                                                BigDecimal::add);

                // VALIDAR EL IMPORTE

                validarImporte(
                                total,
                                "total de la proforma");

                // VERIFICAR QUE EL TOTAL SEA MAYOR QUE CERO

                if (total.signum() <= 0) {

                        throw new IllegalStateException(
                                        "El total de la proforma "
                                                        + "debe ser mayor que cero.");
                }

                // GENERAR LA PRIMERA VERSION DE LA PROFORMA

                return proformaService.crearProforma(

                                idIncidente,

                                1L,

                                detalles);
        }

        // ------------------------------------------ VALIDACIONES

        // VALIDAR LA CREACION DE UNA NUEVA PROFORMA

        private void validarNuevaProforma(
                        Incidente incidente,
                        Long idIncidente) {

                // VERIFICAR QUE EL INCIDENTE TENGA CLIENTE

                if (incidente.getIdUsuario() == null
                                || incidente.getIdUsuario() <= 0) {

                        throw new IllegalStateException(
                                        "El incidente debe tener "
                                                        + "un cliente asociado.");
                }

                // VERIFICAR QUE NO EXISTAN PROFORMAS PREVIAS

                if (!proformaService
                                .listarPorIncidente(idIncidente)
                                .isEmpty()) {

                        throw new IllegalStateException(
                                        "El incidente ya tiene "
                                                        + "una proforma registrada.");
                }

                // VERIFICAR QUE NO EXISTA FACTURACION PREVIA

                if (!incidenteService
                                .facturacion(idIncidente)
                                .isEmpty()) {

                        throw new IllegalStateException(
                                        "El incidente ya tiene "
                                                        + "facturacion registrada.");
                }
        }

        // VALIDAR QUE EL INCIDENTE EXISTA

        private Incidente validarIncidente(
                        Long idIncidente) {

                validarIdentificador(
                                idIncidente,
                                "incidente");

                return incidenteService.buscar(idIncidente)

                                .orElseThrow(() -> new IllegalArgumentException(
                                                "El incidente indicado no existe."));
        }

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

        // VALIDAR LOS IMPORTES DE FACTURACION

        private static void validarImporte(
                        BigDecimal importe,
                        String descripcion) {

                if (importe == null
                                || importe.signum() < 0) {

                        throw new IllegalArgumentException(
                                        "El importe de "
                                                        + descripcion
                                                        + " no es valido.");
                }

                if (importe.stripTrailingZeros().scale() > 4) {

                        throw new IllegalArgumentException(
                                        "El importe de "
                                                        + descripcion
                                                        + " supera los cuatro decimales.");
                }

                if (importe.compareTo(LIMITE_IMPORTE) > 0) {

                        throw new IllegalArgumentException(
                                        "El importe de "
                                                        + descripcion
                                                        + " supera el limite permitido.");
                }
        }
}