
package com.rescatevial.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.DetalleProforma;
import com.rescatevial.domain.Proforma;
import com.rescatevial.repository.ProformaRepository;

/*
 * MODULO DE PROFORMAS
 *
 * DESCRIPCION:
 * SERVICIO ENCARGADO DE GESTIONAR
 * LAS PROFORMAS, DETALLES,
 * AUTORIZACIONES Y GENERACION
 * POSTERIOR DE FACTURAS.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Service
public class ProformaService {

        // TASA GENERAL DEL IVA UTILIZADA EN LA FACTURACION DE ORACLE.
        private static final BigDecimal TASA_IVA = new BigDecimal("0.13");

        public record ImportesProforma(
                        BigDecimal subtotal,
                        BigDecimal iva,
                        BigDecimal total) {
        }

        /*
         * CALCULAR IMPORTES DE LA COTIZACION CON IVA.
         * TOTAL_ESTIMADO EN ORACLE CONSERVA EL SUBTOTAL SIN IVA.
         * SE UTILIZA EL MISMO REDONDEO DEL PROCEDIMIENTO DE FACTURACION.
         */
        public static ImportesProforma calcularImportes(BigDecimal subtotal) {

                if (subtotal == null || subtotal.signum() <= 0) {
                        throw new IllegalArgumentException(
                                        "El subtotal de la proforma debe ser mayor a cero.");
                }

                BigDecimal iva = subtotal.multiply(TASA_IVA)
                                .setScale(4, RoundingMode.HALF_UP);

                BigDecimal total = subtotal.add(iva)
                                .setScale(2, RoundingMode.HALF_UP);

                // AJUSTAR EL IVA PARA QUE SUBTOTAL MAS IVA SEA EXACTO.
                iva = total.subtract(subtotal);

                return new ImportesProforma(subtotal, iva, total);
        }

        @Transactional(readOnly = true)
        public ImportesProforma consultarImportesCliente(
                        Long idProforma, Long idUsuario) {

                Proforma proforma = buscarProformaCliente(idProforma, idUsuario);
                validarProformaParaFacturar(proforma);
                return calcularImportes(proforma.getTotalEstimado());
        }

        private final ProformaRepository proformaRepository;

        public ProformaService(
                        ProformaRepository proformaRepository) {

                this.proformaRepository = proformaRepository;
        }

        /*
         * LISTAR TODAS LAS PROFORMAS
         */
        @Transactional(readOnly = true)
        public List<Proforma> listar() {

                return proformaRepository.listar();
        }

        /*
         * CONSULTAR PROFORMA POR ID
         */
        @Transactional(readOnly = true)
        public Proforma buscarPorId(Long idProforma) {

                validarId(idProforma, "proforma");

                return proformaRepository.buscarPorId(idProforma)
                                .orElseThrow(() -> new IllegalArgumentException(
                                                "La proforma indicada no existe."));
        }

        /*
         * CONSULTAR PROFORMAS POR INCIDENTE
         */
        @Transactional(readOnly = true)
        public List<Proforma> listarPorIncidente(
                        Long idIncidente) {

                validarId(idIncidente, "incidente");

                return proformaRepository.listarPorIncidente(
                                idIncidente);
        }

        /*
         * CONSULTAR PROFORMAS POR USUARIO
         */
        @Transactional(readOnly = true)
        public List<Proforma> listarPorUsuario(
                        Long idUsuario) {

                validarId(idUsuario, "usuario");

                return proformaRepository.listarPorUsuario(
                                idUsuario);
        }

        /*
         * CONSULTAR DETALLES DE PROFORMA
         */
        @Transactional(readOnly = true)
        public List<DetalleProforma> listarDetalles(
                        Long idProforma) {

                validarId(idProforma, "proforma");

                return proformaRepository.listarDetalles(
                                idProforma);
        }

        /*
         * CREAR PROFORMA
         *
         * DESCRIPCION:
         * REGISTRA LA PROFORMA Y SUS
         * DETALLES DENTRO DE UNA
         * MISMA TRANSACCION.
         *
         * RECUPERA EL IDENTIFICADOR GENERADO
         * POR ORACLE MEDIANTE EL REPOSITORIO.
         */
        @Transactional(rollbackFor = Exception.class)
        public Proforma crearProforma(
                        Long idIncidente,
                        Long numeroVersion,
                        List<DetalleProforma> detalles) {

                // VALIDAR IDENTIFICADORES
                validarId(idIncidente, "incidente");

                validarId(numeroVersion, "version");

                // VALIDAR EXISTENCIA DE DETALLES
                if (detalles == null || detalles.isEmpty()) {

                        throw new IllegalArgumentException(
                                        "La proforma debe contener al menos un detalle.");
                }

                // VALIDAR DETALLES ANTES DE REGISTRAR
                for (DetalleProforma detalle : detalles) {

                        validarDetalle(detalle);
                }

                // CALCULAR SUBTOTAL SIN IVA DE LA PROFORMA
                BigDecimal total = calcularTotal(detalles);

                if (total.compareTo(BigDecimal.ZERO) <= 0) {

                        throw new IllegalArgumentException(
                                        "El total de la proforma debe ser mayor a cero.");
                }

                // VALIDAR IMPORTE TOTAL
                validarImporte(
                                total,
                                "total de la proforma");

                // VERIFICAR QUE NO EXISTA LA MISMA VERSION
                boolean existeVersion = proformaRepository.listarPorIncidente(idIncidente)
                                .stream()
                                .anyMatch(p -> Objects.equals(
                                                p.getNumeroVersion(),
                                                numeroVersion));

                if (existeVersion) {

                        throw new IllegalStateException(
                                        "Ya existe una proforma con esa version.");
                }

                /*
                 * CREAR OBJETO PROFORMA
                 */
                Proforma proforma = new Proforma();

                proforma.setIdIncidente(idIncidente);

                proforma.setNumeroVersion(numeroVersion);

                // ORACLE AGREGA EL IVA AL GENERAR LA FACTURA.
                proforma.setTotalEstimado(total);

                proforma.setIdEstado(
                                Proforma.COTIZACION_PENDIENTE);

                /*
                 * INSERTAR PROFORMA EN ORACLE
                 *
                 * EL REPOSITORIO RECUPERA EL ID
                 * GENERADO EN LA MISMA SESION.
                 */
                Long idProforma = proformaRepository.insertar(proforma);

                // VALIDAR IDENTIFICADOR GENERADO
                validarId(
                                idProforma,
                                "proforma generada");

                // ASIGNAR IDENTIFICADOR
                proforma.setIdProforma(idProforma);

                /*
                 * REGISTRAR DETALLES DE LA PROFORMA
                 */
                for (DetalleProforma detalle : detalles) {

                        // ASIGNAR PROFORMA GENERADA
                        detalle.setIdProforma(idProforma);

                        // ASIGNAR ESTADO ACTIVO
                        detalle.setIdEstado(
                                        DetalleProforma.ACTIVO);

                        // REGISTRAR DETALLE EN ORACLE
                        proformaRepository.insertarDetalle(detalle);
                }

                /*
                 * ACTUALIZAR TOTAL DE LA PROFORMA
                 * MEDIANTE PROCEDIMIENTO ALMACENADO.
                 */
                proformaRepository.actualizarTotal(idProforma);

                // CONSULTAR PROFORMA REGISTRADA
                Proforma registrada = buscarPorId(idProforma);

                // VERIFICAR ESTADO PENDIENTE
                if (!registrada.isPendiente()) {

                        throw new IllegalStateException(
                                        "La proforma no se encuentra pendiente.");
                }

                // VERIFICAR INCIDENTE ASOCIADO
                if (!Objects.equals(
                                registrada.getIdIncidente(),
                                idIncidente)) {

                        throw new IllegalStateException(
                                        "La proforma no corresponde al incidente indicado.");
                }

                // VERIFICAR VERSION REGISTRADA
                if (!Objects.equals(
                                registrada.getNumeroVersion(),
                                numeroVersion)) {

                        throw new IllegalStateException(
                                        "La version registrada no es correcta.");
                }

                // VERIFICAR CANTIDAD DE DETALLES
                if (registrada.getDetalles() == null
                                || registrada.getDetalles().size() != detalles.size()) {

                        throw new IllegalStateException(
                                        "No se registraron todos los detalles.");
                }

                // VERIFICAR TOTAL REGISTRADO
                if (registrada.getTotalEstimado() == null
                                || registrada.getTotalEstimado()
                                                .compareTo(total) != 0) {

                        throw new IllegalStateException(
                                        "El total registrado no coincide "
                                                        + "con el total calculado.");
                }

                // VALIDAR DETALLES REGISTRADOS
                validarProformaParaFacturar(registrada);

                // RETORNAR PROFORMA COMPLETA
                return registrada;
        }

        /*
         * AGREGAR DETALLE A UNA PROFORMA
         *
         * DESCRIPCION:
         * SOLO PERMITE AGREGAR DETALLES
         * A PROFORMAS PENDIENTES.
         */
        @Transactional(rollbackFor = Exception.class)
        public Proforma agregarDetalle(
                        Long idProforma,
                        DetalleProforma detalle) {

                // VALIDAR IDENTIFICADOR
                validarId(idProforma, "proforma");

                // VALIDAR DETALLE
                validarDetalle(detalle);

                // CONSULTAR PROFORMA
                Proforma proforma = buscarPorId(idProforma);

                // VALIDAR ESTADO
                if (!proforma.isPendiente()) {

                        throw new IllegalStateException(
                                        "Solo se pueden modificar proformas pendientes.");
                }

                // CALCULAR TOTAL ACTUAL
                BigDecimal totalActual = proforma.getDetalles()
                                .stream()
                                .filter(detalleProforma -> detalleProforma.isActivo())
                                .map(detalleProforma -> detalleProforma.getSubtotal())
                                .reduce(
                                                BigDecimal.ZERO,
                                                (acumulado, valor) -> acumulado.add(valor));

                // CALCULAR NUEVO TOTAL
                BigDecimal nuevoTotal = totalActual.add(detalle.getSubtotal());

                validarImporte(
                                nuevoTotal,
                                "total de la proforma");

                // ASIGNAR PROFORMA
                detalle.setIdProforma(idProforma);

                // ASIGNAR ESTADO ACTIVO
                detalle.setIdEstado(
                                DetalleProforma.ACTIVO);

                // REGISTRAR DETALLE
                proformaRepository.insertarDetalle(detalle);

                // ACTUALIZAR TOTAL DESDE ORACLE
                proformaRepository.actualizarTotal(idProforma);

                // CONSULTAR PROFORMA ACTUALIZADA
                Proforma actualizada = buscarPorId(idProforma);

                // VERIFICAR ESTADO
                if (!actualizada.isPendiente()) {

                        throw new IllegalStateException(
                                        "La proforma ya no se encuentra pendiente.");
                }

                // VERIFICAR NUEVO TOTAL
                if (actualizada.getTotalEstimado() == null
                                || actualizada.getTotalEstimado()
                                                .compareTo(nuevoTotal) != 0) {

                        throw new IllegalStateException(
                                        "El total actualizado no coincide "
                                                        + "con los detalles registrados.");
                }

                // RETORNAR PROFORMA ACTUALIZADA
                return actualizada;
        }

        /*
         * CONSULTAR PROFORMA DEL CLIENTE
         *
         * DESCRIPCION:
         * VERIFICA QUE LA PROFORMA
         * PERTENEZCA AL USUARIO INDICADO.
         *
         * EL ID DEL USUARIO DEBE PROVENIR
         * DE LA SESION AUTENTICADA.
         */
        @Transactional(readOnly = true)
        public Proforma buscarProformaCliente(
                        Long idProforma,
                        Long idUsuario) {

                validarId(idProforma, "proforma");

                validarId(idUsuario, "usuario");

                validarPropietario(
                                idProforma,
                                idUsuario);

                return buscarPorId(idProforma);
        }

        /*
         * AUTORIZAR PROFORMA
         *
         * DESCRIPCION:
         * REGISTRA LA DECISION DEL CLIENTE.
         *
         * LA APROBACION AUTORIZA LA REPARACION.
         * NO GENERA FACTURA NI REGISTRA PAGOS.
         *
         * SI OCURRE UN ERROR, SE REVIERTE
         * LA TRANSACCION.
         */
        @Transactional(rollbackFor = Exception.class)
        public Proforma autorizarProforma(
                        Long idProforma,
                        Long idUsuario,
                        String decision,
                        String observaciones) {

                // VALIDAR IDENTIFICADORES
                validarId(idProforma, "proforma");

                validarId(idUsuario, "usuario");

                // VALIDAR PROPIETARIO
                validarPropietario(
                                idProforma,
                                idUsuario);

                // VALIDAR DECISION DEL CLIENTE
                String decisionValida = validarDecision(decision);

                // CONSULTAR PROFORMA ACTUAL
                Proforma proforma = buscarPorId(idProforma);

                // VERIFICAR ESTADO PENDIENTE
                if (!proforma.isPendiente()) {

                        throw new IllegalStateException(
                                        "La proforma ya fue procesada "
                                                        + "o no se encuentra pendiente.");
                }

                // VALIDAR DETALLES ANTES DE APROBAR
                if ("APROBADA".equals(decisionValida)) {

                        validarProformaParaFacturar(proforma);
                }

                /*
                 * REGISTRAR AUTORIZACION
                 * MEDIANTE PROCEDIMIENTO ALMACENADO.
                 */
                proformaRepository.registrarAutorizacion(
                                idProforma,
                                idUsuario,
                                decisionValida,
                                observaciones == null
                                                ? null
                                                : observaciones.trim());

                /*
                 * CONFIRMAR APROBACION SIN FACTURAR.
                 */
                if ("APROBADA".equals(decisionValida)) {

                        // CONSULTAR PROFORMA APROBADA
                        Proforma aprobada = buscarPorId(idProforma);

                        // VERIFICAR APROBACION
                        if (!aprobada.isAprobada()) {

                                throw new IllegalStateException(
                                                "Oracle no confirmo la aprobacion "
                                                                + "de la proforma.");
                        }

                        // VALIDAR PROFORMA APROBADA
                        validarProformaParaFacturar(aprobada);

                        return aprobada;
                }

                /*
                 * SI EL CLIENTE RECHAZA LA PROFORMA
                 * NO SE GENERA NINGUNA FACTURA.
                 */
                Proforma rechazada = buscarPorId(idProforma);

                // VERIFICAR ESTADO DE RECHAZO
                if (!"COTIZACION RECHAZADA".equals(
                                normalizarEstado(rechazada.getEstado()))) {

                        throw new IllegalStateException(
                                        "Oracle no confirmo el rechazo "
                                                        + "de la proforma.");
                }

                return rechazada;
        }

        /*
         * GENERAR FACTURA DESDE PROFORMA
         *
         * DESCRIPCION:
         * PERMITE PROCESAR UNA PROFORMA
         * QUE YA FUE APROBADA.
         *
         * ESTA OPERACION DEBE RESERVARSE
         * A PERSONAL AUTORIZADO.
         */
        @Transactional(rollbackFor = Exception.class)
        public Proforma generarFactura(
                        Long idProforma) {

                // VALIDAR IDENTIFICADOR
                validarId(idProforma, "proforma");

                // CONSULTAR PROFORMA
                Proforma proforma = buscarPorId(idProforma);

                // VALIDAR FACTURACION EXISTENTE
                if (proforma.isFacturada()) {

                        throw new IllegalStateException(
                                        "La proforma ya fue facturada.");
                }

                // VALIDAR ESTADO APROBADO
                if (!proforma.isAprobada()) {

                        throw new IllegalStateException(
                                        "La proforma debe estar aprobada.");
                }

                // VALIDAR TOTAL Y DETALLES
                validarProformaParaFacturar(proforma);

                // EJECUTAR PROCEDIMIENTO DE FACTURACION
                proformaRepository.generarFactura(
                                idProforma);

                // CONSULTAR PROFORMA FACTURADA
                Proforma facturada = buscarPorId(idProforma);

                // VERIFICAR FACTURACION
                if (!facturada.isFacturada()) {

                        throw new IllegalStateException(
                                        "No se pudo confirmar la facturacion.");
                }

                return facturada;
        }

        /*
         * VALIDAR PROPIETARIO DE PROFORMA
         *
         * DESCRIPCION:
         * VERIFICA QUE LA PROFORMA
         * ESTE ASOCIADA AL USUARIO.
         */
        private void validarPropietario(
                        Long idProforma,
                        Long idUsuario) {

                boolean perteneceAlUsuario = proformaRepository.listarPorUsuario(idUsuario)
                                .stream()
                                .anyMatch(proforma -> Objects.equals(
                                                proforma.getIdProforma(),
                                                idProforma));

                if (!perteneceAlUsuario) {

                        throw new AccessDeniedException(
                                        "No tiene permiso para acceder a esta proforma.");
                }
        }

        /*
         * VALIDAR PROFORMA ANTES DE FACTURAR
         *
         * DESCRIPCION:
         * VERIFICA LOS DETALLES ACTIVOS
         * Y EL TOTAL DE LA PROFORMA.
         */
        private void validarProformaParaFacturar(
                        Proforma proforma) {

                // VALIDAR TOTAL ESTIMADO
                if (proforma.getTotalEstimado() == null
                                || proforma.getTotalEstimado()
                                                .compareTo(BigDecimal.ZERO) <= 0) {

                        throw new IllegalStateException(
                                        "La proforma no tiene un total valido.");
                }

                // VALIDAR EXISTENCIA DE DETALLES
                if (proforma.getDetalles() == null
                                || proforma.getDetalles().isEmpty()) {

                        throw new IllegalStateException(
                                        "La proforma no contiene detalles.");
                }

                // OBTENER DETALLES ACTIVOS
                List<DetalleProforma> detallesActivos = proforma.getDetalles()
                                .stream()
                                .filter(detalleProforma -> detalleProforma.isActivo())
                                .toList();

                // VALIDAR DETALLES ACTIVOS
                if (detallesActivos.isEmpty()) {

                        throw new IllegalStateException(
                                        "La proforma no contiene detalles activos.");
                }

                // VALIDAR CADA DETALLE ACTIVO
                for (DetalleProforma detalle : detallesActivos) {

                        validarDetalle(detalle);
                }

                // CALCULAR TOTAL DE LOS DETALLES
                BigDecimal totalCalculado = calcularTotal(detallesActivos);

                // VALIDAR IMPORTE
                validarImporte(
                                totalCalculado,
                                "total calculado");

                // COMPARAR TOTAL CALCULADO Y REGISTRADO
                if (totalCalculado.compareTo(
                                proforma.getTotalEstimado()) != 0) {

                        throw new IllegalStateException(
                                        "El total de la proforma no coincide "
                                                        + "con sus detalles activos.");
                }
        }

        /*
         * VALIDAR DETALLE DE PROFORMA
         *
         * DESCRIPCION:
         * VERIFICA EL TIPO DE DETALLE,
         * DESCRIPCION, CANTIDAD,
         * PRECIO Y ESTADO.
         */
        private void validarDetalle(
                        DetalleProforma detalle) {

                // VALIDAR EXISTENCIA DEL DETALLE
                if (detalle == null) {

                        throw new IllegalArgumentException(
                                        "El detalle de la proforma es obligatorio.");
                }

                // VALIDAR SERVICIO O REPUESTO
                if (!detalle.isTipoValido()) {

                        throw new IllegalArgumentException(
                                        "El detalle debe corresponder a "
                                                        + "un servicio o a un repuesto.");
                }

                // VALIDAR CONCEPTO DEL SERVICIO
                if (detalle.isServicio()) {

                        validarId(
                                        detalle.getIdConcepto(),
                                        "concepto");
                }

                // VALIDAR REPUESTO
                if (detalle.isRepuesto()) {

                        validarId(
                                        detalle.getIdRepuesto(),
                                        "repuesto");
                }

                // VALIDAR DESCRIPCION
                if (detalle.getDescripcion() == null
                                || detalle.getDescripcion().isBlank()) {

                        throw new IllegalArgumentException(
                                        "La descripcion del detalle es obligatoria.");
                }

                // VALIDAR CANTIDAD Y PRECIO
                if (!detalle.isImporteValido()) {

                        throw new IllegalArgumentException(
                                        "La cantidad debe ser mayor a cero "
                                                        + "y el precio no puede ser negativo.");
                }

                // VALIDAR PRECIO UNITARIO
                validarImporte(
                                detalle.getPrecioUnitario(),
                                "precio unitario");

                // VALIDAR SUBTOTAL
                validarImporte(
                                detalle.getSubtotal(),
                                "subtotal del detalle");

                // VALIDAR ESTADO ACTIVO
                if (!DetalleProforma.ACTIVO.equals(
                                detalle.getIdEstado())) {

                        throw new IllegalArgumentException(
                                        "El detalle debe tener estado activo.");
                }
        }

        /*
         * CALCULAR TOTAL DE LOS DETALLES
         *
         * DESCRIPCION:
         * SUMA LOS SUBTOTALES DE TODOS
         * LOS DETALLES ACTIVOS.
         */
        private BigDecimal calcularTotal(
                        List<DetalleProforma> detalles) {

                return detalles.stream()
                                .filter(detalleProforma -> detalleProforma.isActivo())
                                .map(detalleProforma -> detalleProforma.getSubtotal())
                                .reduce(
                                                BigDecimal.ZERO,
                                                (acumulado, valor) -> acumulado.add(valor));
        }

        /*
         * VALIDAR DECISION DEL CLIENTE
         *
         * DECISIONES PERMITIDAS:
         * APROBADA
         * RECHAZADA
         */
        private String validarDecision(
                        String decision) {

                if (decision == null || decision.isBlank()) {

                        throw new IllegalArgumentException(
                                        "Debe indicar una decision.");
                }

                String valor = decision.trim()
                                .toUpperCase(Locale.ROOT);

                if (!"APROBADA".equals(valor)
                                && !"RECHAZADA".equals(valor)) {

                        throw new IllegalArgumentException(
                                        "La decision debe ser "
                                                        + "APROBADA o RECHAZADA.");
                }

                return valor;
        }

        /*
         * NORMALIZAR NOMBRE DEL ESTADO
         *
         * DESCRIPCION:
         * ELIMINA TILDES Y ESPACIOS
         * PARA COMPARAR ESTADOS DE ORACLE.
         */
        private String normalizarEstado(
                        String estado) {

                if (estado == null) {

                        return "";
                }

                return java.text.Normalizer.normalize(
                                estado.trim(),
                                java.text.Normalizer.Form.NFD)
                                .replaceAll("\\p{M}", "")
                                .toUpperCase(Locale.ROOT);
        }

        /*
         * VALIDAR IDENTIFICADORES
         */
        private void validarId(
                        Long id,
                        String nombreCampo) {

                if (id == null || id <= 0) {

                        throw new IllegalArgumentException(
                                        "Debe indicar un identificador valido de "
                                                        + nombreCampo + ".");
                }
        }

        /*
         * VALIDAR IMPORTES MONETARIOS
         *
         * DESCRIPCION:
         * CONTROLA LA PRECISION DE LOS
         * IMPORTES PARA LA FACTURACION.
         */
        private void validarImporte(
                        BigDecimal importe,
                        String nombreCampo) {

                // VALIDAR EXISTENCIA DEL IMPORTE
                if (importe == null) {

                        throw new IllegalArgumentException(
                                        "El " + nombreCampo + " es obligatorio.");
                }

                // VALIDAR IMPORTE NEGATIVO
                if (importe.compareTo(BigDecimal.ZERO) < 0) {

                        throw new IllegalArgumentException(
                                        "El " + nombreCampo
                                                        + " no puede ser negativo.");
                }

                // VALIDAR CANTIDAD DE DECIMALES
                if (importe.stripTrailingZeros().scale() > 4) {

                        throw new IllegalArgumentException(
                                        "El " + nombreCampo
                                                        + " no puede tener mas de cuatro decimales.");
                }

                // VALIDAR MONTO MAXIMO
                if (importe.compareTo(
                                new BigDecimal("999999.9999")) > 0) {

                        throw new IllegalArgumentException(
                                        "El " + nombreCampo
                                                        + " supera el monto maximo permitido.");
                }
        }
}
