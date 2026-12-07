package com.rescatevial.service;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.DatoContacto;
import com.rescatevial.domain.Incidente;
import com.rescatevial.domain.Usuario;
import com.rescatevial.domain.Vehiculo;

@Service
public class PortalClienteService {

        private static final Logger LOGGER = LoggerFactory.getLogger(PortalClienteService.class);

        private static final ZoneId ZONA_COSTA_RICA = ZoneId.of("America/Costa_Rica");

        private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

        private final UsuarioService usuarios;
        private final VehiculoService vehiculos;
        private final IncidenteService incidentes;
        private final DatoContactoService datos;
        private final EstadoService estados;

        public PortalClienteService(
                        UsuarioService usuarios,
                        VehiculoService vehiculos,
                        IncidenteService incidentes,
                        DatoContactoService datos,
                        EstadoService estados) {

                this.usuarios = usuarios;
                this.vehiculos = vehiculos;
                this.incidentes = incidentes;
                this.datos = datos;
                this.estados = estados;
        }

        /*
         * OBTENER USUARIO AUTENTICADO
         *
         * DESCRIPCION:
         * OBTIENE EL USUARIO ACTUAL DESDE
         * LA SESION DE SPRING SECURITY.
         */

        public Usuario actual(Authentication auth) {

                if (auth == null
                                || !auth.isAuthenticated()
                                || auth.getAuthorities().stream()
                                                .noneMatch(a -> "ROLE_CLIENT".equals(a.getAuthority())
                                                                || "ROLE_ADMIN".equals(a.getAuthority()))) {

                        throw new AccessDeniedException(
                                        "Acceso restringido.");
                }

                Usuario usuario = usuarios
                                .getUsuarioPorUsername(auth.getName())
                                .orElseThrow(() -> new AccessDeniedException(
                                                "No fue posible identificar al usuario."));

                if (usuario.getId() == null
                                || usuario.getId() <= 0) {

                        throw new AccessDeniedException(
                                        "El usuario no tiene un identificador válido.");
                }

                return usuario;
        }

        /*
         * CONSULTAR VEHICULO PROPIO
         *
         * DESCRIPCION:
         * VALIDA LA PROPIEDAD DEL VEHICULO
         * PARA CONSULTAS Y MODIFICACIONES PRIVADAS.
         */

        public Vehiculo vehiculoPropio(
                        Authentication auth,
                        Long id) {

                Long usuarioId = actual(auth).getId();

                validarIdentificador(
                                id,
                                "vehículo");

                return vehiculos.buscar(id)
                                .filter(v -> Objects.equals(
                                                usuarioId,
                                                v.getIdUsuario()))
                                .orElseThrow(() -> new AccessDeniedException(
                                                "No tiene acceso a este vehículo."));
        }

        /*
         * CONSULTAR INCIDENTE PROPIO
         *
         * DESCRIPCION:
         * PERMITE CONSULTAR UNICAMENTE LOS
         * INCIDENTES DEL CLIENTE AUTENTICADO.
         */

        public Incidente incidentePropio(
                        Authentication auth,
                        Long id) {

                Long usuarioId = actual(auth).getId();

                validarIdentificador(
                                id,
                                "incidente");

                return incidentes.buscar(id)
                                .filter(i -> Objects.equals(
                                                usuarioId,
                                                i.getIdUsuario()))
                                .orElseThrow(() -> new AccessDeniedException(
                                                "No tiene acceso a este incidente."));
        }

        /*
         * AGREGAR VEHICULO PROPIO
         *
         * DESCRIPCION:
         * REGISTRA UN VEHICULO EN LA CUENTA
         * DEL CLIENTE AUTENTICADO.
         */

        @Transactional(rollbackFor = Exception.class)
        public void agregarVehiculo(
                        Authentication auth,
                        Vehiculo formulario) {

                Usuario usuario = actual(auth);

                validarDatosVehiculo(formulario);

                Vehiculo nuevo = new Vehiculo();

                nuevo.setPlaca(
                                normalizarPlaca(formulario.getPlaca()));

                nuevo.setCodigoChasis(
                                limpiarTexto(formulario.getCodigoChasis()));

                nuevo.setIdMarca(
                                formulario.getIdMarca());

                nuevo.setIdModelo(
                                formulario.getIdModelo());

                nuevo.setIdAnio(
                                formulario.getIdAnio());

                nuevo.setIdUsuario(
                                usuario.getId());

                vehiculos.guardar(nuevo);
        }

        /*
         * GUARDAR DATO DE CONTACTO
         *
         * DESCRIPCION:
         * ASOCIA EL DATO DE CONTACTO CON
         * EL USUARIO AUTENTICADO.
         */

        @Transactional(rollbackFor = Exception.class)
        public void guardarDato(
                        Authentication auth,
                        String tipo,
                        DatoContacto dato,
                        boolean editar) {

                if (dato == null) {

                        throw new IllegalArgumentException(
                                        "Debe indicar el dato de contacto.");
                }

                dato.setIdUsuario(
                                actual(auth).getId());

                datos.guardar(
                                tipo,
                                dato,
                                editar);
        }

        /*
         * MODIFICAR ESTADO DEL DATO DE CONTACTO
         */

        @Transactional(rollbackFor = Exception.class)
        public void estadoDato(
                        Authentication auth,
                        String tipo,
                        DatoContacto dato,
                        boolean reactivar) {

                if (dato == null) {

                        throw new IllegalArgumentException(
                                        "Debe indicar el dato de contacto.");
                }

                dato.setIdUsuario(
                                actual(auth).getId());

                datos.cambiarEstado(
                                tipo,
                                dato,
                                reactivar);
        }

        /*
         * ACTUALIZAR PERFIL DEL CLIENTE
         */

        @Transactional(rollbackFor = Exception.class)
        public void actualizarPerfil(
                        Authentication auth,
                        String nombre,
                        String apellido,
                        String segundo) {

                Usuario usuario = actual(auth);

                if (nombre == null
                                || nombre.isBlank()
                                || nombre.trim().length() > 100
                                || apellido == null
                                || apellido.isBlank()
                                || apellido.trim().length() > 100
                                || (segundo != null
                                                && segundo.trim().length() > 100)) {

                        throw new IllegalArgumentException(
                                        "Revise el nombre y los apellidos "
                                                        + "(máximo 100 caracteres por campo).");
                }

                usuarios.actualizarNombreDesdeIncidente(
                                usuario.getId(),
                                nombre.trim(),
                                apellido.trim(),
                                limpiarTexto(segundo));
        }

        /*
         * REPORTAR INCIDENTE CON VEHICULO PROPIO
         *
         * DESCRIPCION:
         * CONSERVA LA COMPATIBILIDAD CON EL
         * CONTROLADOR Y FORMULARIO ACTUALES.
         */

        @Transactional(rollbackFor = Exception.class)
        public void reportar(
                        Authentication auth,
                        Long vehiculoId,
                        Long tipo,
                        Long provincia,
                        Long canton,
                        Long distrito,
                        String senas,
                        String detalles,
                        String nombreContacto,
                        String primerApellidoContacto,
                        String segundoApellidoContacto,
                        String telefono,
                        String correo) {

                Usuario usuario = actual(auth);

                try {

                        Vehiculo vehiculo = vehiculoPropio(
                                        auth,
                                        vehiculoId);

                        registrarIncidente(
                                        usuario,
                                        vehiculo,
                                        tipo,
                                        provincia,
                                        canton,
                                        distrito,
                                        senas,
                                        detalles,
                                        nombreContacto,
                                        primerApellidoContacto,
                                        segundoApellidoContacto,
                                        telefono,
                                        correo);

                } catch (RuntimeException e) {

                        LOGGER.error(
                                        "ERROR AL REPORTAR INCIDENTE | "
                                                        + "USUARIO: {} | VEHICULO: {}",
                                        usuario.getId(),
                                        vehiculoId,
                                        e);

                        throw e;
                }
        }

        /*
         * REPORTAR INCIDENTE CON OTRO VEHICULO
         *
         * DESCRIPCION:
         * PERMITE SOLICITAR ASISTENCIA PARA
         * UN VEHICULO REGISTRADO SIN EXIGIR
         * QUE EL CLIENTE SEA SU PROPIETARIO.
         *
         * NO MODIFICA EL PROPIETARIO DEL VEHICULO.
         */

        @Transactional(rollbackFor = Exception.class)
        public void reportarOtroVehiculo(
                        Authentication auth,
                        Long vehiculoId,
                        Long tipo,
                        Long provincia,
                        Long canton,
                        Long distrito,
                        String senas,
                        String detalles,
                        String nombreContacto,
                        String primerApellidoContacto,
                        String segundoApellidoContacto,
                        String telefono,
                        String correo) {

                Usuario usuario = actual(auth);

                try {

                        validarIdentificador(
                                        vehiculoId,
                                        "vehículo");

                        Vehiculo vehiculo = vehiculos.buscar(vehiculoId)
                                        .orElseThrow(() -> new IllegalArgumentException(
                                                        "El vehículo indicado no está registrado."));

                        registrarIncidente(
                                        usuario,
                                        vehiculo,
                                        tipo,
                                        provincia,
                                        canton,
                                        distrito,
                                        senas,
                                        detalles,
                                        nombreContacto,
                                        primerApellidoContacto,
                                        segundoApellidoContacto,
                                        telefono,
                                        correo);

                } catch (RuntimeException e) {

                        LOGGER.error(
                                        "ERROR AL REPORTAR OTRO VEHICULO | "
                                                        + "USUARIO: {} | VEHICULO: {}",
                                        usuario.getId(),
                                        vehiculoId,
                                        e);

                        throw e;
                }
        }

        /*
         * REPORTAR INCIDENTE CON VEHICULO NUEVO
         *
         * DESCRIPCION:
         * REGISTRA UN VEHICULO NUEVO Y CREA
         * EL INCIDENTE DEL CLIENTE SOLICITANTE.
         *
         * EL REGISTRO DEL VEHICULO Y DEL INCIDENTE
         * SE REALIZA DENTRO DE UNA TRANSACCION.
         *
         * EL SOLICITANTE NO SE ASIGNA AUTOMATICAMENTE
         * COMO PROPIETARIO DEL VEHICULO.
         */

        @Transactional(rollbackFor = Exception.class)
        public void reportarVehiculoNuevo(
                        Authentication auth,
                        Vehiculo formulario,
                        Long tipo,
                        Long provincia,
                        Long canton,
                        Long distrito,
                        String senas,
                        String detalles,
                        String nombreContacto,
                        String primerApellidoContacto,
                        String segundoApellidoContacto,
                        String telefono,
                        String correo) {

                Usuario usuario = actual(auth);

                try {

                        validarDatosVehiculo(formulario);

                        validarDatosReporte(
                                        tipo,
                                        provincia,
                                        canton,
                                        distrito,
                                        senas,
                                        detalles,
                                        nombreContacto,
                                        primerApellidoContacto,
                                        segundoApellidoContacto,
                                        telefono,
                                        correo);

                        Vehiculo nuevo = new Vehiculo();

                        nuevo.setPlaca(
                                        normalizarPlaca(formulario.getPlaca()));

                        nuevo.setCodigoChasis(
                                        limpiarTexto(formulario.getCodigoChasis()));

                        nuevo.setIdMarca(
                                        formulario.getIdMarca());

                        nuevo.setIdModelo(
                                        formulario.getIdModelo());

                        nuevo.setIdAnio(
                                        formulario.getIdAnio());

                        nuevo.setIdUsuario(null);

                        nuevo.setIdEstado(
                                        vehiculos.estadoActivo());

                        vehiculos.guardar(nuevo);

                        /*
                         * VALIDAR QUE EL SERVICIO DE VEHICULOS
                         * RECUPERE EL IDENTIFICADOR GENERADO.
                         */

                        if (nuevo.getId() == null
                                        || nuevo.getId() <= 0) {

                                throw new IllegalStateException(
                                                "No fue posible recuperar el identificador "
                                                                + "del vehículo registrado.");
                        }

                        registrarIncidente(
                                        usuario,
                                        nuevo,
                                        tipo,
                                        provincia,
                                        canton,
                                        distrito,
                                        senas,
                                        detalles,
                                        nombreContacto,
                                        primerApellidoContacto,
                                        segundoApellidoContacto,
                                        telefono,
                                        correo);

                } catch (RuntimeException e) {

                        LOGGER.error(
                                        "ERROR AL REPORTAR VEHICULO NUEVO | "
                                                        + "USUARIO: {}",
                                        usuario.getId(),
                                        e);

                        throw e;
                }
        }

        /*
         * REGISTRAR INCIDENTE
         *
         * DESCRIPCION:
         * CENTRALIZA EL REGISTRO DE INCIDENTES
         * PARA LOS DIFERENTES TIPOS DE VEHICULOS.
         */

        private void registrarIncidente(
                        Usuario usuario,
                        Vehiculo vehiculo,
                        Long tipo,
                        Long provincia,
                        Long canton,
                        Long distrito,
                        String senas,
                        String detalles,
                        String nombreContacto,
                        String primerApellidoContacto,
                        String segundoApellidoContacto,
                        String telefono,
                        String correo) {

                if (vehiculo == null) {

                        throw new IllegalArgumentException(
                                        "Debe indicar un vehículo.");
                }

                validarIdentificador(
                                vehiculo.getId(),
                                "vehículo");

                if (!Objects.equals(
                                vehiculos.estadoActivo(),
                                vehiculo.getIdEstado())) {

                        throw new IllegalArgumentException(
                                        "El vehículo se encuentra inactivo.");
                }

                if (incidentes.vehiculoConIncidenteEnProceso(vehiculo.getId())) {

                        throw new IllegalArgumentException(
                                        "El vehículo " + (vehiculo.getPlaca() != null ? vehiculo.getPlaca() + " " : "")
                                                        + "ya está siendo atendido en otro incidente en proceso.");
                }

                validarDatosReporte(
                                tipo,
                                provincia,
                                canton,
                                distrito,
                                senas,
                                detalles,
                                nombreContacto,
                                primerApellidoContacto,
                                segundoApellidoContacto,
                                telefono,
                                correo);

                /*
                 * OBTENER ESTADO INICIAL DEL INCIDENTE
                 */

                Long estadoReportado = estados.listar()
                                .stream()
                                .filter(e -> e.getNombreEstado() != null
                                                && "REPORTADO".equalsIgnoreCase(
                                                                e.getNombreEstado().trim()))
                                .map(e -> e.getId())
                                .findFirst()
                                .orElseThrow(() -> new IllegalStateException(
                                                "No existe el estado REPORTADO."));

                /*
                 * OBTENER PRIORIDAD INICIAL
                 */

                Long prioridadMedia = incidentes.prioridades()
                                .stream()
                                .filter(p -> p.getEtiqueta() != null
                                                && "MEDIA".equalsIgnoreCase(
                                                                p.getEtiqueta().trim()))
                                .map(p -> p.getId())
                                .findFirst()
                                .orElseThrow(() -> new IllegalStateException(
                                                "No existe la prioridad MEDIA."));

                /*
                 * OBTENER FECHA Y HORA DE COSTA RICA
                 */

                ZonedDateTime ahora = ZonedDateTime.now(ZONA_COSTA_RICA);

                /*
                 * CREAR OBJETO INCIDENTE
                 */

                Incidente incidente = new Incidente();

                /*
                 * ASOCIAR AL CLIENTE SOLICITANTE
                 * Y NO AL PROPIETARIO DEL VEHICULO.
                 */

                incidente.setIdCliente(
                                usuario.getId());

                incidente.setIdUsuario(
                                usuario.getId());

                incidente.setIdVehiculo(
                                vehiculo.getId());

                incidente.setIdTipoIncidente(tipo);

                incidente.setIdProvincia(provincia);

                incidente.setIdCanton(canton);

                incidente.setIdDistrito(distrito);

                /*
                 * DESCRIPCION LIBRE DEL INCIDENTE
                 */

                incidente.setDetalles(
                                detalles.trim());

                incidente.setOtrasSenas(
                                senas.trim());

                incidente.setFechaReporte(
                                ahora.toLocalDate());

                incidente.setHoraReporte(
                                ahora.format(FORMATO_HORA));

                incidente.setIdEstado(
                                estadoReportado);

                incidente.setIdPrioridad(
                                prioridadMedia);

                /*
                 * EL CLIENTE NO ASIGNA EL TALLER.
                 * ADMINISTRACION DETERMINA EL TRASLADO.
                 */

                incidente.setIdTaller(null);

                /*
                 * DATOS DE LA PERSONA REPORTANTE
                 */

                incidente.setNombreReportante(
                                nombreContacto.trim());

                incidente.setPrimerApellidoReportante(
                                limpiarTexto(primerApellidoContacto));

                incidente.setSegundoApellidoReportante(
                                limpiarTexto(segundoApellidoContacto));

                incidente.setTelefonoReportante(
                                telefono.trim());

                incidente.setCorreoReportante(
                                limpiarTexto(correo));

                LOGGER.info(
                                "REGISTRANDO INCIDENTE | "
                                                + "CLIENTE: {} | VEHICULO: {}",
                                usuario.getId(),
                                vehiculo.getId());

                /*
                 * REGISTRAR INCIDENTE MEDIANTE EL
                 * SERVICIO Y LOS PROCEDIMIENTOS DE ORACLE.
                 */

                incidentes.guardar(incidente);

                LOGGER.info(
                                "REGISTRO DE INCIDENTE EJECUTADO | "
                                                + "CLIENTE: {} | VEHICULO: {}",
                                usuario.getId(),
                                vehiculo.getId());
        }

        /*
         * VALIDAR DATOS DEL REPORTE
         *
         * DESCRIPCION:
         * VALIDA LOS DATOS INGRESADOS POR
         * EL CLIENTE ANTES DE REGISTRAR.
         */

        private void validarDatosReporte(
                        Long tipo,
                        Long provincia,
                        Long canton,
                        Long distrito,
                        String senas,
                        String detalles,
                        String nombreContacto,
                        String primerApellidoContacto,
                        String segundoApellidoContacto,
                        String telefono,
                        String correo) {

                validarIdentificador(
                                tipo,
                                "tipo de incidente");

                validarIdentificador(
                                provincia,
                                "provincia");

                validarIdentificador(
                                canton,
                                "cantón");

                validarIdentificador(
                                distrito,
                                "distrito");

                /*
                 * VALIDAR NOMBRE DEL CONTACTO
                 */

                if (nombreContacto == null
                                || nombreContacto.isBlank()
                                || nombreContacto.trim().length() > 100) {

                        throw new IllegalArgumentException(
                                        "Indique el nombre del contacto "
                                                        + "(máximo 100 caracteres).");
                }

                /*
                 * VALIDAR APELLIDOS
                 */

                if ((primerApellidoContacto != null
                                && primerApellidoContacto.trim().length() > 100)
                                || (segundoApellidoContacto != null
                                                && segundoApellidoContacto.trim().length() > 100)) {

                        throw new IllegalArgumentException(
                                        "Los apellidos admiten un máximo "
                                                        + "de 100 caracteres cada uno.");
                }

                /*
                 * VALIDAR DESCRIPCION LIBRE
                 */

                if (detalles == null
                                || detalles.isBlank()
                                || detalles.trim().length() > 500) {

                        throw new IllegalArgumentException(
                                        "Describa lo sucedido en un máximo "
                                                        + "de 500 caracteres.");
                }

                /*
                 * VALIDAR OTRAS SEÑAS
                 */

                if (senas == null
                                || senas.isBlank()
                                || senas.trim().length() > 200) {

                        throw new IllegalArgumentException(
                                        "Indique las otras señas en un "
                                                        + "máximo de 200 caracteres.");
                }

                /*
                 * VALIDAR TELEFONO
                 */

                if (telefono == null
                                || !telefono.trim().matches("\\d{8}")) {

                        throw new IllegalArgumentException(
                                        "Indique un teléfono de 8 dígitos.");
                }

                /*
                 * VALIDAR CORREO ELECTRONICO
                 */

                String correoLimpio = limpiarTexto(correo);

                if (correoLimpio != null
                                && (correoLimpio.length() > 150
                                                || !correoLimpio.matches(
                                                                "^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$"))) {

                        throw new IllegalArgumentException(
                                        "Indique un correo electrónico válido.");
                }

                /*
                 * VALIDAR TIPO DE INCIDENTE
                 */

                boolean tipoValido = incidentes.tipos()
                                .stream()
                                .anyMatch(t -> Objects.equals(
                                                t.getId(),
                                                tipo));

                if (!tipoValido) {

                        throw new IllegalArgumentException(
                                        "Seleccione un tipo de incidente válido.");
                }

                /*
                 * VALIDAR PROVINCIA
                 */

                boolean provinciaValida = datos.provincias()
                                .stream()
                                .anyMatch(p -> Objects.equals(
                                                p.getId(),
                                                provincia));

                /*
                 * VALIDAR CANTON
                 */

                boolean cantonValido = datos.cantones()
                                .stream()
                                .anyMatch(c -> Objects.equals(c.getId(), canton)
                                                && Objects.equals(
                                                                c.getIdPadre(),
                                                                provincia));

                /*
                 * VALIDAR DISTRITO
                 */

                boolean distritoValido = datos.distritos()
                                .stream()
                                .anyMatch(d -> Objects.equals(d.getId(), distrito)
                                                && Objects.equals(
                                                                d.getIdPadre(),
                                                                canton));

                if (!provinciaValida
                                || !cantonValido
                                || !distritoValido) {

                        throw new IllegalArgumentException(
                                        "La provincia, el cantón y el "
                                                        + "distrito no corresponden.");
                }
        }

        /*
         * VALIDAR DATOS DEL VEHICULO
         */

        private void validarDatosVehiculo(
                        Vehiculo formulario) {

                if (formulario == null) {

                        throw new IllegalArgumentException(
                                        "Debe ingresar los datos del vehículo.");
                }

                normalizarPlaca(
                                formulario.getPlaca());

                validarIdentificador(
                                formulario.getIdMarca(),
                                "marca");

                validarIdentificador(
                                formulario.getIdModelo(),
                                "modelo");

                validarIdentificador(
                                formulario.getIdAnio(),
                                "año");
        }

        /*
         * NORMALIZAR PLACA DEL VEHICULO
         *
         * DESCRIPCION:
         * ELIMINA ESPACIOS EXTERNOS Y CONVIERTE
         * LA PLACA A MAYUSCULAS.
         */

        private String normalizarPlaca(
                        String placa) {

                if (placa == null
                                || placa.isBlank()) {

                        throw new IllegalArgumentException(
                                        "Debe ingresar la placa del vehículo.");
                }

                String placaNormalizada = placa.trim()
                                .toUpperCase(Locale.ROOT);

                if (!placaNormalizada.matches(
                                "[A-Z0-9][A-Z0-9 -]*")) {

                        throw new IllegalArgumentException(
                                        "Ingrese una placa válida.");
                }

                return placaNormalizada;
        }

        /*
         * VALIDAR IDENTIFICADOR
         */

        private void validarIdentificador(
                        Long id,
                        String campo) {

                if (id == null || id <= 0) {

                        throw new IllegalArgumentException(
                                        "Debe indicar un valor válido para "
                                                        + campo + ".");
                }
        }

        /*
         * LIMPIAR TEXTO
         *
         * DESCRIPCION:
         * ELIMINA ESPACIOS EXTERNOS Y CONVIERTE
         * LOS TEXTOS VACIOS EN VALORES NULOS.
         */

        private String limpiarTexto(
                        String texto) {

                if (texto == null
                                || texto.isBlank()) {

                        return null;
                }

                return texto.trim();
        }
}