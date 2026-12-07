package com.rescatevial.service;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.Estado;
import com.rescatevial.domain.OpcionVehiculo;
import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Vehiculo;
import com.rescatevial.domain.VehiculoIncidenteForm;
import com.rescatevial.repository.VehiculoRepository;

/*
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * SERVICIO PARA LA ADMINISTRACION
 * DE LOS VEHICULOS DEL SISTEMA.
 *
 * PERMITE:
 *
 * - CONSULTAR VEHICULOS.
 * - REGISTRAR VEHICULOS.
 * - MODIFICAR VEHICULOS.
 * - DESACTIVAR VEHICULOS.
 * - REACTIVAR VEHICULOS.
 * - CONSULTAR VEHICULOS DEL CLIENTE.
 * - REGISTRAR VEHICULOS SIN PROPIETARIO.
 *
 * OPTIMIZACION:
 *
 * CACHE TEMPORAL DE LOS NOMBRES
 * DE MARCAS, MODELOS Y ANIOS.
 *
 * LOS VEHICULOS, PROPIETARIOS Y
 * ESTADOS SE CONSULTAN EN ORACLE.
 *
 * LAS VALIDACIONES DE REGISTRO
 * Y MODIFICACION NO UTILIZAN CACHE.
 *
 * EL MODELO DEBE CORRESPONDER A LA MARCA.
 * EL ANIO ES UN CATALOGO INDEPENDIENTE.
 */

@Service
public class VehiculoService {

        private static final Logger LOGGER = LoggerFactory.getLogger(
                        VehiculoService.class);

        private static final long DURACION_CACHE = TimeUnit.MINUTES.toNanos(10);

        private final VehiculoRepository repository;

        private final UsuarioService usuarios;

        private final EstadoService estados;

        private final Object bloqueoCache = new Object();

        private volatile CatalogosVehiculo cacheCatalogos;

        // ==================================================
        // CONSTRUCTOR
        // ==================================================

        public VehiculoService(
                        VehiculoRepository repository,
                        UsuarioService usuarios,
                        EstadoService estados) {

                this.repository = repository;
                this.usuarios = usuarios;
                this.estados = estados;
        }

        // ==================================================
        // ESTRUCTURA DE CATALOGOS EN CACHE
        // ==================================================

        /*
         * SOLAMENTE ALMACENA IDENTIFICADORES
         * Y NOMBRES DE LOS CATALOGOS.
         *
         * NO ALMACENA VEHICULOS,
         * PROPIETARIOS NI DATOS PERSONALES.
         */

        private record CatalogosVehiculo(

                        Map<Long, String> marcas,

                        Map<Long, String> modelos,

                        Map<Long, String> anios,

                        long fechaCarga) {
        }

        // ==================================================
        // VALIDAR VIGENCIA DE CACHE
        // ==================================================

        private boolean cacheVigente(
                        CatalogosVehiculo catalogos) {

                return catalogos != null
                                && System.nanoTime()
                                                - catalogos.fechaCarga() < DURACION_CACHE;
        }

        // ==================================================
        // ORGANIZAR NOMBRES DE CATALOGOS
        // ==================================================

        private static Map<Long, String> nombresPorId(
                        List<OpcionVehiculo> opciones) {

                return opciones.stream()

                                .filter(Objects::nonNull)

                                .filter(opcion -> opcion.getId() != null)

                                .collect(
                                                Collectors.toUnmodifiableMap(

                                                                opcion -> opcion.getId(),

                                                                opcion -> opcion.getNombre() == null
                                                                                ? "Sin dato"
                                                                                : opcion.getNombre(),

                                                                (a, b) -> a));
        }

        // ==================================================
        // OBTENER CATALOGOS PARA VISUALIZACION
        // ==================================================

        private CatalogosVehiculo obtenerCatalogos() {

                CatalogosVehiculo actual = cacheCatalogos;

                if (cacheVigente(actual)) {

                        return actual;
                }

                synchronized (bloqueoCache) {

                        actual = cacheCatalogos;

                        if (cacheVigente(actual)) {

                                return actual;
                        }

                        long inicio = System.nanoTime();

                        /*
                         * CONSULTAR CATALOGOS EN ORACLE.
                         */

                        Map<Long, String> marcas = nombresPorId(
                                        repository.marcas());

                        Map<Long, String> modelos = nombresPorId(
                                        repository.modelos());

                        Map<Long, String> anios = nombresPorId(
                                        repository.anios());

                        /*
                         * ACTUALIZAR CACHE SOLAMENTE
                         * SI TODAS LAS CONSULTAS
                         * TERMINARON CORRECTAMENTE.
                         */

                        CatalogosVehiculo nuevos = new CatalogosVehiculo(

                                        marcas,

                                        modelos,

                                        anios,

                                        System.nanoTime());

                        cacheCatalogos = nuevos;

                        LOGGER.info(
                                        "CACHE VEHICULOS ACTUALIZADA | "
                                                        + "MARCAS: {} | "
                                                        + "MODELOS: {} | "
                                                        + "ANIOS: {} | "
                                                        + "TIEMPO: {} MS",

                                        marcas.size(),

                                        modelos.size(),

                                        anios.size(),

                                        tiempoMilisegundos(inicio));

                        return nuevos;
                }
        }

        // ==================================================
        // INVALIDAR CACHE DE CATALOGOS
        // ==================================================

        public void invalidarCacheCatalogos() {

                synchronized (bloqueoCache) {

                        cacheCatalogos = null;
                }

                LOGGER.info(
                                "CACHE CATALOGOS VEHICULOS INVALIDADA");
        }

        // ==================================================
        // CALCULAR TIEMPO DE EJECUCION
        // ==================================================

        private static long tiempoMilisegundos(
                        long inicio) {

                return TimeUnit.NANOSECONDS.toMillis(
                                System.nanoTime() - inicio);
        }

        // ==================================================
        // OBTENER NOMBRE DESDE CATALOGO
        // ==================================================

        private static String nombreCatalogo(
                        Map<Long, String> catalogo,
                        Long id) {

                if (id == null) {

                        return "Sin dato";
                }

                return catalogo.getOrDefault(
                                id,
                                "Sin dato");
        }

        // ==================================================
        // ASIGNAR NOMBRES AL VEHICULO
        // ==================================================

        private void asignarNombres(
                        Vehiculo vehiculo,
                        CatalogosVehiculo catalogos) {

                vehiculo.setNombreMarca(

                                nombreCatalogo(

                                                catalogos.marcas(),

                                                vehiculo.getIdMarca()));

                vehiculo.setNombreModelo(

                                nombreCatalogo(

                                                catalogos.modelos(),

                                                vehiculo.getIdModelo()));

                vehiculo.setAnioTexto(

                                nombreCatalogo(

                                                catalogos.anios(),

                                                vehiculo.getIdAnio()));
        }

        // ==================================================
        // LISTAR VEHICULOS
        // ==================================================

        /*
         * CONSULTA ADMINISTRATIVA.
         *
         * OBTIENE LOS VEHICULOS CON
         * SUS DATOS DE MARCA, MODELO,
         * ANIO, PROPIETARIO Y ESTADO.
         *
         * CONSERVA LA CONSULTA DIRECTA
         * DE LOS CATALOGOS EN ORACLE.
         */

        @Transactional(readOnly = true)
        public List<Vehiculo> listar() {

                var resultado = repository.listar();

                if (resultado.isEmpty()) {

                        return resultado;
                }

                Map<Long, OpcionVehiculo> marcas = porId(repository.marcas());

                Map<Long, OpcionVehiculo> modelos = porId(repository.modelos());

                Map<Long, OpcionVehiculo> anios = porId(repository.anios());

                Map<Long, Usuario> propietarios = usuarios.getUsuarios(false)

                                .stream()

                                .collect(Collectors.toMap(

                                                usuario -> usuario.getId(),

                                                usuario -> usuario,

                                                (a, b) -> a));

                Map<Long, Estado> estadosPorId = estados.listar()

                                .stream()

                                .collect(Collectors.toMap(

                                                estado -> estado.getId(),

                                                estado -> estado,

                                                (a, b) -> a));

                for (Vehiculo v : resultado) {

                        v.setNombreMarca(
                                        nombre(marcas.get(v.getIdMarca())));

                        v.setNombreModelo(
                                        nombre(modelos.get(v.getIdModelo())));

                        v.setAnioTexto(
                                        nombre(anios.get(v.getIdAnio())));

                        Usuario usuario = propietarios.get(v.getIdUsuario());

                        v.setNombrePropietario(

                                        usuario == null

                                                        ? "Sin propietario"

                                                        : usuario.getNombre()
                                                                        + " "
                                                                        + usuario.getPrimerApellido());

                        Estado estado = estadosPorId.get(v.getIdEstado());

                        v.setNombreEstado(

                                        estado == null

                                                        ? "SIN ESTADO"

                                                        : estado.getNombreEstado());
                }

                return resultado;
        }

        // ==================================================
        // BUSCAR VEHICULO POR IDENTIFICADOR
        // ==================================================

        @Transactional(readOnly = true)
        public Optional<Vehiculo> buscar(Long id) {

                if (id == null || id <= 0) {

                        return Optional.empty();
                }

                return repository.buscar(id);
        }

        // ==================================================
        // BUSCAR VEHICULO POR PLACA
        // ==================================================

        /*
         * METODO DE USO INTERNO.
         *
         * NO DEBE EXPONER INFORMACION
         * PRIVADA DEL PROPIETARIO.
         */

        @Transactional(readOnly = true)
        public Optional<Vehiculo> buscarPorPlaca(
                        String placa) {

                String normalizada = placaNormalizada(placa);

                if (normalizada == null) {

                        return Optional.empty();
                }

                List<Vehiculo> coincidencias = repository.listar()

                                .stream()

                                .filter(v -> normalizada.equals(

                                                placaNormalizada(
                                                                v.getPlaca())))

                                .toList();

                if (coincidencias.size() > 1) {

                        throw new IllegalStateException(

                                        "Existe más de un vehículo "
                                                        + "registrado con esa placa.");
                }

                return coincidencias.stream()
                                .findFirst();
        }

        // ==================================================
        // BUSCAR VEHICULO ACTIVO POR PLACA
        // ==================================================

        @Transactional(readOnly = true)
        public Optional<Vehiculo> buscarActivoPorPlaca(
                        String placa) {

                Long activo = estadoActivo();

                return buscarPorPlaca(placa)

                                .filter(v -> Objects.equals(

                                                activo,

                                                v.getIdEstado()));
        }

        // ==================================================
        // LISTAR VEHICULOS DEL CLIENTE
        // ==================================================

        /*
         * OPTIMIZACION:
         *
         * LOS VEHICULOS SE CONSULTAN
         * DIRECTAMENTE EN ORACLE.
         *
         * LOS NOMBRES DE LOS CATALOGOS
         * SE REUTILIZAN DESDE MEMORIA.
         *
         * SE MANTIENE EL FILTRO POR
         * IDENTIFICADOR DEL PROPIETARIO.
         */

        @Transactional(readOnly = true)
        public List<Vehiculo> listarPorCliente(
                        Long usuarioId) {

                if (usuarioId == null || usuarioId <= 0) {

                        return List.of();
                }

                long inicioTotal = System.nanoTime();

                long inicioConsulta = System.nanoTime();

                /*
                 * CONSULTAR VEHICULOS EN ORACLE
                 * Y FILTRAR POR PROPIETARIO.
                 */

                List<Vehiculo> resultado = repository.listar()

                                .stream()

                                .filter(v -> Objects.equals(

                                                usuarioId,

                                                v.getIdUsuario()))

                                .toList();

                LOGGER.info(

                                "VEHICULOS CLIENTE | "
                                                + "CONSULTA ORACLE Y FILTRO | "
                                                + "CANTIDAD: {} | "
                                                + "TIEMPO: {} MS",

                                resultado.size(),

                                tiempoMilisegundos(inicioConsulta));

                /*
                 * SI EL CLIENTE NO TIENE
                 * VEHICULOS NO SE CONSULTAN
                 * LOS CATALOGOS.
                 */

                if (resultado.isEmpty()) {

                        LOGGER.info(

                                        "VEHICULOS CLIENTE | "
                                                        + "TIEMPO TOTAL: {} MS",

                                        tiempoMilisegundos(inicioTotal));

                        return resultado;
                }

                long inicioCatalogos = System.nanoTime();

                CatalogosVehiculo catalogos = obtenerCatalogos();

                LOGGER.info(

                                "VEHICULOS CLIENTE | "
                                                + "CATALOGOS | "
                                                + "TIEMPO: {} MS",

                                tiempoMilisegundos(inicioCatalogos));

                /*
                 * ASIGNAR NOMBRES SIN REALIZAR
                 * CONSULTAS ADICIONALES A ORACLE.
                 */

                for (Vehiculo v : resultado) {

                        asignarNombres(
                                        v,
                                        catalogos);
                }

                LOGGER.info(

                                "VEHICULOS CLIENTE | "
                                                + "TIEMPO TOTAL: {} MS",

                                tiempoMilisegundos(inicioTotal));

                return resultado;
        }

        // ==================================================
        // OBTENER CATALOGO DE MARCAS
        // ==================================================

        @Transactional(readOnly = true)
        public List<OpcionVehiculo> marcas() {

                return repository.marcas();
        }

        // ==================================================
        // OBTENER CATALOGO DE MODELOS
        // ==================================================

        @Transactional(readOnly = true)
        public List<OpcionVehiculo> modelos() {

                return repository.modelos();
        }

        // ==================================================
        // OBTENER CATALOGO DE ANIOS
        // ==================================================

        @Transactional(readOnly = true)
        public List<OpcionVehiculo> anios() {

                return repository.anios();
        }

        // ==================================================
        // OBTENER PROPIETARIOS
        // ==================================================

        @Transactional(readOnly = true)
        public List<Usuario> propietarios() {

                return usuarios.getUsuarios(false);
        }

        // ==================================================
        // OBTENER IDENTIFICADOR DEL ESTADO
        // ==================================================

        private Long idEstado(String nombre) {

                return estados.listar()

                                .stream()

                                .filter(e -> e.getNombreEstado() != null

                                                && nombre.equalsIgnoreCase(

                                                                e.getNombreEstado().trim()))

                                .map(estado -> estado.getId())

                                .findFirst()

                                .orElseThrow(

                                                () -> new IllegalStateException(

                                                                "No existe el estado "
                                                                                + nombre
                                                                                + "."));
        }

        // ==================================================
        // OBTENER ESTADO ACTIVO
        // ==================================================

        @Transactional(readOnly = true)
        public Long estadoActivo() {

                return idEstado("ACTIVO");
        }

        // ==================================================
        // ORGANIZAR CATALOGOS POR IDENTIFICADOR
        // ==================================================

        private static Map<Long, OpcionVehiculo> porId(
                        List<OpcionVehiculo> opciones) {

                return opciones.stream()

                                .collect(Collectors.toMap(

                                                opcion -> opcion.getId(),

                                                opcion -> opcion,

                                                (a, b) -> a));
        }

        // ==================================================
        // OBTENER NOMBRE DE UNA OPCION
        // ==================================================

        private static String nombre(
                        OpcionVehiculo opcion) {

                return opcion == null

                                ? "Sin dato"

                                : opcion.getNombre();
        }

        // ==================================================
        // VALIDAR RELACIONES DEL VEHICULO
        // ==================================================

        /*
         * LAS VALIDACIONES SE REALIZAN
         * DIRECTAMENTE EN ORACLE.
         *
         * NO SE UTILIZA CACHE PARA
         * REGISTRAR O MODIFICAR VEHICULOS.
         *
         * EL MODELO DEBE CORRESPONDER
         * A LA MARCA SELECCIONADA.
         *
         * EL ANIO ES UN CATALOGO INDEPENDIENTE.
         *
         * EL PROPIETARIO ES OPCIONAL.
         */

        private void validarRelaciones(Vehiculo v) {

                if (v == null) {

                        throw new IllegalArgumentException(

                                        "Debe indicar los datos del vehículo.");
                }

                validarIdentificador(
                                v.getIdMarca(),
                                "marca");

                validarIdentificador(
                                v.getIdModelo(),
                                "modelo");

                validarIdentificador(
                                v.getIdAnio(),
                                "año");

                Long activo = estadoActivo();

                OpcionVehiculo marca = porId(marcas())
                                .get(v.getIdMarca());

                OpcionVehiculo modelo = porId(modelos())
                                .get(v.getIdModelo());

                OpcionVehiculo anio = porId(anios())
                                .get(v.getIdAnio());

                /*
                 * VALIDAR EXISTENCIA DE LOS CATALOGOS.
                 */

                if (marca == null) {

                        throw new IllegalArgumentException(

                                        "La marca seleccionada no existe.");
                }

                if (modelo == null) {

                        throw new IllegalArgumentException(

                                        "El modelo seleccionado no existe.");
                }

                if (anio == null) {

                        throw new IllegalArgumentException(

                                        "El año seleccionado no existe.");
                }

                /*
                 * VALIDAR RELACION ENTRE MARCA Y MODELO.
                 */

                if (!Objects.equals(

                                v.getIdMarca(),

                                modelo.getPadreId())) {

                        throw new IllegalArgumentException(

                                        "El modelo no corresponde "
                                                        + "a la marca seleccionada.");
                }

                /*
                 * VALIDAR ESTADO DE LA MARCA.
                 */

                if (!Objects.equals(

                                activo,

                                marca.getEstadoId())) {

                        throw new IllegalArgumentException(

                                        "La marca seleccionada está inactiva.");
                }

                /*
                 * VALIDAR ESTADO DEL MODELO.
                 */

                if (!Objects.equals(

                                activo,

                                modelo.getEstadoId())) {

                        throw new IllegalArgumentException(

                                        "El modelo seleccionado está inactivo.");
                }

                /*
                 * VALIDAR ESTADO DEL ANIO.
                 *
                 * NO SE VALIDA UNA RELACION CON EL MODELO
                 * PORQUE EL CATALOGO DE ANIOS ES INDEPENDIENTE.
                 */

                if (!Objects.equals(

                                activo,

                                anio.getEstadoId())) {

                        throw new IllegalArgumentException(

                                        "El año seleccionado está inactivo.");
                }

                /*
                 * VALIDAR PROPIETARIO SOLAMENTE
                 * CUANDO SE ENCUENTRE ASIGNADO.
                 */

                if (v.getIdUsuario() != null) {

                        validarIdentificador(

                                        v.getIdUsuario(),

                                        "propietario");

                        boolean existePropietario = propietarios()

                                        .stream()

                                        .anyMatch(u -> Objects.equals(

                                                        u.getId(),

                                                        v.getIdUsuario()));

                        if (!existePropietario) {

                                throw new IllegalArgumentException(

                                                "Seleccione un propietario válido.");
                        }
                }
        }

        // ==================================================
        // NORMALIZAR TEXTO
        // ==================================================

        private static String normalizar(
                        String texto) {

                return texto == null || texto.isBlank()

                                ? null

                                : texto.trim().toUpperCase(Locale.ROOT);
        }

        // ==================================================
        // NORMALIZAR PLACA
        // ==================================================

        private static String placaNormalizada(
                        String texto) {

                if (texto == null || texto.isBlank()) {

                        return null;
                }

                String placa = VehiculoIncidenteForm.normalizarPlaca(
                                texto);

                return placa == null || placa.isBlank()

                                ? null

                                : placa;
        }

        // ==================================================
        // VALIDAR IDENTIFICADOR
        // ==================================================

        private static void validarIdentificador(
                        Long id,
                        String campo) {

                if (id == null || id <= 0) {

                        throw new IllegalArgumentException(

                                        "Debe indicar un valor válido para "
                                                        + campo
                                                        + ".");
                }
        }

        // ==================================================
        // VALIDAR DATOS BASICOS DEL VEHICULO
        // ==================================================

        private void validarDatosBasicos(Vehiculo v) {

                if (v == null) {

                        throw new IllegalArgumentException(

                                        "Debe ingresar los datos del vehículo.");
                }

                v.setPlaca(
                                placaNormalizada(v.getPlaca()));

                v.setCodigoChasis(
                                normalizar(v.getCodigoChasis()));

                if (v.getPlaca() == null) {

                        throw new IllegalArgumentException(

                                        "La placa es obligatoria.");
                }

                if (v.getPlaca().length() > 10) {

                        throw new IllegalArgumentException(

                                        "La placa admite como máximo "
                                                        + "10 caracteres.");
                }
        }

        // ==================================================
        // VERIFICAR SI LA PLACA ESTA REGISTRADA
        // ==================================================

        @Transactional(readOnly = true)
        public boolean placaRegistrada(
                        String placa,
                        Long excluirId) {

                String normalizada = placaNormalizada(placa);

                if (normalizada == null) {

                        return false;
                }

                return repository.listar()

                                .stream()

                                .anyMatch(actual ->

                                !Objects.equals(

                                                actual.getId(),

                                                excluirId)

                                                && normalizada.equals(

                                                                placaNormalizada(

                                                                                actual.getPlaca())));
        }

        // ==================================================
        // COMPARAR DATOS DE VEHICULOS
        // ==================================================

        /*
         * PERMITE VERIFICAR LOS DATOS
         * REGISTRADOS EN ORACLE.
         *
         * UTILIZA OBJECTS.EQUALS PARA
         * PERMITIR PROPIETARIOS NULOS.
         */

        private boolean mismosDatos(
                        Vehiculo esperado,
                        Vehiculo actual) {

                return Objects.equals(

                                placaNormalizada(esperado.getPlaca()),

                                placaNormalizada(actual.getPlaca()))

                                && Objects.equals(

                                                normalizar(esperado.getCodigoChasis()),

                                                normalizar(actual.getCodigoChasis()))

                                && Objects.equals(

                                                esperado.getIdUsuario(),

                                                actual.getIdUsuario())

                                && Objects.equals(

                                                esperado.getIdMarca(),

                                                actual.getIdMarca())

                                && Objects.equals(

                                                esperado.getIdModelo(),

                                                actual.getIdModelo())

                                && Objects.equals(

                                                esperado.getIdAnio(),

                                                actual.getIdAnio())

                                && Objects.equals(

                                                esperado.getIdEstado(),

                                                actual.getIdEstado());
        }

        // ==================================================
        // GUARDAR VEHICULO
        // ==================================================

        /*
         * REGISTRA O MODIFICA VEHICULOS
         * MEDIANTE PROCEDIMIENTOS
         * ALMACENADOS DE ORACLE.
         *
         * RECUPERA EL IDENTIFICADOR
         * GENERADO AL INSERTAR.
         */

        @Transactional(rollbackFor = Exception.class)
        public void guardar(Vehiculo v) {

                validarDatosBasicos(v);

                validarRelaciones(v);

                var anteriores = repository.listar();

                /*
                 * VALIDAR PLACA Y CHASIS DUPLICADOS.
                 */

                boolean duplicado = anteriores.stream()

                                .anyMatch(actual ->

                                (v.getId() == null

                                                || !Objects.equals(

                                                                v.getId(),

                                                                actual.getId()))

                                                &&

                                                (Objects.equals(

                                                                v.getPlaca(),

                                                                placaNormalizada(

                                                                                actual.getPlaca()))

                                                                ||

                                                                (v.getCodigoChasis() != null

                                                                                && Objects.equals(

                                                                                                v.getCodigoChasis(),

                                                                                                normalizar(

                                                                                                                actual.getCodigoChasis())))));

                if (duplicado) {

                        throw new IllegalArgumentException(

                                        "Ya existe un vehículo con "
                                                        + "esa placa o chasis.");
                }

                // ==============================================
                // INSERTAR VEHICULO NUEVO
                // ==============================================

                if (v.getId() == null) {

                        v.setIdEstado(
                                        estadoActivo());

                        /*
                         * OBTENER IDENTIFICADORES
                         * EXISTENTES ANTES DE INSERTAR.
                         */

                        var idsAnteriores = anteriores.stream()

                                        .map(item -> item.getId())

                                        .collect(Collectors.toSet());

                        try {

                                repository.insertar(v);

                        } catch (DuplicateKeyException ex) {

                                throw new IllegalArgumentException(

                                                "Ya existe un vehículo con "
                                                                + "esa placa o chasis.",

                                                ex);
                        }

                        /*
                         * RECUPERAR VEHICULO INSERTADO
                         * Y VALIDAR DATOS REGISTRADOS.
                         */

                        List<Vehiculo> insertados = repository.listar()

                                        .stream()

                                        .filter(actual ->

                                        actual.getId() != null

                                                        && !idsAnteriores.contains(

                                                                        actual.getId())

                                                        && mismosDatos(v, actual))

                                        .toList();

                        if (insertados.size() != 1) {

                                throw new IllegalStateException(

                                                "Oracle no confirmó de forma "
                                                                + "inequívoca la inserción del vehículo.");
                        }

                        Vehiculo insertado = insertados.get(0);

                        /*
                         * ASIGNAR IDENTIFICADOR GENERADO
                         * AL OBJETO ORIGINAL.
                         */

                        v.setId(
                                        insertado.getId());

                        v.setIdEstado(
                                        insertado.getIdEstado());

                } else {

                        // ==========================================
                        // MODIFICAR VEHICULO EXISTENTE
                        // ==========================================

                        validarIdentificador(

                                        v.getId(),

                                        "vehículo");

                        Vehiculo existente = repository.buscar(v.getId())

                                        .orElseThrow(

                                                        () -> new IllegalArgumentException(

                                                                        "El vehículo no existe."));

                        /*
                         * CONSERVAR ESTADO ACTUAL.
                         */

                        v.setIdEstado(
                                        existente.getIdEstado());

                        try {

                                repository.modificar(v);

                        } catch (DuplicateKeyException ex) {

                                throw new IllegalArgumentException(

                                                "Ya existe un vehículo con "
                                                                + "esa placa o chasis.",

                                                ex);
                        }

                        Vehiculo actualizado = repository.buscar(v.getId())

                                        .orElseThrow(

                                                        () -> new IllegalStateException(

                                                                        "No se encontró el vehículo "
                                                                                        + "luego de modificarlo."));

                        /*
                         * VERIFICAR MODIFICACION EN ORACLE.
                         */

                        if (!mismosDatos(v, actualizado)) {

                                throw new IllegalStateException(

                                                "Oracle no confirmó la "
                                                                + "modificación del vehículo.");
                        }
                }
        }

        // ==================================================
        // OBTENER O REGISTRAR VEHICULO PARA INCIDENTE
        // ==================================================

        /*
         * SI LA PLACA EXISTE, UTILIZA
         * EL VEHICULO REGISTRADO.
         *
         * SI NO EXISTE, REGISTRA EL
         * VEHICULO SIN PROPIETARIO.
         *
         * NO MODIFICA LOS DATOS DE
         * VEHICULOS EXISTENTES.
         */

        @Transactional(rollbackFor = Exception.class)
        public Vehiculo obtenerORegistrarParaIncidente(
                        Vehiculo formulario) {

                if (formulario == null) {

                        throw new IllegalArgumentException(

                                        "Debe ingresar los datos del vehículo.");
                }

                String placa = placaNormalizada(

                                formulario.getPlaca());

                if (placa == null) {

                        throw new IllegalArgumentException(

                                        "Debe ingresar la placa del vehículo.");
                }

                if (placa.length() > 10) {

                        throw new IllegalArgumentException(

                                        "La placa admite como máximo "
                                                        + "10 caracteres.");
                }

                /*
                 * BUSCAR VEHICULO EXISTENTE.
                 */

                Optional<Vehiculo> existente = buscarPorPlaca(placa);

                if (existente.isPresent()) {

                        Vehiculo vehiculo = existente.get();

                        if (!Objects.equals(

                                        estadoActivo(),

                                        vehiculo.getIdEstado())) {

                                throw new IllegalArgumentException(

                                                "No fue posible utilizar este vehículo. "
                                                                + "Comuníquese con administración.");
                        }

                        /*
                         * NO CAMBIAR PROPIETARIO,
                         * MARCA, MODELO NI ANIO.
                         */

                        return vehiculo;
                }

                /*
                 * REGISTRAR VEHICULO NUEVO.
                 */

                Vehiculo nuevo = new Vehiculo();

                nuevo.setPlaca(placa);

                nuevo.setCodigoChasis(

                                formulario.getCodigoChasis());

                nuevo.setIdMarca(

                                formulario.getIdMarca());

                nuevo.setIdModelo(

                                formulario.getIdModelo());

                nuevo.setIdAnio(

                                formulario.getIdAnio());

                /*
                 * NO ASIGNAR PROPIETARIO
                 * AUTOMATICAMENTE.
                 */

                nuevo.setIdUsuario(null);

                nuevo.setIdEstado(
                                estadoActivo());

                guardar(nuevo);

                /*
                 * VALIDAR IDENTIFICADOR GENERADO.
                 */

                if (nuevo.getId() == null

                                || nuevo.getId() <= 0) {

                        throw new IllegalStateException(

                                        "No fue posible recuperar el "
                                                        + "identificador del vehículo.");
                }

                return nuevo;
        }

        // ==================================================
        // ACTUALIZAR PLACA DEL VEHICULO
        // ==================================================

        @Transactional(rollbackFor = Exception.class)
        public void actualizarPlaca(
                        Long id,
                        String placa) {

                validarIdentificador(

                                id,

                                "vehículo");

                Vehiculo vehiculo = buscar(id)

                                .orElseThrow(

                                                () -> new IllegalArgumentException(

                                                                "El vehículo no existe."));

                String nuevaPlaca = placaNormalizada(placa);

                if (nuevaPlaca != null

                                && nuevaPlaca.length() > 10) {

                        throw new IllegalArgumentException(

                                        "La placa admite como máximo "
                                                        + "10 caracteres.");
                }

                if (nuevaPlaca == null

                                && normalizar(

                                                vehiculo.getCodigoChasis()) == null) {

                        throw new IllegalArgumentException(

                                        "Indique la placa o el código de chasis.");
                }

                if (Objects.equals(

                                nuevaPlaca,

                                placaNormalizada(vehiculo.getPlaca()))) {

                        return;
                }

                if (nuevaPlaca != null

                                && placaRegistrada(nuevaPlaca, id)) {

                        throw new IllegalArgumentException(

                                        "Ya existe un vehículo con esa placa.");
                }

                vehiculo.setPlaca(nuevaPlaca);

                try {

                        repository.modificar(vehiculo);

                } catch (DuplicateKeyException ex) {

                        throw new IllegalArgumentException(

                                        "Ya existe un vehículo con esa placa.",

                                        ex);
                }

                Vehiculo actualizado = buscar(id)

                                .orElseThrow(

                                                () -> new IllegalStateException(

                                                                "No se encontró el vehículo "
                                                                                + "después de modificar la placa."));

                if (!Objects.equals(

                                nuevaPlaca,

                                placaNormalizada(

                                                actualizado.getPlaca()))) {

                        throw new IllegalStateException(

                                        "Oracle no confirmó la "
                                                        + "modificación de la placa.");
                }
        }

        // ==================================================
        // DESACTIVAR VEHICULO
        // ==================================================

        @Transactional(rollbackFor = Exception.class)
        public void desactivar(Long id) {

                validarIdentificador(

                                id,

                                "vehículo");

                Vehiculo v = buscar(id)

                                .orElseThrow(

                                                () -> new IllegalArgumentException(

                                                                "Vehículo no encontrado."));

                Long activo = estadoActivo();

                if (!Objects.equals(

                                activo,

                                v.getIdEstado())) {

                        throw new IllegalArgumentException(

                                        "El vehículo ya está inactivo.");
                }

                repository.desactivar(id);

                Vehiculo actualizado = buscar(id)

                                .orElseThrow(

                                                () -> new IllegalStateException(

                                                                "No se encontró el vehículo "
                                                                                + "después de desactivarlo."));

                if (Objects.equals(

                                activo,

                                actualizado.getIdEstado())) {

                        throw new IllegalStateException(

                                        "Oracle no confirmó la desactivación.");
                }
        }

        // ==================================================
        // REACTIVAR VEHICULO
        // ==================================================

        @Transactional(rollbackFor = Exception.class)
        public void reactivar(Long id) {

                validarIdentificador(

                                id,

                                "vehículo");

                Vehiculo v = buscar(id)

                                .orElseThrow(

                                                () -> new IllegalArgumentException(

                                                                "Vehículo no encontrado."));

                validarRelaciones(v);

                Long activo = estadoActivo();

                v.setIdEstado(activo);

                repository.modificar(v);

                Vehiculo actualizado = buscar(id)

                                .orElseThrow(

                                                () -> new IllegalStateException(

                                                                "No se encontró el vehículo "
                                                                                + "después de reactivarlo."));

                if (!Objects.equals(

                                activo,

                                actualizado.getIdEstado())) {

                        throw new IllegalStateException(

                                        "Oracle no confirmó la reactivación.");
                }
        }
}