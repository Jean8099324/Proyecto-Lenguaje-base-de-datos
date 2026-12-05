package com.rescatevial.service;

import com.rescatevial.domain.DatoContacto;
import com.rescatevial.domain.OpcionUbicacion;
import com.rescatevial.domain.Usuario;
import com.rescatevial.repository.DatoContactoRepository;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/*
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * SERVICIO PARA LA ADMINISTRACION
 * DE LOS DATOS DE CONTACTO
 * DE LOS USUARIOS.
 *
 * PERMITE ADMINISTRAR:
 *
 * - TELEFONOS.
 * - CORREOS ELECTRONICOS.
 * - DIRECCIONES.
 * - PROVINCIAS.
 * - CANTONES.
 * - DISTRITOS.
 *
 * OPTIMIZACION:
 *
 * CACHE TEMPORAL DE CATALOGOS
 * GEOGRAFICOS PARA REDUCIR
 * LAS CONSULTAS REPETIDAS A ORACLE.
 *
 * LOS DATOS PERSONALES NO
 * SE ALMACENAN EN CACHE.
 */

@Service
public class DatoContactoService {

        private static final Logger LOGGER = LoggerFactory.getLogger(
                        DatoContactoService.class);

        /*
         * TIEMPO DE VIGENCIA DE LA CACHE.
         *
         * LOS CATALOGOS SE ACTUALIZAN
         * CADA DIEZ MINUTOS CUANDO
         * EXISTE UNA NUEVA CONSULTA.
         */

        private static final long DURACION_CACHE = TimeUnit.MINUTES.toNanos(10);

        private final DatoContactoRepository repo;

        private final UsuarioService usuarios;

        private final EstadoService estados;

        /*
         * CONTROL DE CONCURRENCIA.
         *
         * EVITA QUE VARIOS USUARIOS
         * ACTUALICEN LOS CATALOGOS
         * SIMULTANEAMENTE.
         */

        private final Object bloqueoCache = new Object();

        /*
         * CACHE COMPARTIDA DE CATALOGOS.
         *
         * NO CONTIENE INFORMACION
         * PERSONAL DE LOS CLIENTES.
         */

        private volatile CatalogosUbicacion cacheUbicacion;

        // ==================================================
        // CONSTRUCTOR
        // ==================================================

        public DatoContactoService(
                        DatoContactoRepository repo,
                        UsuarioService usuarios,
                        EstadoService estados) {

                this.repo = repo;

                this.usuarios = usuarios;

                this.estados = estados;
        }

        // ==================================================
        // ESTRUCTURA DE CATALOGOS EN CACHE
        // ==================================================

        /*
         * ALMACENA LOS CATALOGOS
         * COMPLETOS Y LOS CATALOGOS ACTIVOS.
         *
         * EL TIEMPO DE CREACION PERMITE
         * DETERMINAR CUANDO DEBEN
         * CONSULTARSE NUEVAMENTE EN ORACLE.
         */

        private record CatalogosUbicacion(

                        List<OpcionUbicacion> provincias,

                        List<OpcionUbicacion> cantones,

                        List<OpcionUbicacion> distritos,

                        List<OpcionUbicacion> provinciasActivas,

                        List<OpcionUbicacion> cantonesActivos,

                        List<OpcionUbicacion> distritosActivos,

                        long fechaCarga) {
        }

        // ==================================================
        // CONSULTAR ESTADO EN ORACLE
        // ==================================================

        private Long estado(String nombre) {

                return estados.listar()
                                .stream()
                                .filter(e -> nombre.equalsIgnoreCase(
                                                e.getNombreEstado()))
                                .map(e -> e.getId())
                                .findFirst()
                                .orElseThrow(
                                                () -> new IllegalStateException(
                                                                "No existe el estado "
                                                                                + nombre
                                                                                + " en Oracle."));
        }

        // ==================================================
        // OBTENER ESTADO ACTIVO
        // ==================================================

        private Long activo() {

                return estado("ACTIVO");
        }

        // ==================================================
        // OBTENER ESTADO INACTIVO
        // ==================================================

        private Long inactivo() {

                return estado("INACTIVO");
        }

        // ==================================================
        // VALIDAR VIGENCIA DE CACHE
        // ==================================================

        private boolean cacheVigente(
                        CatalogosUbicacion catalogos) {

                return catalogos != null
                                && System.nanoTime()
                                                - catalogos.fechaCarga() < DURACION_CACHE;
        }

        // ==================================================
        // FILTRAR CATALOGOS ACTIVOS
        // ==================================================

        private List<OpcionUbicacion> filtrarActivos(
                        List<OpcionUbicacion> opciones,
                        Long estadoActivo) {

                return opciones.stream()
                                .filter(Objects::nonNull)
                                .filter(opcion -> Objects.equals(
                                                estadoActivo,
                                                opcion.getIdEstado()))
                                .toList();
        }

        // ==================================================
        // OBTENER CATALOGOS DE UBICACION
        // ==================================================

        /*
         * SI LA CACHE ESTA VIGENTE,
         * NO SE CONSULTA ORACLE.
         *
         * SI LA CACHE NO EXISTE O VENCIO,
         * SE CONSULTAN NUEVAMENTE
         * LOS TRES CATALOGOS.
         */

        private CatalogosUbicacion obtenerCatalogos() {

                CatalogosUbicacion actual = cacheUbicacion;

                /*
                 * PRIMERA VALIDACION.
                 *
                 * PERMITE CONSULTAR LA CACHE
                 * SIN BLOQUEAR OTROS USUARIOS.
                 */

                if (cacheVigente(actual)) {

                        return actual;
                }

                synchronized (bloqueoCache) {

                        /*
                         * SEGUNDA VALIDACION.
                         *
                         * OTRO USUARIO PUDO HABER
                         * ACTUALIZADO LOS CATALOGOS
                         * MIENTRAS SE ESPERABA.
                         */

                        actual = cacheUbicacion;

                        if (cacheVigente(actual)) {

                                return actual;
                        }

                        long inicio = System.nanoTime();

                        /*
                         * CONSULTAR UNA SOLA VEZ
                         * EL ESTADO ACTIVO.
                         */

                        Long estadoActivo = activo();

                        /*
                         * CONSULTAR LOS CATALOGOS
                         * COMPLETOS DESDE ORACLE.
                         */

                        List<OpcionUbicacion> provincias = List.copyOf(
                                        repo.provincias());

                        List<OpcionUbicacion> cantones = List.copyOf(
                                        repo.cantones());

                        List<OpcionUbicacion> distritos = List.copyOf(
                                        repo.distritos());

                        /*
                         * FILTRAR LOS CATALOGOS ACTIVOS.
                         */

                        List<OpcionUbicacion> provinciasActivas = filtrarActivos(
                                        provincias,
                                        estadoActivo);

                        List<OpcionUbicacion> cantonesActivos = filtrarActivos(
                                        cantones,
                                        estadoActivo);

                        List<OpcionUbicacion> distritosActivos = filtrarActivos(
                                        distritos,
                                        estadoActivo);

                        /*
                         * CONSTRUIR LA NUEVA CACHE.
                         *
                         * SOLAMENTE SE REEMPLAZA
                         * CUANDO TODAS LAS CONSULTAS
                         * TERMINAN CORRECTAMENTE.
                         */

                        CatalogosUbicacion nuevosCatalogos = new CatalogosUbicacion(

                                        provincias,

                                        cantones,

                                        distritos,

                                        provinciasActivas,

                                        cantonesActivos,

                                        distritosActivos,

                                        System.nanoTime());

                        cacheUbicacion = nuevosCatalogos;

                        long tiempo = TimeUnit.NANOSECONDS.toMillis(
                                        System.nanoTime() - inicio);

                        LOGGER.info(
                                        "CACHE UBICACION ACTUALIZADA | "
                                                        + "PROVINCIAS: {} | "
                                                        + "CANTONES: {} | "
                                                        + "DISTRITOS: {} | "
                                                        + "TIEMPO: {} MS",

                                        provinciasActivas.size(),

                                        cantonesActivos.size(),

                                        distritosActivos.size(),

                                        tiempo);

                        return nuevosCatalogos;
                }
        }

        // ==================================================
        // INVALIDAR CACHE DE UBICACION
        // ==================================================

        /*
         * PERMITE FORZAR UNA ACTUALIZACION
         * DE LOS CATALOGOS.
         *
         * PUEDE UTILIZARSE POSTERIORMENTE
         * DESDE LOS MODULOS ADMINISTRATIVOS
         * QUE MODIFIQUEN UBICACIONES.
         */

        public void invalidarCacheUbicacion() {

                synchronized (bloqueoCache) {

                        cacheUbicacion = null;
                }

                LOGGER.info(
                                "CACHE DE UBICACION INVALIDADA");
        }

        // ==================================================
        // CONSULTAR USUARIOS
        // ==================================================

        @Transactional(readOnly = true)
        public List<Usuario> usuarios() {

                return usuarios.getUsuarios(false);
        }

        // ==================================================
        // CONSULTAR USUARIO POR IDENTIFICADOR
        // ==================================================

        @Transactional(readOnly = true)
        public Usuario usuario(Long id) {

                if (id == null) {

                        throw new IllegalArgumentException(
                                        "Selecciona un usuario.");
                }

                return usuarios.getUsuarioPorId(id)
                                .orElseThrow(
                                                () -> new IllegalArgumentException(
                                                                "Usuario no encontrado."));
        }

        // ==================================================
        // LIMPIAR TEXTO
        // ==================================================

        private static String limpiar(
                        String valor) {

                return valor == null
                                ? null
                                : valor.trim();
        }

        // ==================================================
        // VALIDAR CAMPOS OBLIGATORIOS
        // ==================================================

        private static String requerido(
                        String valor,
                        String nombre) {

                valor = limpiar(valor);

                if (valor == null
                                || valor.isBlank()) {

                        throw new IllegalArgumentException(
                                        nombre + " es obligatorio.");
                }

                return valor;
        }

        // ==================================================
        // ASIGNAR NOMBRES DE ESTADOS
        // ==================================================

        private void nombres(
                        List<DatoContacto> datos) {

                Map<Long, String> etiquetas = estados.listar()
                                .stream()
                                .collect(
                                                Collectors.toMap(

                                                                estado -> estado.getId(),

                                                                estado -> estado.getNombreEstado(),

                                                                (a, b) -> a));

                datos.forEach(dato ->

                dato.setNombreEstado(

                                etiquetas.getOrDefault(

                                                dato.getIdEstado(),

                                                "SIN ESTADO")));
        }

        // ==================================================
        // CONSULTAR TELEFONOS
        // ==================================================

        @Transactional(readOnly = true)
        public List<DatoContacto> telefonos(
                        Long id) {

                usuario(id);

                var datos = repo.telefonos(id);

                nombres(datos);

                return datos;
        }

        // ==================================================
        // CONSULTAR CORREOS
        // ==================================================

        @Transactional(readOnly = true)
        public List<DatoContacto> correos(
                        Long id) {

                usuario(id);

                var datos = repo.correos(id);

                nombres(datos);

                return datos;
        }

        // ==================================================
        // CONSULTAR DIRECCIONES
        // ==================================================

        @Transactional(readOnly = true)
        public List<DatoContacto> direcciones(
                        Long id) {

                usuario(id);

                var datos = repo.direcciones(id);

                nombres(datos);

                /*
                 * EVITAR CONSULTAR LOS CATALOGOS
                 * CUANDO EL USUARIO NO TIENE
                 * DIRECCIONES REGISTRADAS.
                 */

                if (datos.isEmpty()) {

                        return datos;
                }

                /*
                 * REUTILIZAR CATALOGOS GEOGRAFICOS.
                 *
                 * SE UTILIZAN LOS CATALOGOS
                 * COMPLETOS PARA CONSERVAR
                 * LOS NOMBRES DE UBICACIONES
                 * QUE PUEDAN ESTAR INACTIVAS.
                 */

                CatalogosUbicacion catalogos = obtenerCatalogos();

                Map<Long, String> provincias = catalogos.provincias()
                                .stream()
                                .collect(
                                                Collectors.toMap(

                                                                opcion -> opcion.getId(),

                                                                opcion -> opcion.getNombre(),

                                                                (a, b) -> a));

                Map<Long, String> cantones = catalogos.cantones()
                                .stream()
                                .collect(
                                                Collectors.toMap(

                                                                opcion -> opcion.getId(),

                                                                opcion -> opcion.getNombre(),

                                                                (a, b) -> a));

                Map<Long, String> distritos = catalogos.distritos()
                                .stream()
                                .collect(
                                                Collectors.toMap(

                                                                opcion -> opcion.getId(),

                                                                opcion -> opcion.getNombre(),

                                                                (a, b) -> a));

                /*
                 * ASIGNAR NOMBRES DE UBICACION
                 * A LAS DIRECCIONES DEL USUARIO.
                 */

                datos.forEach(dato -> {

                        dato.setNombreProvincia(

                                        provincias.getOrDefault(

                                                        dato.getIdProvincia(),

                                                        "Sin provincia"));

                        dato.setNombreCanton(

                                        cantones.getOrDefault(

                                                        dato.getIdCanton(),

                                                        "Sin cantón"));

                        dato.setNombreDistrito(

                                        distritos.getOrDefault(

                                                        dato.getIdDistrito(),

                                                        "Sin distrito"));
                });

                return datos;
        }

        // ==================================================
        // CONSULTAR PROVINCIAS ACTIVAS
        // ==================================================

        public List<OpcionUbicacion> provincias() {

                return obtenerCatalogos()
                                .provinciasActivas();
        }

        // ==================================================
        // CONSULTAR CANTONES ACTIVOS
        // ==================================================

        public List<OpcionUbicacion> cantones() {

                return obtenerCatalogos()
                                .cantonesActivos();
        }

        // ==================================================
        // CONSULTAR DISTRITOS ACTIVOS
        // ==================================================

        public List<OpcionUbicacion> distritos() {

                return obtenerCatalogos()
                                .distritosActivos();
        }

        // ==================================================
        // BUSCAR DATO DE CONTACTO
        // ==================================================

        public DatoContacto buscar(

                        String tipo,

                        Long id,

                        String valor,

                        Long provincia,

                        Long canton,

                        Long distrito) {

                usuario(id);

                /*
                 * BUSCAR TELEFONO O CORREO.
                 */

                if ("telefono".equals(tipo)
                                || "correo".equals(tipo)) {

                        var todos = "telefono".equals(tipo)

                                        ? repo.telefonos(id)

                                        : repo.correos(id);

                        return todos.stream()

                                        .filter(dato -> Objects.equals(

                                                        dato.getValor(),

                                                        valor))

                                        .findFirst()

                                        .orElseThrow(

                                                        () -> new IllegalArgumentException(

                                                                        "El dato de contacto no existe."));
                }

                /*
                 * BUSCAR DIRECCION.
                 */

                if ("direccion".equals(tipo)) {

                        return repo.direcciones(id)

                                        .stream()

                                        .filter(dato ->

                                        Objects.equals(

                                                        dato.getIdProvincia(),

                                                        provincia)

                                                        && Objects.equals(

                                                                        dato.getIdCanton(),

                                                                        canton)

                                                        && Objects.equals(

                                                                        dato.getIdDistrito(),

                                                                        distrito))

                                        .findFirst()

                                        .orElseThrow(

                                                        () -> new IllegalArgumentException(

                                                                        "La dirección no existe."));
                }

                throw new IllegalArgumentException(
                                "Tipo de dato no válido.");
        }

        // ==================================================
        // VALIDAR DIRECCION
        // ==================================================

        /*
         * IMPORTANTE:
         *
         * PARA GUARDAR O MODIFICAR
         * UNA DIRECCION SE CONSULTA
         * DIRECTAMENTE ORACLE.
         *
         * NO SE UTILIZA LA CACHE
         * PARA VALIDAR REGISTROS.
         *
         * ESTO EVITA REGISTRAR
         * UBICACIONES DESACTUALIZADAS.
         */

        private void validarDireccion(
                        DatoContacto dato) {

                if (dato.getIdProvincia() == null

                                || dato.getIdCanton() == null

                                || dato.getIdDistrito() == null) {

                        throw new IllegalArgumentException(

                                        "Selecciona provincia, cantón y distrito.");
                }

                /*
                 * CONSULTAR UNA SOLA VEZ
                 * EL ESTADO ACTIVO.
                 */

                Long estadoActivo = activo();

                /*
                 * CONSULTAR PROVINCIA.
                 */

                var provincia = repo.provincias()

                                .stream()

                                .filter(opcion -> Objects.equals(

                                                opcion.getId(),

                                                dato.getIdProvincia()))

                                .findFirst();

                /*
                 * CONSULTAR CANTON.
                 */

                var canton = repo.cantones()

                                .stream()

                                .filter(opcion -> Objects.equals(

                                                opcion.getId(),

                                                dato.getIdCanton()))

                                .findFirst();

                /*
                 * CONSULTAR DISTRITO.
                 */

                var distrito = repo.distritos()

                                .stream()

                                .filter(opcion -> Objects.equals(

                                                opcion.getId(),

                                                dato.getIdDistrito()))

                                .findFirst();

                /*
                 * VALIDAR EXISTENCIA,
                 * RELACIONES Y ESTADOS.
                 */

                if (provincia.isEmpty()

                                || canton.isEmpty()

                                || distrito.isEmpty()

                                || !Objects.equals(

                                                canton.get().getIdPadre(),

                                                dato.getIdProvincia())

                                || !Objects.equals(

                                                distrito.get().getIdPadre(),

                                                dato.getIdCanton())

                                || !Objects.equals(

                                                estadoActivo,

                                                provincia.get().getIdEstado())

                                || !Objects.equals(

                                                estadoActivo,

                                                canton.get().getIdEstado())

                                || !Objects.equals(

                                                estadoActivo,

                                                distrito.get().getIdEstado())) {

                        throw new IllegalArgumentException(

                                        "La provincia, el cantón y el distrito "

                                                        + "no corresponden entre sí "

                                                        + "o están inactivos.");
                }

                /*
                 * NORMALIZAR OTRAS SEÑAS.
                 */

                dato.setOtrasSenas(

                                normalizarSenas(

                                                dato.getOtrasSenas()));

                if (dato.getOtrasSenas() != null

                                && dato.getOtrasSenas().length() > 200) {

                        throw new IllegalArgumentException(

                                        "Las otras señas deben tener "

                                                        + "200 caracteres como máximo.");
                }
        }

        // ==================================================
        // VERIFICAR EXISTENCIA DE TELEFONO O CORREO
        // ==================================================

        private boolean existeValor(

                        String tipo,

                        Long id,

                        String valor,

                        Long estado) {

                var datos = "telefono".equals(tipo)

                                ? repo.telefonos(id)

                                : repo.correos(id);

                return datos.stream()

                                .anyMatch(dato ->

                                Objects.equals(

                                                limpiar(dato.getValor()),

                                                limpiar(valor))

                                                && Objects.equals(

                                                                dato.getIdEstado(),

                                                                estado));
        }

        // ==================================================
        // NORMALIZAR OTRAS SEÑAS
        // ==================================================

        private static String normalizarSenas(
                        String valor) {

                String limpio = limpiar(valor);

                return limpio == null
                                || limpio.isEmpty()

                                                ? null

                                                : limpio;
        }

        // ==================================================
        // INSERTAR O REACTIVAR DIRECCION
        // ==================================================

        private void insertarOReactivarDireccion(
                        DatoContacto nueva) {

                /*
                 * CONSULTAR UNA SOLA VEZ
                 * EL ESTADO ACTIVO.
                 */

                Long estadoActivo = activo();

                var existente = repo.direcciones(

                                nueva.getIdUsuario())

                                .stream()

                                .filter(dato ->

                                Objects.equals(

                                                dato.getIdProvincia(),

                                                nueva.getIdProvincia())

                                                && Objects.equals(

                                                                dato.getIdCanton(),

                                                                nueva.getIdCanton())

                                                && Objects.equals(

                                                                dato.getIdDistrito(),

                                                                nueva.getIdDistrito()))

                                .findFirst();

                nueva.setIdEstado(
                                estadoActivo);

                /*
                 * REACTIVAR DIRECCION EXISTENTE.
                 */

                if (existente.isPresent()) {

                        if (Objects.equals(

                                        estadoActivo,

                                        existente.get().getIdEstado())) {

                                throw new IllegalArgumentException(

                                                "El cliente ya tiene esa "

                                                                + "dirección registrada.");
                        }

                        repo.modificarDireccion(nueva);

                } else {

                        /*
                         * INSERTAR NUEVA DIRECCION.
                         */

                        repo.insertarDireccion(nueva);
                }

                /*
                 * CONFIRMAR REGISTRO EN ORACLE.
                 */

                if (!existeDireccion(

                                nueva,

                                estadoActivo)) {

                        throw new IllegalStateException(

                                        "Oracle no confirmó "

                                                        + "la dirección del cliente.");
                }
        }

        // ==================================================
        // VERIFICAR EXISTENCIA DE DIRECCION
        // ==================================================

        private boolean existeDireccion(

                        DatoContacto dato,

                        Long estado) {

                return repo.direcciones(

                                dato.getIdUsuario())

                                .stream()

                                .anyMatch(direccion ->

                                Objects.equals(

                                                direccion.getIdProvincia(),

                                                dato.getIdProvincia())

                                                && Objects.equals(

                                                                direccion.getIdCanton(),

                                                                dato.getIdCanton())

                                                && Objects.equals(

                                                                direccion.getIdDistrito(),

                                                                dato.getIdDistrito())

                                                && Objects.equals(

                                                                direccion.getIdEstado(),

                                                                estado)

                                                && Objects.equals(

                                                                normalizarSenas(

                                                                                direccion.getOtrasSenas()),

                                                                normalizarSenas(

                                                                                dato.getOtrasSenas())));
        }

        // ==================================================
        // GUARDAR DATO DE CONTACTO
        // ==================================================

        @Transactional
        public void guardar(

                        String tipo,

                        DatoContacto dato,

                        boolean editar) {

                usuario(
                                dato.getIdUsuario());

                // ==============================================
                // TELEFONOS Y CORREOS
                // ==============================================

                if ("telefono".equals(tipo)

                                || "correo".equals(tipo)) {

                        String valor = requerido(

                                        dato.getValor(),

                                        "El dato");

                        dato.setValor(valor);

                        int maximo = "telefono".equals(tipo)

                                        ? 8

                                        : 150;

                        /*
                         * VALIDAR LONGITUD.
                         */

                        if (valor.length() > maximo) {

                                throw new IllegalArgumentException(

                                                "El valor supera "

                                                                + "la longitud permitida.");
                        }

                        /*
                         * VALIDAR TELEFONO.
                         */

                        if ("telefono".equals(tipo)

                                        && !valor.matches("\\d{8}")) {

                                throw new IllegalArgumentException(

                                                "El teléfono debe contener "

                                                                + "exactamente 8 dígitos numéricos.");
                        }

                        /*
                         * VALIDAR CORREO ELECTRONICO.
                         */

                        if ("correo".equals(tipo)

                                        && !valor.matches(

                                                        "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {

                                throw new IllegalArgumentException(

                                                "Indica un correo válido.");
                        }

                        // ==========================================
                        // MODIFICAR DATO EXISTENTE
                        // ==========================================

                        if (editar) {

                                var anterior = buscar(

                                                tipo,

                                                dato.getIdUsuario(),

                                                dato.getValorAnterior(),

                                                null,

                                                null,

                                                null);

                                if ("telefono".equals(tipo)) {

                                        repo.modificarTelefono(

                                                        dato.getIdUsuario(),

                                                        anterior.getValor(),

                                                        valor,

                                                        anterior.getIdEstado());

                                } else {

                                        repo.modificarCorreo(

                                                        dato.getIdUsuario(),

                                                        anterior.getValor(),

                                                        valor,

                                                        anterior.getIdEstado());
                                }

                                /*
                                 * CONFIRMAR MODIFICACION.
                                 */

                                if (!existeValor(

                                                tipo,

                                                dato.getIdUsuario(),

                                                valor,

                                                anterior.getIdEstado())) {

                                        throw new IllegalStateException(

                                                        "Oracle no confirmó "

                                                                        + "la modificación.");
                                }

                        } else {

                                // ======================================
                                // INSERTAR NUEVO DATO
                                // ======================================

                                var datosExistentes =

                                                "telefono".equals(tipo)

                                                                ? repo.telefonos(

                                                                                dato.getIdUsuario())

                                                                : repo.correos(

                                                                                dato.getIdUsuario());

                                /*
                                 * VALIDAR REGISTROS DUPLICADOS.
                                 */

                                boolean duplicado = datosExistentes

                                                .stream()

                                                .anyMatch(actual ->

                                                Objects.equals(

                                                                limpiar(actual.getValor()),

                                                                limpiar(valor)));

                                if (duplicado) {

                                        throw new IllegalArgumentException(

                                                        "Este "

                                                                        + ("telefono".equals(tipo)

                                                                                        ? "teléfono"

                                                                                        : "correo")

                                                                        + " ya existe para este usuario. "

                                                                        + "Reactívalo si está inactivo.");
                                }

                                /*
                                 * CONSULTAR ESTADO ACTIVO
                                 * UNA SOLA VEZ.
                                 */

                                Long estadoActivo = activo();

                                dato.setValor(valor);

                                dato.setIdEstado(
                                                estadoActivo);

                                /*
                                 * INSERTAR TELEFONO O CORREO.
                                 */

                                if ("telefono".equals(tipo)) {

                                        repo.insertarTelefono(dato);

                                } else {

                                        repo.insertarCorreo(dato);
                                }

                                /*
                                 * CONFIRMAR REGISTRO.
                                 */

                                if (!existeValor(

                                                tipo,

                                                dato.getIdUsuario(),

                                                valor,

                                                estadoActivo)) {

                                        throw new IllegalStateException(

                                                        "Oracle no confirmó el registro.");
                                }
                        }

                } else if ("direccion".equals(tipo)) {

                        // ==========================================
                        // DIRECCIONES
                        // ==========================================

                        validarDireccion(dato);

                        if (editar) {

                                var anterior = buscar(

                                                tipo,

                                                dato.getIdUsuario(),

                                                null,

                                                dato.getIdProvincia(),

                                                dato.getIdCanton(),

                                                dato.getIdDistrito());

                                dato.setIdEstado(

                                                anterior.getIdEstado());

                                repo.modificarDireccion(dato);

                        } else {

                                /*
                                 * VALIDAR DIRECCION DUPLICADA.
                                 */

                                boolean duplicada = repo.direcciones(

                                                dato.getIdUsuario())

                                                .stream()

                                                .anyMatch(direccion ->

                                                Objects.equals(

                                                                direccion.getIdProvincia(),

                                                                dato.getIdProvincia())

                                                                && Objects.equals(

                                                                                direccion.getIdCanton(),

                                                                                dato.getIdCanton())

                                                                && Objects.equals(

                                                                                direccion.getIdDistrito(),

                                                                                dato.getIdDistrito()));

                                if (duplicada) {

                                        throw new IllegalArgumentException(

                                                        "Esta ubicación ya existe "

                                                                        + "para el usuario. "

                                                                        + "Edita o reactiva "

                                                                        + "la dirección existente.");
                                }

                                dato.setIdEstado(activo());

                                repo.insertarDireccion(dato);
                        }

                        /*
                         * CONFIRMAR CAMBIOS EN ORACLE.
                         */

                        if (!existeDireccion(

                                        dato,

                                        dato.getIdEstado())) {

                                throw new IllegalStateException(

                                                "Oracle no confirmó "

                                                                + "los cambios de la dirección.");
                        }

                } else {

                        throw new IllegalArgumentException(

                                        "Tipo de dato no válido.");
                }
        }

        // ==================================================
        // ACTUALIZAR DIRECCION DESDE INCIDENTE
        // ==================================================

        @Transactional
        public void actualizarDireccionDesdeIncidente(

                        Long usuarioId,

                        Long provinciaOriginal,

                        Long cantonOriginal,

                        Long distritoOriginal,

                        DatoContacto nueva) {

                usuario(usuarioId);

                nueva.setIdUsuario(usuarioId);

                /*
                 * VALIDAR NUEVA DIRECCION
                 * DIRECTAMENTE EN ORACLE.
                 */

                validarDireccion(nueva);

                DatoContacto anterior = buscar(

                                "direccion",

                                usuarioId,

                                null,

                                provinciaOriginal,

                                cantonOriginal,

                                distritoOriginal);

                /*
                 * VERIFICAR SI SE CONSERVA
                 * LA MISMA UBICACION.
                 */

                boolean mismaClave =

                                Objects.equals(

                                                provinciaOriginal,

                                                nueva.getIdProvincia())

                                                && Objects.equals(

                                                                cantonOriginal,

                                                                nueva.getIdCanton())

                                                && Objects.equals(

                                                                distritoOriginal,

                                                                nueva.getIdDistrito());

                if (mismaClave) {

                        nueva.setIdEstado(

                                        anterior.getIdEstado());

                        repo.modificarDireccion(nueva);

                        if (!existeDireccion(

                                        nueva,

                                        nueva.getIdEstado())) {

                                throw new IllegalStateException(

                                                "Oracle no confirmó "

                                                                + "la dirección actualizada.");
                        }

                        return;
                }

                /*
                 * INSERTAR O REACTIVAR
                 * LA NUEVA DIRECCION.
                 */

                insertarOReactivarDireccion(nueva);

                /*
                 * CONSULTAR ESTADO INACTIVO
                 * UNA SOLA VEZ.
                 */

                Long estadoInactivo = inactivo();

                /*
                 * DESACTIVAR DIRECCION ANTERIOR.
                 */

                anterior.setIdEstado(

                                estadoInactivo);

                repo.eliminarDireccion(anterior);

                /*
                 * CONFIRMAR DESACTIVACION.
                 */

                boolean anteriorActiva =

                                repo.direcciones(usuarioId)

                                                .stream()

                                                .anyMatch(direccion ->

                                                Objects.equals(

                                                                direccion.getIdProvincia(),

                                                                provinciaOriginal)

                                                                && Objects.equals(

                                                                                direccion.getIdCanton(),

                                                                                cantonOriginal)

                                                                && Objects.equals(

                                                                                direccion.getIdDistrito(),

                                                                                distritoOriginal)

                                                                && !Objects.equals(

                                                                                estadoInactivo,

                                                                                direccion.getIdEstado()));

                if (anteriorActiva) {

                        throw new IllegalStateException(

                                        "Oracle no confirmó "

                                                        + "la desactivación "

                                                        + "de la dirección anterior.");
                }
        }

        // ==================================================
        // CREAR DIRECCION DESDE INCIDENTE
        // ==================================================

        @Transactional
        public void crearDireccionDesdeIncidente(

                        Long usuarioId,

                        DatoContacto nueva) {

                usuario(usuarioId);

                nueva.setIdUsuario(usuarioId);

                validarDireccion(nueva);

                insertarOReactivarDireccion(nueva);
        }

        // ==================================================
        // CAMBIAR ESTADO DE DATO DE CONTACTO
        // ==================================================

        @Transactional
        public void cambiarEstado(

                        String tipo,

                        DatoContacto identificador,

                        boolean reactivar) {

                /*
                 * CONSULTAR REGISTRO EXISTENTE.
                 */

                var anterior = buscar(

                                tipo,

                                identificador.getIdUsuario(),

                                identificador.getValor(),

                                identificador.getIdProvincia(),

                                identificador.getIdCanton(),

                                identificador.getIdDistrito());

                /*
                 * DETERMINAR NUEVO ESTADO.
                 */

                Long nuevoEstado = reactivar

                                ? activo()

                                : inactivo();

                if (Objects.equals(

                                anterior.getIdEstado(),

                                nuevoEstado)) {

                        throw new IllegalArgumentException(

                                        "El registro ya tiene ese estado.");
                }

                // ==============================================
                // CAMBIAR ESTADO DE TELEFONO
                // ==============================================

                if ("telefono".equals(tipo)) {

                        if (reactivar) {

                                repo.modificarTelefono(

                                                anterior.getIdUsuario(),

                                                anterior.getValor(),

                                                anterior.getValor(),

                                                nuevoEstado);

                        } else {

                                repo.eliminarTelefono(

                                                anterior.getIdUsuario(),

                                                anterior.getValor());
                        }

                        if (!existeValor(

                                        tipo,

                                        anterior.getIdUsuario(),

                                        anterior.getValor(),

                                        nuevoEstado)) {

                                throw new IllegalStateException(

                                                "Oracle no confirmó "

                                                                + "el cambio de estado.");
                        }

                } else if ("correo".equals(tipo)) {

                        // ==========================================
                        // CAMBIAR ESTADO DE CORREO
                        // ==========================================

                        if (reactivar) {

                                repo.modificarCorreo(

                                                anterior.getIdUsuario(),

                                                anterior.getValor(),

                                                anterior.getValor(),

                                                nuevoEstado);

                        } else {

                                repo.eliminarCorreo(

                                                anterior.getIdUsuario(),

                                                anterior.getValor());
                        }

                        if (!existeValor(

                                        tipo,

                                        anterior.getIdUsuario(),

                                        anterior.getValor(),

                                        nuevoEstado)) {

                                throw new IllegalStateException(

                                                "Oracle no confirmó "

                                                                + "el cambio de estado.");
                        }

                } else if ("direccion".equals(tipo)) {

                        // ==========================================
                        // CAMBIAR ESTADO DE DIRECCION
                        // ==========================================

                        anterior.setIdEstado(nuevoEstado);

                        if (reactivar) {

                                repo.modificarDireccion(anterior);

                        } else {

                                repo.eliminarDireccion(anterior);
                        }

                        if (!existeDireccion(

                                        anterior,

                                        nuevoEstado)) {

                                throw new IllegalStateException(

                                                "Oracle no confirmó "

                                                                + "el cambio de estado "

                                                                + "de la dirección.");
                        }

                } else {

                        throw new IllegalArgumentException(

                                        "Tipo de dato no válido.");
                }
        }
}