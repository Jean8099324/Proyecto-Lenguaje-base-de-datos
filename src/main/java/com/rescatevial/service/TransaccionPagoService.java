package com.rescatevial.service;

import java.math.BigDecimal;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.rescatevial.domain.MetodoPago;
import com.rescatevial.repository.PagoRepository;
import com.rescatevial.repository.PagoRepository.DatosFactura;
import com.rescatevial.repository.TransaccionPagoRepository;

/*
 * MODULO DE TRANSACCIONES DE PAGO
 *
 * DESCRIPCION:
 * SERVICIO ENCARGADO DE GESTIONAR
 * LAS TRANSACCIONES DE PAGO COMPLETO
 * DE LAS FACTURAS DEL CLIENTE.
 *
 * EL MONTO SE CALCULA DESDE ORACLE
 * Y NO SE RECIBE DESDE EL NAVEGADOR.
 *
 * PERMITE PROCESAR PAGOS SIMULADOS
 * MEDIANTE UN USUARIO AUTORIZADO
 * CONFIGURADO EN EL SERVIDOR.
 *
 * PROYECTO: RESCATE VIAL CR
 */

@Service
public class TransaccionPagoService {

        // ESTADOS DE FACTURACION

        private static final Long FACTURA_PENDIENTE = 82L;

        private static final Long FACTURA_PAGADA = 83L;

        // REPOSITORIOS

        private final PagoRepository pagoRepository;

        private final TransaccionPagoRepository transaccionPagoRepository;

        // CONFIGURACION DE PAGOS SIMULADOS

        @Value("${app.pagos.simulacion.habilitada:false}")
        private boolean simulacionHabilitada;

        @Value("${app.pagos.simulacion.id-usuario-confirma:0}")
        private Long idUsuarioConfirmaSimulacion;

        /*
         * CONSTRUCTOR DEL SERVICIO
         */

        public TransaccionPagoService(
                        PagoRepository pagoRepository,
                        TransaccionPagoRepository transaccionPagoRepository) {

                this.pagoRepository = pagoRepository;

                this.transaccionPagoRepository = transaccionPagoRepository;
        }

        /*
         * CONSULTAR DISPONIBILIDAD DE SIMULACION
         *
         * LA SIMULACION DEBE ESTAR HABILITADA
         * Y DEBE EXISTIR UN IDENTIFICADOR
         * DE USUARIO AUTORIZADOR CONFIGURADO.
         *
         * ORACLE VALIDA LOS PERMISOS DEL USUARIO
         * AL MOMENTO DE APROBAR LA TRANSACCION.
         */

        public boolean simulacionDisponible() {

                return simulacionHabilitada

                                && idUsuarioConfirmaSimulacion != null

                                && idUsuarioConfirmaSimulacion > 0;
        }

        /*
         * PROCESAR PAGO SIMULADO COMPLETO
         *
         * DESCRIPCION:
         * REGISTRA, VERIFICA Y APRUEBA
         * UNA TRANSACCION DE PAGO SIMULADA.
         *
         * TODAS LAS OPERACIONES SE EJECUTAN
         * DENTRO DE UNA MISMA TRANSACCION.
         *
         * SI ALGUNA OPERACION FALLA,
         * SE REVIERTE EL PROCESO COMPLETO.
         *
         * NO REALIZA COBROS BANCARIOS REALES.
         * NO RECIBE NI ALMACENA NUMEROS DE TARJETA O CVV.
         * NO REQUIERE TARJETAS REGISTRADAS PARA LA SIMULACION.
         *
         * EL USUARIO CLIENTE DEBE PROCEDER
         * DE LA SESION AUTENTICADA.
         */

        @Transactional(rollbackFor = Exception.class)
        public Long procesarPagoSimuladoCompleto(
                        Long idFactura,
                        Long idMetodoPago,
                        Long idUsuario) {

                // VALIDAR IDENTIFICADORES

                validarId(idFactura, "factura");

                validarId(idMetodoPago, "metodo de pago");

                validarId(idUsuario, "usuario");

                // VALIDAR CONFIGURACION DE SIMULACION

                if (!simulacionDisponible()) {

                        throw new IllegalStateException(
                                        "El procesamiento de pagos simulados "
                                                        + "no se encuentra disponible.");
                }

                /*
                 * VALIDAR METODO DE PAGO
                 *
                 * METODOS PERMITIDOS:
                 *
                 * 1 - EFECTIVO
                 * 2 - TARJETA
                 * 3 - SINPE MOVIL
                 * 4 - TRANSFERENCIA BANCARIA
                 */

                String banco;

                switch (idMetodoPago.toString()) {

                        case "1":

                                banco = null;

                                break;

                        case "2":

                                banco = "BANCO SIMULADO - TARJETA";

                                break;

                        case "3":

                                banco = "BANCO SIMULADO - SINPE MOVIL";

                                break;

                        case "4":

                                banco = "BANCO SIMULADO - TRANSFERENCIA";

                                break;

                        default:

                                throw new IllegalArgumentException(
                                                "El metodo de pago no esta habilitado "
                                                                + "para la simulacion.");
                }

                /*
                 * REGISTRAR TRANSACCION
                 *
                 * ESTADO 101 - PAGO PENDIENTE
                 *
                 * EL MONTO SE CALCULA DESDE ORACLE.
                 */

                Long idTransaccion = registrarTransaccionCompleta(
                                idFactura,
                                idMetodoPago,
                                idUsuario,
                                banco,
                                true);

                validarId(idTransaccion, "transaccion");

                /*
                 * VERIFICAR TRANSACCION
                 *
                 * ESTADO 102 - PAGO EN VERIFICACION
                 */

                verificarTransaccion(idTransaccion);

                /*
                 * GENERAR CODIGO DE AUTORIZACION
                 *
                 * CODIGO FICTICIO GENERADO
                 * EXCLUSIVAMENTE PARA LA SIMULACION.
                 */

                String codigoAutorizacion = "SIM-AUT-"
                                + UUID.randomUUID().toString();

                /*
                 * APROBAR TRANSACCION
                 *
                 * ESTADO 103 - PAGO APROBADO
                 *
                 * ORACLE REGISTRA EL PAGO DEFINITIVO
                 * Y ACTUALIZA EL ESTADO DE LA FACTURA.
                 */

                aprobarTransaccion(
                                idTransaccion,
                                idUsuarioConfirmaSimulacion,
                                codigoAutorizacion,
                                "PAGO COMPLETO APROBADO MEDIANTE SIMULACION ACADEMICA");

                /*
                 * VERIFICAR RESULTADO FINAL
                 *
                 * ESTADO 83 - FACTURA PAGADA
                 *
                 * EL TOTAL PAGADO DEBE COINCIDIR
                 * CON EL TOTAL DE LA FACTURA.
                 */

                if (!facturaPagada(idFactura)) {

                        throw new IllegalStateException(
                                        "No fue posible confirmar "
                                                        + "el pago completo de la factura.");
                }

                /*
                 * DEVOLVER IDENTIFICADOR
                 * DE LA TRANSACCION APROBADA.
                 *
                 * ESTE IDENTIFICADOR SE UTILIZARA
                 * PARA REGISTRAR EL ENVIO DE FACTURA.
                 */

                return idTransaccion;
        }

        /*
         * REGISTRAR TRANSACCION DE PAGO COMPLETO
         *
         * DESCRIPCION:
         * CALCULA EL SALDO REAL DE LA FACTURA
         * Y REGISTRA LA TRANSACCION PENDIENTE.
         *
         * NO REGISTRA TODAVIA EL PAGO DEFINITIVO.
         */

        @Transactional(rollbackFor = Exception.class)
        public Long registrarTransaccionCompleta(
                        Long idFactura,
                        Long idMetodoPago,
                        Long idUsuario,
                        String banco,
                        boolean simulado) {

                // VALIDAR IDENTIFICADORES

                validarId(idFactura, "factura");

                validarId(idMetodoPago, "metodo de pago");

                validarId(idUsuario, "usuario");

                // VALIDAR DISPONIBILIDAD DE SIMULACION

                if (simulado && !simulacionDisponible()) {

                        throw new IllegalStateException(
                                        "La simulacion de pagos no esta habilitada.");
                }

                // BLOQUEAR FACTURA

                DatosFactura factura = pagoRepository.bloquearFactura(idFactura);

                // VALIDAR ESTADO DE FACTURA

                if (!FACTURA_PENDIENTE.equals(factura.idEstado())) {

                        throw new IllegalStateException(
                                        "La factura no se encuentra pendiente.");
                }

                // VALIDAR TOTAL DE FACTURA

                if (factura.total() == null
                                || factura.total().signum() <= 0) {

                        throw new IllegalStateException(
                                        "El total de la factura no es valido.");
                }

                // VALIDAR METODO DE PAGO

                MetodoPago metodo = pagoRepository
                                .buscarMetodoPago(idMetodoPago)
                                .orElseThrow(
                                                () -> new IllegalArgumentException(
                                                                "El metodo de pago no existe."));

                if (!metodo.isDisponible()) {

                        throw new IllegalArgumentException(
                                        "El metodo de pago no esta disponible.");
                }

                // CONSULTAR TOTAL PAGADO

                BigDecimal totalPagado = pagoRepository.obtenerTotalPagado(idFactura);

                // VALIDAR TOTAL PAGADO

                if (totalPagado == null
                                || totalPagado.signum() < 0) {

                        throw new IllegalStateException(
                                        "El total pagado de la factura no es valido.");
                }

                // CALCULAR SALDO COMPLETO

                BigDecimal saldoPendiente = factura.total()
                                .subtract(totalPagado);

                // VALIDAR MONTO

                validarMonto(saldoPendiente);

                // GENERAR REFERENCIA DE TRANSACCION

                String referencia = "RV-"
                                + UUID.randomUUID().toString();

                // GENERAR CLAVE DE OPERACION

                String claveOperacion = "OP-"
                                + UUID.randomUUID().toString();

                // IDENTIFICAR OPERACION SIMULADA

                String esSimulado = simulado ? "S" : "N";

                String observaciones = simulado
                                ? "TRANSACCION DE PAGO SIMULADA"
                                : "TRANSACCION DE PAGO PENDIENTE";

                // REGISTRAR TRANSACCION EN ORACLE

                return transaccionPagoRepository.insertar(
                                idFactura,
                                idMetodoPago,
                                idUsuario,
                                saldoPendiente,
                                referencia,
                                banco,
                                claveOperacion,
                                esSimulado,
                                observaciones);
        }

        /*
         * VERIFICAR TRANSACCION
         *
         * ESTADO:
         * 101 - PAGO PENDIENTE
         * 102 - PAGO EN VERIFICACION
         */

        @Transactional(rollbackFor = Exception.class)
        public void verificarTransaccion(
                        Long idTransaccion) {

                validarId(idTransaccion, "transaccion");

                transaccionPagoRepository.verificar(
                                idTransaccion);
        }

        /*
         * APROBAR TRANSACCION
         *
         * OPERACION RESERVADA A PERSONAL AUTORIZADO.
         *
         * ORACLE REGISTRA EL PAGO DEFINITIVO.
         */

        @Transactional(rollbackFor = Exception.class)
        public void aprobarTransaccion(
                        Long idTransaccion,
                        Long idUsuarioConfirma,
                        String codigoAutorizacion,
                        String observaciones) {

                validarId(idTransaccion, "transaccion");

                validarId(idUsuarioConfirma, "usuario");

                transaccionPagoRepository.aprobar(
                                idTransaccion,
                                idUsuarioConfirma,
                                codigoAutorizacion,
                                observaciones);
        }

        /*
         * RECHAZAR TRANSACCION
         */

        @Transactional(rollbackFor = Exception.class)
        public void rechazarTransaccion(
                        Long idTransaccion,
                        Long idUsuarioConfirma,
                        String observaciones) {

                validarId(idTransaccion, "transaccion");

                validarId(idUsuarioConfirma, "usuario");

                transaccionPagoRepository.rechazar(
                                idTransaccion,
                                idUsuarioConfirma,
                                observaciones);
        }

        /*
         * CANCELAR TRANSACCION
         */

        @Transactional(rollbackFor = Exception.class)
        public void cancelarTransaccion(
                        Long idTransaccion,
                        Long idUsuarioCancela,
                        String observaciones) {

                validarId(idTransaccion, "transaccion");

                validarId(idUsuarioCancela, "usuario");

                transaccionPagoRepository.cancelar(
                                idTransaccion,
                                idUsuarioCancela,
                                observaciones);
        }

        /*
         * VERIFICAR SI LA FACTURA ESTA PAGADA
         */

        @Transactional(readOnly = true)
        public boolean facturaPagada(
                        Long idFactura) {

                validarId(idFactura, "factura");

                DatosFactura factura = pagoRepository.consultarFactura(idFactura);

                BigDecimal totalPagado = pagoRepository.obtenerTotalPagado(idFactura);

                return FACTURA_PAGADA.equals(factura.idEstado())

                                && factura.total() != null

                                && factura.total().signum() > 0

                                && totalPagado != null

                                && factura.total().compareTo(totalPagado) == 0;
        }

        /*
         * VALIDAR IDENTIFICADORES
         */

        private void validarId(
                        Long id,
                        String nombreCampo) {

                if (id == null || id <= 0) {

                        throw new IllegalArgumentException(
                                        "El identificador de "
                                                        + nombreCampo
                                                        + " no es valido.");
                }
        }

        /*
         * VALIDAR MONTO DE TRANSACCION
         *
         * PRECISION DE ORACLE:
         * NUMBER(10,4)
         */

        private void validarMonto(
                        BigDecimal monto) {

                if (monto == null || monto.signum() <= 0) {

                        throw new IllegalArgumentException(
                                        "La factura no tiene saldo pendiente.");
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
