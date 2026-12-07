package com.rescatevial.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.HashSet;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.ContactoIncidente;
import com.rescatevial.domain.DetalleVenta;
import com.rescatevial.domain.FacturacionIncidente;
import com.rescatevial.domain.HistorialServicioIncidente;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.OpcionIncidente;
import com.rescatevial.domain.Taller;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.domain.VehiculoDetalleIncidente;
import com.rescatevial.domain.VehiculoIncidenteForm;
import com.rescatevial.repository.IncidenteRepository;

@Service
public class IncidenteService {

        private org.springframework.context.ApplicationEventPublisher eventos = evento -> {};

        @org.springframework.beans.factory.annotation.Autowired
        void configurarEventos(org.springframework.context.ApplicationEventPublisher eventos) {
                this.eventos = eventos;
        }

        private final IncidenteRepository repository;
        private final EstadoService estadoService;
        private final VehiculoService vehiculoService;
        private final ClienteService clienteService;
        private final TallerService tallerService;

        public IncidenteService(
                        IncidenteRepository repository,
                        EstadoService estadoService,
                        VehiculoService vehiculoService,
                        ClienteService clienteService,
                        TallerService tallerService) {

                this.repository = repository;
                this.estadoService = estadoService;
                this.vehiculoService = vehiculoService;
                this.clienteService = clienteService;
                this.tallerService = tallerService;
        }

        /*
         * LISTAR INCIDENTES
         *
         * DESCRIPCION:
         * UTILIZA LA INFORMACION DEVUELTA POR ORACLE
         * SIN CONSULTAR NUEVAMENTE LOS CATALOGOS.
         */

        @Transactional(readOnly = true)
        public List<Incidente> listar() {

                return repository.findAll();
        }

        /*
         * LISTAR LOS INCIDENTES ASIGNADOS A UN RESPONSABLE
         */

        @Transactional(readOnly = true)
        public List<Incidente> listarAsignadosA(Long responsableId) {

                if (responsableId == null || responsableId <= 0) {

                        throw new IllegalArgumentException(
                                        "Se requiere un responsable válido para consultar sus asignaciones.");
                }

                return repository.findAssignedToResponsible(responsableId);
        }

        /*
         * INICIAR DESPLAZAMIENTO DEL TECNICO VIAL
         * EL RESPONSABLE DEBE PROVENIR DE LA SESION AUTENTICADA.
         */

        @Transactional
        public void iniciarDesplazamiento(
                        Long idIncidente,
                        Long idResponsable,
                        BigDecimal kilometrajeInicial) {

                validarIdentificador(idIncidente, "incidente");
                validarIdentificador(idResponsable, "responsable");

                if (kilometrajeInicial == null
                                || kilometrajeInicial.signum() < 0) {
                        throw new IllegalArgumentException(
                                        "El kilometraje inicial no es válido.");
                }

                repository.iniciarDesplazamiento(
                                idIncidente,
                                idResponsable,
                                kilometrajeInicial);
        }

        /*
         * LISTAR INCIDENTES PAGINADOS
         */

        @Transactional(readOnly = true)
        public IncidentesPaginados listarPagina(
                        int pagina,
                        int tamanio) {

                int paginaSegura = Math.max(1, pagina);

                int tamanioSeguro = Math.max(1, tamanio);

                IncidenteRepository.PaginaIncidentes resultado = repository.findPage(
                                paginaSegura,
                                tamanioSeguro);

                int totalPaginas = Math.max(
                                1,
                                (int) Math.ceil(
                                                resultado.total()
                                                                / (double) tamanioSeguro));

                if (paginaSegura > totalPaginas) {

                        paginaSegura = totalPaginas;

                        resultado = repository.findPage(
                                        paginaSegura,
                                        tamanioSeguro);
                }

                List<Incidente> incidentes = resultado.incidentes();

                completarIdentificadores(incidentes);

                return new IncidentesPaginados(
                                incidentes,
                                resultado.total(),
                                paginaSegura,
                                totalPaginas);
        }

        public record IncidentesPaginados(
                        List<Incidente> incidentes,
                        int total,
                        int pagina,
                        int totalPaginas) {
        }

        /*
         * COMPLETAR IDENTIFICADORES DEL LISTADO
         *
         * DESCRIPCION:
         * CONSULTA LOS CATALOGOS UNICAMENTE CUANDO
         * LOS IDENTIFICADORES NO ESTAN DISPONIBLES.
         */

        private void completarIdentificadores(
                        List<Incidente> incidentes) {

                if (incidentes.isEmpty()) {

                        return;
                }

                boolean requiereTipos = incidentes.stream()
                                .anyMatch(i -> i.getIdTipoIncidente() == null);

                boolean requierePrioridades = incidentes.stream()
                                .anyMatch(i -> i.getIdPrioridad() == null);

                boolean requiereEstados = incidentes.stream()
                                .anyMatch(i -> i.getIdEstado() == null);

                Map<String, Long> tipos = requiereTipos
                                ? repository.findIncidentTypes()
                                                .stream()
                                                .filter(o -> o.getEtiqueta() != null)
                                                .collect(Collectors.toMap(
                                                                o -> normalizar(
                                                                                o.getEtiqueta()),
                                                                opcionIncidente -> opcionIncidente.getId(),
                                                                (first, ignored) -> first))
                                : Map.of();

                Map<String, Long> prioridades = requierePrioridades
                                ? repository.findPriorities()
                                                .stream()
                                                .filter(o -> o.getEtiqueta() != null)
                                                .collect(Collectors.toMap(
                                                                o -> normalizar(
                                                                                o.getEtiqueta()),
                                                                opcionIncidente -> opcionIncidente.getId(),
                                                                (first, ignored) -> first))
                                : Map.of();

                Map<String, Long> estados = requiereEstados
                                ? estadoService.listar()
                                                .stream()
                                                .filter(e -> e.getNombreEstado() != null)
                                                .collect(Collectors.toMap(
                                                                e -> normalizar(
                                                                                e.getNombreEstado()),
                                                                e -> e.getId(),
                                                                (first, ignored) -> first))
                                : Map.of();

                incidentes.forEach(i -> {

                        if (i.getIdTipoIncidente() == null
                                        && i.getTipoEtiqueta() != null) {

                                i.setIdTipoIncidente(
                                                tipos.get(
                                                                normalizar(
                                                                                i.getTipoEtiqueta())));
                        }

                        if (i.getIdPrioridad() == null
                                        && i.getPrioridadEtiqueta() != null) {

                                i.setIdPrioridad(
                                                prioridades.get(
                                                                normalizar(
                                                                                i.getPrioridadEtiqueta())));
                        }

                        if (i.getIdEstado() == null
                                        && i.getEstadoEtiqueta() != null) {

                                i.setIdEstado(
                                                estados.get(
                                                                normalizar(
                                                                                i.getEstadoEtiqueta())));
                        }
                });
        }

        /*
         * BUSCAR INCIDENTE POR IDENTIFICADOR
         */

        @Transactional(readOnly = true)
        public Optional<Incidente> buscar(Long id) {

                return repository.findById(id);
        }

        /*
         * LISTAR INCIDENTES DEL CLIENTE
         */

        @Transactional(readOnly = true)
        public List<Incidente> listarPorCliente(
                        Long usuarioId) {

                List<Incidente> incidentes = repository.findByUserId(usuarioId);

                if (incidentes.isEmpty()) {

                        return incidentes;
                }

                Map<Long, String> tipos = labels(repository.findIncidentTypes());

                Map<Long, String> estados = estadoService.listar()
                                .stream()
                                .collect(Collectors.toMap(
                                                e -> e.getId(),
                                                e -> e.getNombreEstado(),
                                                (first, ignored) -> first));

                incidentes.forEach(i -> {

                        i.setTipoEtiqueta(
                                        tipos.getOrDefault(
                                                        i.getIdTipoIncidente(),
                                                        "Sin tipo"));

                        i.setEstadoEtiqueta(
                                        estados.getOrDefault(
                                                        i.getIdEstado(),
                                                        "Sin estado"));
                });

                return incidentes;
        }

        /*
         * BUSCAR DETALLE DEL INCIDENTE
         *
         * DESCRIPCION:
         * RECUPERA LOS IDENTIFICADORES DEL INCIDENTE
         * Y UTILIZA LAS ETIQUETAS DISPONIBLES EN
         * EL PROCEDIMIENTO DE LISTADO.
         */

        @Transactional(readOnly = true)
        public Optional<Incidente> buscarDetalle(Long id) {

                Optional<Incidente> resultado = repository.findById(id);

                if (resultado.isEmpty()) {

                        return Optional.empty();
                }

                Incidente incidente = resultado.get();

                Optional<Incidente> informacionListado = repository.findAll()
                                .stream()
                                .filter(i -> Objects.equals(
                                                i.getId(),
                                                id))
                                .findFirst();

                if (informacionListado.isPresent()) {

                        Incidente informacion = informacionListado.get();

                        incidente.setVehiculoEtiqueta(
                                        informacion.getVehiculoEtiqueta());

                        /*
                         * CONSERVAR LA PLACA RECUPERADA
                         * POR EL PROCEDIMIENTO INDIVIDUAL
                         * SI EL LISTADO NO LA DEVUELVE.
                         */

                        if (!sinTexto(
                                        informacion.getPlacaVehiculo())) {

                                incidente.setPlacaVehiculo(
                                                informacion.getPlacaVehiculo());
                        }

                        incidente.setUbicacionEtiqueta(
                                        informacion.getUbicacionEtiqueta());

                        incidente.setTipoEtiqueta(
                                        informacion.getTipoEtiqueta());

                        incidente.setPrioridadEtiqueta(
                                        informacion.getPrioridadEtiqueta());

                        incidente.setEstadoEtiqueta(
                                        informacion.getEstadoEtiqueta());

                        incidente.setNombreTaller(
                                        informacion.getNombreTaller());
                }

                completarEtiquetasDetalle(incidente);

                return Optional.of(incidente);
        }

        /*
         * COMPLETAR ETIQUETAS DEL INCIDENTE
         *
         * DESCRIPCION:
         * UTILIZA LOS CATALOGOS COMO RESPALDO
         * CUANDO EL LISTADO NO DEVUELVE ALGUNA
         * DE LAS ETIQUETAS NECESARIAS.
         */

        private void completarEtiquetasDetalle(
                        Incidente incidente) {

                // INFORMACION DEL VEHICULO

                if (sinTexto(
                                incidente.getVehiculoEtiqueta())) {

                        Map<Long, String> vehiculos = labels(repository.findVehicles());

                        incidente.setVehiculoEtiqueta(
                                        vehiculos.getOrDefault(
                                                        incidente.getIdVehiculo(),
                                                        "Vehículo "
                                                                        + incidente.getIdVehiculo()));
                }

                // UBICACION DEL INCIDENTE

                if (sinTexto(
                                incidente.getUbicacionEtiqueta())) {

                        Map<Long, String> provincias = labels(repository.findProvinces());

                        Map<Long, String> cantones = labels(repository.findCantons());

                        Map<Long, String> distritos = labels(repository.findDistricts());

                        String ubicacion = provincias.getOrDefault(
                                        incidente.getIdProvincia(),
                                        "Provincia "
                                                        + incidente.getIdProvincia())

                                        + ", "

                                        + cantones.getOrDefault(
                                                        incidente.getIdCanton(),
                                                        "Cantón "
                                                                        + incidente.getIdCanton())

                                        + ", "

                                        + distritos.getOrDefault(
                                                        incidente.getIdDistrito(),
                                                        "Distrito "
                                                                        + incidente.getIdDistrito());

                        if (!sinTexto(
                                        incidente.getOtrasSenas())) {

                                ubicacion += " — "
                                                + incidente.getOtrasSenas();
                        }

                        incidente.setUbicacionEtiqueta(ubicacion);
                }

                // TIPO DE INCIDENTE

                if (sinTexto(
                                incidente.getTipoEtiqueta())) {

                        Map<Long, String> tipos = labels(repository.findIncidentTypes());

                        incidente.setTipoEtiqueta(
                                        tipos.getOrDefault(
                                                        incidente.getIdTipoIncidente(),
                                                        "Tipo "
                                                                        + incidente.getIdTipoIncidente()));
                }

                // PRIORIDAD DEL INCIDENTE

                if (sinTexto(
                                incidente.getPrioridadEtiqueta())) {

                        Map<Long, String> prioridades = labels(repository.findPriorities());

                        incidente.setPrioridadEtiqueta(
                                        prioridades.getOrDefault(
                                                        incidente.getIdPrioridad(),
                                                        "Prioridad "
                                                                        + incidente.getIdPrioridad()));
                }

                // ESTADO DEL INCIDENTE

                if (sinTexto(
                                incidente.getEstadoEtiqueta())) {

                        Map<Long, String> estados = estadoService.listar()
                                        .stream()
                                        .collect(Collectors.toMap(
                                                        estado -> estado.getId(),
                                                        estado -> estado.getNombreEstado(),
                                                        (first, ignored) -> first));

                        incidente.setEstadoEtiqueta(
                                        estados.getOrDefault(
                                                        incidente.getIdEstado(),
                                                        "Estado "
                                                                        + incidente.getIdEstado()));
                }
        }

        /*
         * GUARDAR INCIDENTE
         */

        @Transactional
        /*
         * VEHICULO CON INCIDENTE EN PROCESO
         */

        public boolean vehiculoConIncidenteEnProceso(Long idVehiculo) {

                return repository.existsActiveIncidentForVehicle(idVehiculo, null);
        }

        /*
         * PLACAS (NORMALIZADAS) CON INCIDENTE EN PROCESO
         */

        public Set<String> placasConIncidenteEnProceso() {

                return repository.findBusyPlates(null);
        }

        public void guardar(Incidente incidente) {

                Long tallerActual = null;

                if (incidente.getId() != null) {

                        Incidente actual = repository
                                        .findById(incidente.getId())
                                        .orElseThrow(() -> new IllegalArgumentException(
                                                        "El incidente no existe."));
                        tallerActual = actual.getIdTaller();

                        // LA PRIORIDAD YA NO SE USA EN LA APP: SE CONSERVA LA DE ORACLE
                        incidente.setIdPrioridad(actual.getIdPrioridad());
                }

                tallerService.validarAsignacion(
                                incidente.getIdTaller(),
                                tallerActual);

                // ASOCIAR EL CLIENTE AL INCIDENTE

                incidente.setIdUsuario(
                                incidente.getIdCliente());

                // VALIDAR INCIDENTES ACTIVOS DEL VEHICULO

                if (repository.existsActiveIncidentForVehicle(
                                incidente.getIdVehiculo(),
                                incidente.getId())) {

                        throw new IllegalStateException(
                                        "El vehículo seleccionado ya tiene un incidente en proceso.");
                }

                // ORACLE TODAVIA EXIGE P_ID_PRIORIDAD: SE ENVIA MEDIA AL CREAR
                if (incidente.getIdPrioridad() == null) {
                        incidente.setIdPrioridad(prioridadPorDefecto());
                }

                // INSERTAR O MODIFICAR INCIDENTE

                if (incidente.getId() == null) {

                        repository.insert(incidente);

                } else {

                        repository.update(incidente);
                }
                eventos.publishEvent(new com.rescatevial.observacion.ServicioActualizado());
        }

        /*
         * CREAR CONTACTO DESDE INCIDENTE
         */

        @Transactional
        public void crearContactoDesdeIncidente(
                        Incidente incidente) {

                if (!repository.findContactsByIncident(
                                incidente.getId()).isEmpty()) {

                        throw new IllegalArgumentException(
                                        "El incidente ya tiene un contacto. "
                                                        + "Recargue el formulario antes de editarlo.");
                }

                Incidente datos = new Incidente();

                datos.setId(
                                incidente.getId());

                datos.setNombreReportante(
                                incidente.getNombreContactoIncidente());

                datos.setPrimerApellidoReportante(
                                incidente.getPrimerApellidoContactoIncidente());

                datos.setSegundoApellidoReportante(
                                incidente.getSegundoApellidoContactoIncidente());

                datos.setTelefonoReportante(
                                incidente.getTelefonoContactoIncidente());

                repository.insertReporter(datos);
        }

        /*
         * DESACTIVAR INCIDENTE
         */

        @Transactional
        public void desactivar(Long id) {

                repository.deactivate(id);
        }

        /*
         * CONSULTAR TALLERES DISPONIBLES
         */

        public List<Taller> talleres(Long actual) {

                return tallerService.disponibles(actual);
        }

        /*
         * BUSCAR TALLER
         */

        public Optional<Taller> taller(Long id) {

                return id == null
                                ? Optional.empty()
                                : tallerService.buscar(id);
        }

        /*
         * CONSULTAR CONTACTOS DEL INCIDENTE
         */

        @Transactional(readOnly = true)
        public List<ContactoIncidente> contactos(Long id) {

                return repository.findContactsByIncident(id);
        }

        /*
         * CONSULTAR DETALLE DEL VEHICULO
         */

        @Transactional(readOnly = true)
        public Optional<VehiculoDetalleIncidente> vehiculoDetalle(
                        Long id) {

                return repository.findVehicleDetail(id);
        }

        /*
         * CONSULTAR NOMBRE DEL PROPIETARIO
         */

        @Transactional(readOnly = true)
        public Optional<String> nombrePropietarioVehiculo(
                        Long id) {

                return repository.findVehicleOwnerName(id);
        }

        /*
         * CONSULTAR HISTORIAL DE SERVICIOS
         */

        @Transactional(readOnly = true)
        public List<HistorialServicioIncidente> historialServicios(
                        Long id) {

                return repository.findServiceHistory(id);
        }

        /*
         * CONSULTAR FACTURACION DEL INCIDENTE
         *
         * DESCRIPCION:
         * CONSERVA LA CONSULTA INDIVIDUAL UTILIZADA
         * POR LOS MODULOS ADMINISTRATIVOS.
         */

        @Transactional(readOnly = true)
        public List<FacturacionIncidente> facturacion(Long id) {

                return repository.findBilling(id);
        }

        /*
         * CONSULTAR FACTURACION AGRUPADA DEL CLIENTE
         *
         * DESCRIPCION:
         * RECUPERA LOS INCIDENTES ASOCIADOS AL CLIENTE
         * Y CONSULTA SU FACTURACION DE FORMA AGRUPADA.
         *
         * EVITA CONSULTAR INDIVIDUALMENTE CADA INCIDENTE.
         *
         * NO UTILIZA CACHE PARA FACTURAS, VENTAS
         * PAGOS NI SALDOS PENDIENTES.
         *
         * EL IDENTIFICADOR DEL CLIENTE DEBE PROVENIR
         * DE LA SESION AUTENTICADA.
         */

        @Transactional(readOnly = true)
        public List<FacturacionIncidente> facturacionPorCliente(
                        Long usuarioId) {

                // VALIDAR IDENTIFICADOR DEL CLIENTE

                if (usuarioId == null || usuarioId <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador del cliente no es válido.");
                }

                // CONSULTAR INCIDENTES DEL CLIENTE EN ORACLE

                List<Incidente> incidentes = repository.findByUserId(usuarioId);

                if (incidentes == null) {

                        throw new IllegalStateException(
                                        "No se pudo consultar los incidentes del cliente.");
                }

                // FINALIZAR SI EL CLIENTE NO TIENE INCIDENTES

                if (incidentes.isEmpty()) {

                        return List.of();
                }

                // ALMACENAR IDENTIFICADORES SIN DUPLICADOS

                Set<Long> idsIncidentes = new HashSet<>();

                // VALIDAR LOS INCIDENTES RECUPERADOS

                for (Incidente incidente : incidentes) {

                        if (incidente == null
                                        || incidente.getId() == null
                                        || incidente.getId() <= 0) {

                                throw new IllegalStateException(
                                                "Oracle devolvió un incidente no válido.");
                        }

                        // VALIDAR ASOCIACION DEL CLIENTE

                        if (!Objects.equals(
                                        usuarioId,
                                        incidente.getIdUsuario())

                                        || !Objects.equals(
                                                        usuarioId,
                                                        incidente.getIdCliente())) {

                                throw new IllegalStateException(
                                                "El incidente no corresponde al cliente indicado.");
                        }

                        // AGREGAR IDENTIFICADOR DEL INCIDENTE

                        idsIncidentes.add(
                                        incidente.getId());
                }

                // CONSULTAR FACTURACION AGRUPADA

                List<FacturacionIncidente> resultado = repository.findBillingByIncidentIds(
                                Set.copyOf(idsIncidentes));

                // VALIDAR RESULTADO DE LA CONSULTA

                if (resultado == null) {

                        throw new IllegalStateException(
                                        "No se pudo consultar la facturación del cliente.");
                }

                // VERIFICAR QUE LOS RESULTADOS CORRESPONDAN
                // EXCLUSIVAMENTE A LOS INCIDENTES DEL CLIENTE

                for (FacturacionIncidente facturacion : resultado) {

                        if (facturacion == null
                                        || facturacion.getIdIncidente() == null
                                        || !idsIncidentes.contains(
                                                        facturacion.getIdIncidente())) {

                                throw new IllegalStateException(
                                                "Se recibió información financiera de un incidente no autorizado.");
                        }
                }

                // DEVOLVER INFORMACION FINANCIERA

                return resultado;
        }

        /*
         * BUSCAR FACTURA DEL CLIENTE
         *
         * DESCRIPCION:
         * RECUPERA UNA FACTURA UTILIZANDO SU
         * CONSECUTIVO ORIGINAL Y COMPRUEBA QUE
         * PERTENEZCA AL CLIENTE AUTENTICADO.
         *
         * NO GENERA NUEVAS FACTURAS NI MODIFICA
         * EL CONSECUTIVO ASIGNADO POR ORACLE.
         */

        @Transactional(readOnly = true)
        public Optional<FacturacionIncidente> buscarFacturaCliente(
                        Long idFactura,
                        Long usuarioId) {

                validarIdentificador(
                                idFactura,
                                "factura");

                validarIdentificador(
                                usuarioId,
                                "cliente");

                List<FacturacionIncidente> facturas = facturacionPorCliente(usuarioId);

                List<FacturacionIncidente> coincidencias = facturas.stream()
                                .filter(f -> Objects.equals(
                                                f.getIdFactura(),
                                                idFactura))
                                .toList();

                if (coincidencias.isEmpty()) {

                        return Optional.empty();
                }

                if (coincidencias.size() != 1) {

                        throw new IllegalStateException(
                                        "Se encontraron registros duplicados para la factura.");
                }

                FacturacionIncidente factura = coincidencias.getFirst();

                validarIdentificador(
                                factura.getIdVenta(),
                                "venta");

                validarIdentificador(
                                factura.getIdIncidente(),
                                "incidente");

                return Optional.of(factura);
        }

        /*
         * CONSULTAR DETALLES HISTORICOS DE VENTA
         *
         * DESCRIPCION:
         * RECUPERA LOS SERVICIOS Y REPUESTOS
         * REGISTRADOS ORIGINALMENTE EN ORACLE.
         *
         * ESTE METODO ESTA DESTINADO A MODULOS
         * ADMINISTRATIVOS PREVIAMENTE AUTORIZADOS.
         *
         * PARA EL PORTAL DEL CLIENTE SE DEBE
         * UTILIZAR DETALLESFACTURACLIENTE.
         */

        @Transactional(readOnly = true)
        public List<DetalleVenta> detallesVenta(
                        Long idVenta) {

                validarIdentificador(
                                idVenta,
                                "venta");

                return consultarDetallesVenta(idVenta);
        }

        /*
         * CONSULTAR DETALLES DE FACTURA DEL CLIENTE
         *
         * DESCRIPCION:
         * COMPRUEBA LA PERTENENCIA DE LA FACTURA
         * ANTES DE CONSULTAR LOS DETALLES.
         *
         * EL IDENTIFICADOR DEL CLIENTE DEBE
         * PROVENIR DE LA SESION AUTENTICADA.
         *
         * UTILIZA LOS PRECIOS REGISTRADOS EN
         * FIDE_DETALLE_VENTAS_TB.
         */

        @Transactional(readOnly = true)
        public List<DetalleVenta> detallesFacturaCliente(
                        Long idFactura,
                        Long usuarioId) {

                FacturacionIncidente factura = buscarFacturaCliente(
                                idFactura,
                                usuarioId)
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "La factura solicitada no está disponible."));

                return obtenerDetallesFacturados(factura);
        }

        /*
         * CONSULTAR DOCUMENTO COMPLETO DEL CLIENTE
         *
         * DESCRIPCION:
         * RECUPERA LA FACTURA Y SUS DETALLES
         * PARA LA GENERACION DEL DOCUMENTO PDF.
         *
         * CONSERVA EL CONSECUTIVO, LA VENTA,
         * LA PROFORMA Y EL INCIDENTE ASOCIADO.
         */

        @Transactional(readOnly = true)
        public DocumentoFactura documentoFacturaCliente(
                        Long idFactura,
                        Long usuarioId) {

                FacturacionIncidente factura = buscarFacturaCliente(
                                idFactura,
                                usuarioId)
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "La factura solicitada no está disponible."));

                List<DetalleVenta> detalles = obtenerDetallesFacturados(factura);

                return new DocumentoFactura(
                                factura,
                                detalles);
        }

        /*
         * MODELO INTERNO DEL DOCUMENTO DE FACTURACION
         */

        public record DocumentoFactura(
                        FacturacionIncidente factura,
                        List<DetalleVenta> detalles) {
        }

        /*
         * CONSULTAR DETALLES DE FACTURA ADMINISTRATIVA
         *
         * DESCRIPCION:
         * COMPRUEBA QUE LA FACTURA CORRESPONDA
         * AL INCIDENTE INDICADO.
         *
         * DEBE INVOCARSE DESDE UN MODULO
         * ADMINISTRATIVO PREVIAMENTE AUTORIZADO.
         */

        @Transactional(readOnly = true)
        public List<DetalleVenta> detallesFacturaIncidente(
                        Long idIncidente,
                        Long idFactura) {

                validarIdentificador(
                                idIncidente,
                                "incidente");

                validarIdentificador(
                                idFactura,
                                "factura");

                List<FacturacionIncidente> facturas = repository.findBilling(idIncidente);

                if (facturas == null) {

                        throw new IllegalStateException(
                                        "No se pudo consultar la facturación del incidente.");
                }

                List<FacturacionIncidente> coincidencias = new ArrayList<>();

                for (FacturacionIncidente factura : facturas) {

                        if (factura == null
                                        || !Objects.equals(
                                                        factura.getIdIncidente(),
                                                        idIncidente)) {

                                throw new IllegalStateException(
                                                "Se recibió información de un incidente diferente.");
                        }

                        if (Objects.equals(
                                        factura.getIdFactura(),
                                        idFactura)) {

                                coincidencias.add(factura);
                        }
                }

                if (coincidencias.isEmpty()) {

                        throw new IllegalArgumentException(
                                        "La factura no corresponde al incidente.");
                }

                if (coincidencias.size() != 1) {

                        throw new IllegalStateException(
                                        "Se encontraron registros duplicados para la factura.");
                }

                return obtenerDetallesFacturados(
                                coincidencias.getFirst());
        }

        /*
         * CONSULTAR DETALLES ORIGINALES DE VENTA
         *
         * DESCRIPCION:
         * UTILIZA EL PROCEDIMIENTO ALMACENADO
         * FIDE_OBTENER_DETALLES_VENTA_SP
         * A TRAVES DEL REPOSITORIO.
         */

        private List<DetalleVenta> consultarDetallesVenta(
                        Long idVenta) {

                validarIdentificador(
                                idVenta,
                                "venta");

                List<DetalleVenta> detalles = repository.findSaleDetails(idVenta);

                if (detalles == null) {

                        throw new IllegalStateException(
                                        "No se pudo consultar los detalles de la venta.");
                }

                Set<Long> identificadores = new HashSet<>();

                for (DetalleVenta detalle : detalles) {

                        if (detalle == null) {

                                throw new IllegalStateException(
                                                "Oracle devolvió un detalle de venta no válido.");
                        }

                        // VALIDAR IDENTIFICADOR DEL DETALLE

                        validarIdentificador(
                                        detalle.getIdDetalleVenta(),
                                        "detalle de venta");

                        // VALIDAR DETALLES DUPLICADOS

                        if (!identificadores.add(
                                        detalle.getIdDetalleVenta())) {

                                throw new IllegalStateException(
                                                "Se encontraron detalles de venta duplicados.");
                        }

                        // VALIDAR PERTENENCIA A LA VENTA

                        if (!Objects.equals(
                                        idVenta,
                                        detalle.getIdVenta())) {

                                throw new IllegalStateException(
                                                "El detalle no corresponde a la venta solicitada.");
                        }

                        // VALIDAR TIPO DE CONCEPTO

                        if (!detalle.isTipoValido()) {

                                throw new IllegalStateException(
                                                "El detalle debe corresponder a un servicio o repuesto.");
                        }

                        // VALIDAR IDENTIFICADOR DEL SERVICIO

                        if (detalle.isServicio()) {

                                validarIdentificador(
                                                detalle.getIdServicioIncidente(),
                                                "servicio");
                        }

                        // VALIDAR IDENTIFICADOR DEL REPUESTO

                        if (detalle.isRepuesto()) {

                                validarIdentificador(
                                                detalle.getIdRepuesto(),
                                                "repuesto");
                        }

                        // VALIDAR DESCRIPCION

                        if (sinTexto(
                                        detalle.getDescripcion())) {

                                throw new IllegalStateException(
                                                "El detalle de venta no contiene una descripción.");
                        }

                        // VALIDAR CANTIDAD Y PRECIO UNITARIO

                        if (!detalle.isImporteValido()) {

                                throw new IllegalStateException(
                                                "El detalle de venta contiene importes inválidos.");
                        }

                        // VALIDAR ESTADO

                        validarIdentificador(
                                        detalle.getIdEstado(),
                                        "estado del detalle");
                }

                return List.copyOf(detalles);
        }

        /*
         * OBTENER DETALLES FACTURADOS
         *
         * DESCRIPCION:
         * RECUPERA LOS DETALLES DE LA VENTA
         * ASOCIADA A LA FACTURA.
         *
         * UTILIZA LOS DETALLES ACTIVOS Y
         * COMPRUEBA QUE SU SUMA COINCIDA
         * CON EL SUBTOTAL ORIGINAL.
         *
         * NO CONSULTA LOS PRECIOS ACTUALES
         * DE LOS CATALOGOS.
         */

        private List<DetalleVenta> obtenerDetallesFacturados(
                        FacturacionIncidente factura) {

                if (factura == null) {

                        throw new IllegalArgumentException(
                                        "La información de la factura no es válida.");
                }

                validarIdentificador(
                                factura.getIdFactura(),
                                "factura");

                validarIdentificador(
                                factura.getIdVenta(),
                                "venta");

                validarIdentificador(
                                factura.getIdIncidente(),
                                "incidente");

                // VALIDAR IMPORTES DE LA FACTURA

                validarImportesFactura(factura);

                // CONSULTAR DETALLES ORIGINALES

                List<DetalleVenta> detalles = consultarDetallesVenta(
                                factura.getIdVenta());

                // RECUPERAR DETALLES ACTIVOS

                List<DetalleVenta> detallesActivos = detalles.stream()
                                .filter(detalleVenta -> detalleVenta.isActivo())
                                .toList();

                // VALIDAR EXISTENCIA DEL DESGLOSE

                if (detallesActivos.isEmpty()) {

                        throw new IllegalStateException(
                                        "La factura no contiene detalles de venta activos.");
                }

                // CALCULAR SUBTOTAL DE LOS CONCEPTOS

                BigDecimal subtotalDetalles = detallesActivos.stream()
                                .map(detalleVenta -> detalleVenta.getSubtotal())
                                .reduce(
                                                BigDecimal.ZERO,
                                                (acumulado, valor) -> acumulado.add(valor));

                // COMPARAR CON EL SUBTOTAL REGISTRADO

                if (subtotalDetalles.compareTo(
                                factura.getSubtotal()) != 0) {

                        throw new IllegalStateException(
                                        "El subtotal de los detalles no coincide con la factura.");
                }

                return List.copyOf(detallesActivos);
        }

        /*
         * VALIDAR IMPORTES DE FACTURACION
         *
         * DESCRIPCION:
         * COMPRUEBA LA CONSISTENCIA ENTRE
         * SUBTOTAL, DEDUCCIONES, IMPUESTOS
         * Y TOTAL REGISTRADO EN ORACLE.
         */

        private void validarImportesFactura(
                        FacturacionIncidente factura) {

                BigDecimal subtotal = factura.getSubtotal();

                BigDecimal deducciones = factura.getDeducciones();

                BigDecimal impuestos = factura.getImpuestos();

                BigDecimal total = factura.getTotalFactura();

                // VALIDAR IMPORTES OBLIGATORIOS

                if (subtotal == null
                                || deducciones == null
                                || impuestos == null
                                || total == null) {

                        throw new IllegalStateException(
                                        "La factura contiene importes incompletos.");
                }

                // VALIDAR IMPORTES NEGATIVOS

                if (subtotal.signum() < 0
                                || deducciones.signum() < 0
                                || impuestos.signum() < 0
                                || total.signum() < 0) {

                        throw new IllegalStateException(
                                        "La factura contiene importes negativos.");
                }

                // CALCULAR TOTAL

                BigDecimal totalCalculado = subtotal
                                .subtract(deducciones)
                                .add(impuestos);

                // COMPARAR TOTAL CON ORACLE

                if (totalCalculado.compareTo(total) != 0) {

                        throw new IllegalStateException(
                                        "El total de la factura no coincide con sus importes.");
                }
        }

        /*
         * VALIDAR IDENTIFICADORES
         */

        private void validarIdentificador(
                        Long identificador,
                        String entidad) {

                if (identificador == null
                                || identificador <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador de "
                                                        + entidad
                                                        + " no es válido.");
                }
        }

        /*
         * CONSULTAR VEHICULOS DISPONIBLES
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> vehiculos() {

                return repository.findVehicles();
        }

        /*
         * CONSULTAR VEHICULO PARA EDICION
         */

        @Transactional(readOnly = true)
        public Optional<Vehiculo> vehiculoParaEdicion(
                        Long incidenteId) {

                return repository.findById(incidenteId)
                                .flatMap(incidente -> vehiculoService.buscar(
                                                incidente.getIdVehiculo()));
        }

        /*
         * ACTUALIZAR VEHICULO DESDE INCIDENTE
         */

        @Transactional
        public void actualizarVehiculoDesdeIncidente(
                        Long incidenteId,
                        Vehiculo formulario) {

                Incidente incidente = repository
                                .findById(incidenteId)
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "El incidente no existe."));

                if (!Objects.equals(
                                incidente.getIdVehiculo(),
                                formulario.getId())) {

                        throw new IllegalArgumentException(
                                        "El vehículo indicado no corresponde al incidente.");
                }

                Vehiculo actual = vehiculoService
                                .buscar(formulario.getId())
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "El vehículo no existe."));

                // CONSERVAR LOS DATOS QUE NO PUEDEN
                // MODIFICARSE DESDE EL INCIDENTE

                formulario.setPlaca(
                                actual.getPlaca());

                formulario.setIdUsuario(
                                actual.getIdUsuario());

                formulario.setIdEstado(
                                actual.getIdEstado());

                vehiculoService.guardar(formulario);
        }

        /*
         * CONSULTAR VEHICULOS PARA UN INCIDENTE
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> vehiculos(
                        Long incidentId) {

                return repository.findVehicles(incidentId);
        }

        /*
         * CONSULTAR TIPOS DE INCIDENTES
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> tipos() {

                return repository.findIncidentTypes();
        }

        /*
         * PRIORIDAD QUE EXIGE ORACLE (MEDIA). LA APP YA NO LA MUESTRA NI LA PIDE.
         */

        private Long prioridadPorDefecto() {

                return repository.findPriorities().stream()
                                .filter(p -> p.getEtiqueta() != null
                                                && "MEDIA".equalsIgnoreCase(p.getEtiqueta().trim()))
                                .map(p -> p.getId())
                                .findFirst()
                                .orElse(null);
        }

        /*
         * CONSULTAR PRIORIDADES
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> prioridades() {

                return repository.findPriorities();
        }

        /*
         * CONSULTAR PROVINCIAS
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> provincias() {

                return repository.findProvinces();
        }

        /*
         * CONSULTAR CANTONES
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> cantones() {

                return repository.findCantons();
        }

        /*
         * CONSULTAR CANTONES POR PROVINCIA
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> cantones(
                        Long provinciaId) {

                return repository.findCantonsByProvince(
                                provinciaId);
        }

        /*
         * CONSULTAR DISTRITOS
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> distritos() {

                return repository.findDistricts();
        }

        /*
         * CONSULTAR DISTRITOS POR CANTON
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> distritos(
                        Long cantonId) {

                return repository.findDistrictsByCanton(
                                cantonId);
        }

        /*
         * CONSULTAR MARCAS DE VEHICULOS
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> marcasVehiculo() {

                return repository.findBrands();
        }

        /*
         * CONSULTAR MODELOS DE VEHICULOS
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> modelosVehiculo() {

                return repository.findModels();
        }

        /*
         * CONSULTAR ANIOS DE VEHICULOS
         */

        @Transactional(readOnly = true)
        public List<OpcionIncidente> aniosVehiculo() {

                return repository.findYears();
        }

        /*
         * REGISTRAR VEHICULO DESDE INCIDENTE
         */

        @Transactional
        public OpcionIncidente registrarVehiculo(
                        VehiculoIncidenteForm vehicle) {

                vehicle.setIdEstado(
                                vehiculoService.estadoActivo());

                // VALIDAR PROPIETARIO DEL VEHICULO

                if (vehicle.getIdUsuario() == null) {

                        throw new IllegalArgumentException(
                                        "Seleccione el cliente dueño del vehículo.");
                }

                clienteService.buscar(vehicle.getIdUsuario())
                                .filter(u -> clienteService.estadoActivoId()
                                                .equals(u.getEstado()))
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "Seleccione un cliente activo como propietario."));

                // VALIDAR SI LA PLACA YA EXISTE

                Optional<OpcionIncidente> existing = repository.findVehicleByPlate(
                                vehicle.getPlaca());

                if (existing.isPresent()) {

                        OpcionIncidente vehiculoExistente = existing.get();

                        if (!Long.valueOf(1).equals(
                                        vehiculoExistente.getEstadoId())) {

                                throw new IllegalArgumentException(
                                                "La placa ya existe, pero el vehículo está inactivo. "
                                                                + "Consulte a un administrador.");
                        }

                        VehiculoDetalleIncidente propietario = repository.findVehicleDetail(
                                        vehiculoExistente.getId())
                                        .orElseThrow(() -> new IllegalStateException(
                                                        "No se pudo comprobar el propietario del vehículo."));

                        if (!Objects.equals(
                                        propietario.getIdCliente(),
                                        vehicle.getIdUsuario())) {

                                throw new IllegalArgumentException(
                                                "La placa ya pertenece a otro cliente. "
                                                                + "Seleccione el vehículo existente "
                                                                + "o corrija su propietario desde el detalle.");
                        }

                        return vehiculoExistente;
                }

                // INSERTAR VEHICULO

                repository.insertVehicle(vehicle);

                // RECUPERAR VEHICULO REGISTRADO

                return repository.findVehicleByPlate(
                                vehicle.getPlaca())
                                .orElseThrow(() -> new IllegalStateException(
                                                "No se pudo recuperar el vehículo recién registrado."));
        }

        /*
         * CONVERTIR OPCIONES EN ETIQUETAS
         */

        private static Map<Long, String> labels(
                        List<OpcionIncidente> options) {

                return options.stream()
                                .filter(option -> option.getId() != null
                                                && option.getEtiqueta() != null)
                                .collect(Collectors.toMap(
                                                opcionIncidente -> opcionIncidente.getId(),
                                                opcionIncidente -> opcionIncidente.getEtiqueta(),
                                                (first, ignored) -> first));
        }

        /*
         * NORMALIZAR TEXTO
         */

        private static String normalizar(String valor) {

                return valor == null
                                ? ""
                                : valor.trim()
                                                .toUpperCase(Locale.ROOT);
        }

        /*
         * VALIDAR TEXTO VACIO
         */

        private static boolean sinTexto(String valor) {

                return valor == null || valor.isBlank();
        }
}
