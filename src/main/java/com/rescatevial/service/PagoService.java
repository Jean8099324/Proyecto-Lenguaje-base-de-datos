package com.rescatevial.service;

import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.MetodoPago;
import com.rescatevial.domain.Pago;
import com.rescatevial.repository.PagoRepository;
import com.rescatevial.repository.PagoRepository.DatosFactura;

/*
 * MODULO DE PAGOS
 *
 * DESCRIPCION:
 * SERVICIO ENCARGADO DE GESTIONAR
 * LOS PAGOS PARCIALES Y COMPLETOS
 * DE LAS FACTURAS GENERADAS POR
 * LOS INCIDENTES.
 *
 * EL ACCESO A ORACLE SE REALIZA
 * EXCLUSIVAMENTE MEDIANTE EL
 * REPOSITORIO DE PAGOS Y LOS
 * PROCEDIMIENTOS ALMACENADOS.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Service
public class PagoService {

        // ESTADOS DE FACTURACION
        private static final Long FACTURA_PENDIENTE = 82L;
        private static final Long FACTURA_PAGADA = 83L;
        private static final Long FACTURA_ANULADA = 84L;

        // ZONA HORARIA DE COSTA RICA
        private static final ZoneId ZONA_HORARIA = ZoneId.of("America/Costa_Rica");

        private static final DateTimeFormatter FORMATO_HORA = DateTimeFormatter.ofPattern("HH:mm:ss");

        private final PagoRepository pagoRepository;

        public PagoService(PagoRepository pagoRepository) {

                this.pagoRepository = pagoRepository;
        }

        /*
         * LISTAR TODOS LOS PAGOS
         */
        @Transactional(readOnly = true)
        public List<Pago> listar() {

                return pagoRepository.listar();
        }

        /*
         * CONSULTAR PAGO POR IDENTIFICADOR
         */
        @Transactional(readOnly = true)
        public Pago buscarPorId(
                        Long idFactura,
                        Long idPago) {

                validarId(idFactura, "factura");

                validarId(idPago, "pago");

                return pagoRepository.buscarPorId(
                                idFactura,
                                idPago)

                                .orElseThrow(() -> new IllegalArgumentException(
                                                "El pago indicado no existe."));
        }

        /*
         * CONSULTAR PAGOS DE UNA FACTURA
         */
        @Transactional(readOnly = true)
        public List<Pago> listarPorFactura(
                        Long idFactura) {

                validarId(idFactura, "factura");

                return pagoRepository.listarPorFactura(
                                idFactura);
        }

        /*
         * CONSULTAR PAGOS ACTIVOS
         */
        @Transactional(readOnly = true)
        public List<Pago> listarActivosPorFactura(
                        Long idFactura) {

                validarId(idFactura, "factura");

                return pagoRepository.listarActivosPorFactura(
                                idFactura);
        }

        /*
         * CONSULTAR METODOS DE PAGO
         */
        @Transactional(readOnly = true)
        public List<MetodoPago> listarMetodosPago() {

                return pagoRepository.listarMetodosPago();
        }

        /*
         * CONSULTAR METODOS DE PAGO ACTIVOS
         */
        @Transactional(readOnly = true)
        public List<MetodoPago> listarMetodosActivos() {

                return pagoRepository.listarMetodosActivos();
        }

        /*
         * CONSULTAR TOTAL PAGADO
         */
        @Transactional(readOnly = true)
        public BigDecimal obtenerTotalPagado(
                        Long idFactura) {

                validarId(idFactura, "factura");

                return pagoRepository.obtenerTotalPagado(
                                idFactura);
        }

        /*
         * CONSULTAR TOTAL DE LA FACTURA
         */
        @Transactional(readOnly = true)
        public BigDecimal obtenerTotalFactura(
                        Long idFactura) {

                validarId(idFactura, "factura");

                return consultarFactura(
                                idFactura,
                                false).total();
        }

        /*
         * CALCULAR SALDO PENDIENTE
         *
         * DESCRIPCION:
         * RESTA EL TOTAL PAGADO
         * AL TOTAL DE LA FACTURA.
         */
        @Transactional(readOnly = true)
        public BigDecimal obtenerSaldoPendiente(
                        Long idFactura) {

                validarId(idFactura, "factura");

                DatosFactura factura = consultarFactura(
                                idFactura,
                                false);

                // FACTURA ANULADA NO TIENE SALDO EXIGIBLE
                if (FACTURA_ANULADA.equals(
                                factura.idEstado())) {

                        return BigDecimal.ZERO;
                }

                BigDecimal totalPagado = pagoRepository.obtenerTotalPagado(
                                idFactura);

                return factura.total()
                                .subtract(totalPagado);
        }

        /*
         * REGISTRAR PAGO
         *
         * DESCRIPCION:
         * REGISTRA UN PAGO PARCIAL
         * O COMPLETO DE UNA FACTURA.
         *
         * ORACLE CONTROLA EL SALDO
         * Y ACTUALIZA EL ESTADO.
         *
         * SOLO DEBE INVOCARSE DESPUES
         * DE VERIFICAR LA RECEPCION
         * EFECTIVA DEL DINERO.
         */
        @Transactional(rollbackFor = Exception.class)
        public BigDecimal registrarPago(
                        Long idFactura,
                        BigDecimal montoAportado,
                        Long idMetodoPago) {

                // VALIDAR IDENTIFICADORES
                validarId(idFactura, "factura");

                validarId(idMetodoPago, "metodo de pago");

                // VALIDAR MONTO
                validarMonto(montoAportado);

                /*
                 * BLOQUEAR FACTURA PARA EVITAR
                 * REGISTROS SIMULTANEOS DE PAGOS.
                 */
                DatosFactura factura = consultarFactura(
                                idFactura,
                                true);

                // VALIDAR ESTADO DE FACTURA
                validarFacturaPendiente(factura);

                // VALIDAR METODO DE PAGO
                validarMetodoPago(idMetodoPago);

                // CONSULTAR TOTAL PAGADO
                BigDecimal totalPagado = pagoRepository.obtenerTotalPagado(
                                idFactura);

                // CALCULAR SALDO ACTUAL
                BigDecimal saldoPendiente = factura.total()
                                .subtract(totalPagado);

                // VALIDAR SALDO
                if (saldoPendiente.signum() <= 0) {

                        throw new IllegalStateException(
                                        "La factura no tiene saldo pendiente.");
                }

                // EVITAR PAGOS SUPERIORES AL SALDO
                if (montoAportado.compareTo(
                                saldoPendiente) > 0) {

                        throw new IllegalArgumentException(
                                        "El monto aportado supera "
                                                        + "el saldo pendiente.");
                }

                /*
                 * OBTENER FECHA Y HORA
                 * DE COSTA RICA.
                 */
                ZonedDateTime ahora = ZonedDateTime.now(ZONA_HORARIA);

                // CREAR OBJETO PAGO
                Pago pago = new Pago();

                pago.setIdFactura(idFactura);

                pago.setFechaPago(
                                ahora.toLocalDate());

                pago.setHoraPago(
                                ahora.format(FORMATO_HORA));

                pago.setMontoAportado(
                                montoAportado);

                pago.setIdMetodoPago(
                                idMetodoPago);

                pago.setIdEstado(
                                Pago.ACTIVO);

                /*
                 * REGISTRAR PAGO MEDIANTE
                 * PROCEDIMIENTO ALMACENADO.
                 */
                pagoRepository.insertar(pago);

                // CALCULAR TOTAL ESPERADO
                BigDecimal totalEsperado = totalPagado.add(montoAportado);

                // VERIFICAR REGISTRO EN ORACLE
                return verificarResultado(
                                idFactura,
                                totalEsperado);
        }

        /*
         * REGISTRAR PAGO COMPLETO
         *
         * DESCRIPCION:
         * REGISTRA EL MONTO EXACTO
         * DEL SALDO PENDIENTE.
         *
         * SOLO PARA PAGOS CONFIRMADOS.
         */
        @Transactional(rollbackFor = Exception.class)
        public BigDecimal registrarPagoCompleto(
                        Long idFactura,
                        Long idMetodoPago) {

                validarId(idFactura, "factura");

                validarId(idMetodoPago, "metodo de pago");

                // BLOQUEAR FACTURA
                DatosFactura factura = consultarFactura(
                                idFactura,
                                true);

                validarFacturaPendiente(factura);

                // CONSULTAR TOTAL PAGADO
                BigDecimal totalPagado = pagoRepository.obtenerTotalPagado(
                                idFactura);

                // CALCULAR SALDO PENDIENTE
                BigDecimal saldoPendiente = factura.total()
                                .subtract(totalPagado);

                if (saldoPendiente.signum() <= 0) {

                        throw new IllegalStateException(
                                        "La factura no tiene saldo pendiente.");
                }

                return registrarPago(
                                idFactura,
                                saldoPendiente,
                                idMetodoPago);
        }

        /*
         * MODIFICAR PAGO
         *
         * DESCRIPCION:
         * PERMITE CORREGIR EL MONTO
         * Y METODO DE UN PAGO ACTIVO.
         *
         * OPERACION RESERVADA A PERSONAL
         * DEBIDAMENTE AUTORIZADO.
         */
        @Transactional(rollbackFor = Exception.class)
        public BigDecimal modificarPago(
                        Long idFactura,
                        Long idPago,
                        BigDecimal nuevoMonto,
                        Long idMetodoPago) {

                validarId(idFactura, "factura");

                validarId(idPago, "pago");

                validarId(idMetodoPago, "metodo de pago");

                validarMonto(nuevoMonto);

                // BLOQUEAR FACTURA
                DatosFactura factura = consultarFactura(
                                idFactura,
                                true);

                validarFacturaParaCorreccion(factura);

                // CONSULTAR PAGO EXISTENTE
                Pago pago = buscarPorId(
                                idFactura,
                                idPago);

                // VALIDAR ESTADO DEL PAGO
                if (!pago.isActivo()) {

                        throw new IllegalStateException(
                                        "Solo se pueden modificar pagos activos.");
                }

                validarMetodoPago(idMetodoPago);

                // CONSULTAR TOTAL PAGADO
                BigDecimal totalPagado = pagoRepository.obtenerTotalPagado(
                                idFactura);

                // EXCLUIR MONTO ANTERIOR
                BigDecimal otrosPagos = totalPagado.subtract(
                                pago.getMontoAportado());

                // CALCULAR NUEVO TOTAL
                BigDecimal nuevoTotal = otrosPagos.add(nuevoMonto);

                // VALIDAR MONTO MAXIMO
                if (nuevoTotal.compareTo(
                                factura.total()) > 0) {

                        throw new IllegalArgumentException(
                                        "El nuevo monto supera "
                                                        + "el total de la factura.");
                }

                // ACTUALIZAR INFORMACION
                pago.setMontoAportado(nuevoMonto);

                pago.setIdMetodoPago(idMetodoPago);

                pago.setIdEstado(Pago.ACTIVO);

                /*
                 * SE CONSERVA LA FECHA Y HORA
                 * ORIGINAL DEL PAGO.
                 */
                pagoRepository.modificar(pago);

                // VERIFICAR PAGO MODIFICADO
                Pago actualizado = buscarPorId(
                                idFactura,
                                idPago);

                if (!actualizado.isActivo()

                                || actualizado.getMontoAportado()
                                                .compareTo(nuevoMonto) != 0

                                || !idMetodoPago.equals(
                                                actualizado.getIdMetodoPago())) {

                        throw new IllegalStateException(
                                        "Oracle no confirmo "
                                                        + "la modificacion del pago.");
                }

                return verificarResultado(
                                idFactura,
                                nuevoTotal);
        }

        /*
         * ANULAR PAGO
         *
         * DESCRIPCION:
         * REALIZA UNA ANULACION LOGICA
         * Y RECALCULA EL SALDO PENDIENTE.
         *
         * OPERACION RESERVADA A PERSONAL
         * DEBIDAMENTE AUTORIZADO.
         */
        @Transactional(rollbackFor = Exception.class)
        public BigDecimal anularPago(
                        Long idFactura,
                        Long idPago) {

                validarId(idFactura, "factura");

                validarId(idPago, "pago");

                // BLOQUEAR FACTURA
                DatosFactura factura = consultarFactura(
                                idFactura,
                                true);

                validarFacturaParaCorreccion(factura);

                // CONSULTAR PAGO
                Pago pago = buscarPorId(
                                idFactura,
                                idPago);

                // VALIDAR ESTADO
                if (!pago.isActivo()) {

                        throw new IllegalStateException(
                                        "El pago ya se encuentra inactivo.");
                }

                // CALCULAR TOTAL ESPERADO
                BigDecimal totalEsperado = pagoRepository.obtenerTotalPagado(
                                idFactura)

                                .subtract(
                                                pago.getMontoAportado());

                // ANULAR PAGO MEDIANTE ORACLE
                pagoRepository.anular(
                                idFactura,
                                idPago);

                // CONSULTAR PAGO ANULADO
                Pago anulado = buscarPorId(
                                idFactura,
                                idPago);

                if (!anulado.isInactivo()) {

                        throw new IllegalStateException(
                                        "Oracle no confirmo "
                                                        + "la anulacion del pago.");
                }

                return verificarResultado(
                                idFactura,
                                totalEsperado);
        }

        /*
         * CONSULTAR INFORMACION DE FACTURA
         *
         * DESCRIPCION:
         * OBTIENE EL TOTAL Y ESTADO
         * ACTUAL DE LA FACTURA MEDIANTE
         * EL REPOSITORIO DE PAGOS.
         *
         * SI LA OPERACION REQUIERE BLOQUEO,
         * SE EJECUTA EL PROCEDIMIENTO
         * FIDE_BLOQUEAR_FACTURA_SP.
         *
         * SI SOLO REQUIERE CONSULTA,
         * SE EJECUTA EL PROCEDIMIENTO
         * FIDE_OBTENER_FACTURA_POR_ID_SP.
         *
         * NO SE EJECUTAN CONSULTAS SQL
         * DIRECTAMENTE DESDE EL SERVICIO.
         */
        private DatosFactura consultarFactura(
                        Long idFactura,
                        boolean bloquear) {

                validarId(idFactura, "factura");

                // CONSULTAR FACTURA CON BLOQUEO
                if (bloquear) {

                        return pagoRepository.bloquearFactura(
                                        idFactura);
                }

                // CONSULTAR FACTURA SIN BLOQUEO
                return pagoRepository.consultarFactura(
                                idFactura);
        }

        /*
         * VALIDAR FACTURA PENDIENTE
         */
        private void validarFacturaPendiente(
                        DatosFactura factura) {

                if (FACTURA_ANULADA.equals(
                                factura.idEstado())) {

                        throw new IllegalStateException(
                                        "No se puede pagar una factura anulada.");
                }

                if (FACTURA_PAGADA.equals(
                                factura.idEstado())) {

                        throw new IllegalStateException(
                                        "La factura ya se encuentra pagada.");
                }

                if (!FACTURA_PENDIENTE.equals(
                                factura.idEstado())) {

                        throw new IllegalStateException(
                                        "La factura no se encuentra pendiente.");
                }

                validarTotalFactura(factura);
        }

        /*
         * VALIDAR FACTURA PARA CORRECCIONES
         *
         * DESCRIPCION:
         * PERMITE CORREGIR PAGOS DE
         * FACTURAS PENDIENTES O PAGADAS.
         */
        private void validarFacturaParaCorreccion(
                        DatosFactura factura) {

                if (!FACTURA_PENDIENTE.equals(
                                factura.idEstado())

                                && !FACTURA_PAGADA.equals(
                                                factura.idEstado())) {

                        throw new IllegalStateException(
                                        "La factura no permite "
                                                        + "correcciones de pagos.");
                }

                validarTotalFactura(factura);
        }

        /*
         * VALIDAR TOTAL DE FACTURA
         */
        private void validarTotalFactura(
                        DatosFactura factura) {

                if (factura.total() == null

                                || factura.total().signum() <= 0) {

                        throw new IllegalStateException(
                                        "La factura no tiene un total valido.");
                }
        }

        /*
         * VALIDAR METODO DE PAGO
         */
        private void validarMetodoPago(
                        Long idMetodoPago) {

                MetodoPago metodo = pagoRepository.buscarMetodoPago(
                                idMetodoPago)

                                .orElseThrow(
                                                () -> new IllegalArgumentException(
                                                                "El metodo de pago no existe."));

                if (!metodo.isDisponible()) {

                        throw new IllegalArgumentException(
                                        "El metodo de pago no esta disponible.");
                }
        }

        /*
         * VERIFICAR RESULTADO DEL PAGO
         *
         * DESCRIPCION:
         * COMPRUEBA EL TOTAL PAGADO,
         * SALDO Y ESTADO DE LA FACTURA.
         *
         * SI EL RESULTADO NO COINCIDE,
         * SE REVIERTE LA TRANSACCION.
         */
        private BigDecimal verificarResultado(
                        Long idFactura,
                        BigDecimal totalEsperado) {

                // CONSULTAR FACTURA ACTUALIZADA
                DatosFactura factura = consultarFactura(
                                idFactura,
                                false);

                validarTotalFactura(factura);

                // CONSULTAR TOTAL REGISTRADO
                BigDecimal totalRegistrado = pagoRepository.obtenerTotalPagado(
                                idFactura);

                // VALIDAR TOTAL
                if (totalRegistrado.compareTo(
                                totalEsperado) != 0) {

                        throw new IllegalStateException(
                                        "El total pagado no coincide "
                                                        + "con el total esperado.");
                }

                // CALCULAR SALDO ACTUAL
                BigDecimal saldo = factura.total()
                                .subtract(totalRegistrado);

                // VALIDAR SALDO
                if (saldo.signum() < 0) {

                        throw new IllegalStateException(
                                        "La factura presenta un saldo negativo.");
                }

                /*
                 * DETERMINAR ESTADO ESPERADO
                 */
                Long estadoEsperado = saldo.signum() == 0

                                ? FACTURA_PAGADA

                                : FACTURA_PENDIENTE;

                // VALIDAR ESTADO EN ORACLE
                if (!estadoEsperado.equals(
                                factura.idEstado())) {

                        throw new IllegalStateException(
                                        "El estado de la factura "
                                                        + "no coincide con su saldo.");
                }

                return saldo;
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
         * VALIDAR MONTO APORTADO
         *
         * DESCRIPCION:
         * RESPETA LA PRECISION NUMBER(10,4)
         * DEFINIDA EN ORACLE.
         */
        private void validarMonto(
                        BigDecimal monto) {

                if (monto == null

                                || monto.signum() <= 0) {

                        throw new IllegalArgumentException(
                                        "El monto debe ser mayor a cero.");
                }

                if (monto.stripTrailingZeros().scale() > 4) {

                        throw new IllegalArgumentException(
                                        "El monto no puede tener "
                                                        + "mas de cuatro decimales.");
                }

                if (monto.compareTo(
                                new BigDecimal("999999.9999")) > 0) {

                        throw new IllegalArgumentException(
                                        "El monto supera el maximo permitido.");
                }
        }
}