/*
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * CONTROL DE LA PANTALLA DE PAGOS DEL CLIENTE.
 *
 * METODOS DE PAGO:
 * SINPE MOVIL
 * TRANSFERENCIA BANCARIA
 * TARJETA BANCARIA
 * EFECTIVO
 *
 * LAS OPERACIONES BANCARIAS SON SIMULADAS.
 * NO SE UTILIZAN CREDENCIALES BANCARIAS REALES.
 */

"use strict";

document.addEventListener("DOMContentLoaded", function () {

    // ==================================================
    // FORMULARIO PRINCIPAL
    // ==================================================

    const formulario = document.getElementById(
        "formPagoCliente"
    );

    if (!formulario) {

        return;
    }

    const metodosPago = formulario.querySelectorAll(
        'input[name="metodoPago"]'
    );

    const correoFactura = document.getElementById(
        "correoFactura"
    );

    const confirmarCorreo = document.getElementById(
        "confirmarCorreo"
    );

    const aceptarCondiciones = document.getElementById(
        "aceptarCondiciones"
    );

    const btnContinuar = document.getElementById(
        "btnContinuarPago"
    );

    const btnConfirmar = document.getElementById(
        "btnConfirmarPago"
    );

    const mensajePago = document.getElementById(
        "mensajePago"
    );

    const resumenMetodo = document.getElementById(
        "resumenMetodo"
    );

    const resumenCorreo = document.getElementById(
        "resumenCorreo"
    );

    const panelVerificacion = document.getElementById(
        "panelVerificacion"
    );

    const camposVerificacion = document.getElementById(
        "camposVerificacion"
    );

    const codigoVerificacion = document.getElementById(
        "codigoVerificacion"
    );

    const panelResultado = document.getElementById(
        "panelResultadoPago"
    );

    const tituloResultado = document.getElementById(
        "tituloResultadoPago"
    );

    const descripcionResultado = document.getElementById(
        "descripcionResultadoPago"
    );

    const referenciaResultado = document.getElementById(
        "referenciaResultado"
    );

    const estadoResultado = document.getElementById(
        "estadoResultado"
    );

    const estadoCorreoResultado = document.getElementById(
        "estadoCorreoResultado"
    );

    const iconoResultado = document.getElementById(
        "iconoResultadoPago"
    );

    // ==================================================
    // CONFIGURACION
    // ==================================================

    const idFactura = formulario.dataset.factura;

    const procesamientoDisponible =
        formulario.dataset.procesamientoDisponible === "true";

    const CODIGO_DEMOSTRACION = "123456";

    let metodoSeleccionado = "";

    let operacionProcesada = false;

    let verificacionIniciada = false;

    // ==================================================
    // PANELES DE METODOS DE PAGO
    // ==================================================

    const paneles = {

        "SINPE MOVIL": {

            panel: document.getElementById(
                "panelSinpe"
            ),

            campos: document.getElementById(
                "camposSinpe"
            ),

            nombre: "SINPE Móvil"

        },

        "TRANSFERENCIA": {

            panel: document.getElementById(
                "panelTransferencia"
            ),

            campos: document.getElementById(
                "camposTransferencia"
            ),

            nombre: "Transferencia bancaria"

        },

        "TARJETA": {

            panel: document.getElementById(
                "panelTarjeta"
            ),

            campos: document.getElementById(
                "camposTarjeta"
            ),

            nombre: "Tarjeta bancaria"

        },

        "EFECTIVO": {

            panel: document.getElementById(
                "panelEfectivo"
            ),

            campos: document.getElementById(
                "camposEfectivo"
            ),

            nombre: "Efectivo"

        }

    };

    // ==================================================
    // MOSTRAR U OCULTAR ELEMENTOS
    // ==================================================

    function mostrarElemento(elemento, mostrar) {

        if (!elemento) {

            return;
        }

        elemento.hidden = !mostrar;

        if (mostrar) {

            elemento.style.removeProperty("display");

        } else {

            elemento.style.display = "none";
        }
    }

    // ==================================================
    // MOSTRAR MENSAJES
    // ==================================================

    function mostrarMensaje(mensaje, tipo) {

        mensajePago.className = "rv-documento-aviso";

        if (tipo === "error") {

            mensajePago.classList.add(
                "rv-aviso-error"
            );

        } else if (tipo === "exito") {

            mensajePago.classList.add(
                "rv-aviso-exito"
            );

        } else if (tipo === "advertencia") {

            mensajePago.classList.add(
                "rv-aviso-advertencia"
            );

        } else {

            mensajePago.classList.add(
                "rv-aviso-info"
            );
        }

        mensajePago.textContent = mensaje;

        mostrarElemento(
            mensajePago,
            true
        );
    }

    // ==================================================
    // LIMPIAR MENSAJES
    // ==================================================

    function limpiarMensaje() {

        mensajePago.textContent = "";

        mostrarElemento(
            mensajePago,
            false
        );
    }

    // ==================================================
    // OCULTAR FORMULARIOS
    // ==================================================

    function ocultarPaneles() {

        Object.values(paneles).forEach(function (item) {

            mostrarElemento(
                item.panel,
                false
            );

            item.campos.disabled = true;
        });
    }

    // ==================================================
    // REINICIAR VERIFICACION BANCARIA
    // ==================================================

    function reiniciarVerificacion() {

        verificacionIniciada = false;

        codigoVerificacion.value = "";

        codigoVerificacion.setCustomValidity("");

        camposVerificacion.disabled = true;

        mostrarElemento(
            panelVerificacion,
            false
        );

        mostrarElemento(
            btnConfirmar,
            false
        );

        mostrarElemento(
            btnContinuar,
            true
        );

        btnConfirmar.disabled = true;
    }

    // ==================================================
    // ACTUALIZAR RESUMEN
    // ==================================================

    function actualizarResumen() {

        if (paneles[metodoSeleccionado]) {

            resumenMetodo.textContent =
                paneles[metodoSeleccionado].nombre;

        } else {

            resumenMetodo.textContent =
                "Sin seleccionar";
        }

        const correo = correoFactura.value.trim();

        resumenCorreo.textContent =
            correo || "Sin indicar";
    }

    // ==================================================
    // RESALTAR METODO SELECCIONADO
    // ==================================================

    function resaltarMetodo() {

        metodosPago.forEach(function (radio) {

            const tarjeta = radio.closest(
                ".rv-factura-metodo"
            );

            if (!tarjeta) {

                return;
            }

            tarjeta.classList.toggle(
                "rv-metodo-seleccionado",
                radio.checked
            );

            if (radio.checked) {

                tarjeta.style.outline =
                    "2px solid #153a5b";

                tarjeta.style.outlineOffset =
                    "2px";

            } else {

                tarjeta.style.removeProperty(
                    "outline"
                );

                tarjeta.style.removeProperty(
                    "outline-offset"
                );
            }
        });
    }

    // ==================================================
    // SELECCIONAR METODO DE PAGO
    // ==================================================

    function seleccionarMetodo(metodo) {

        if (operacionProcesada) {

            return;
        }

        if (!paneles[metodo]) {

            return;
        }

        metodoSeleccionado = metodo;

        limpiarMensaje();

        ocultarPaneles();

        reiniciarVerificacion();

        const seleccionado = paneles[metodo];

        mostrarElemento(
            seleccionado.panel,
            true
        );

        seleccionado.campos.disabled = false;

        resaltarMetodo();

        actualizarResumen();

        actualizarBotones();
    }

    // ==================================================
    // VALIDAR CORREOS ELECTRONICOS
    // ==================================================

    function validarCorreos() {

        correoFactura.setCustomValidity("");

        confirmarCorreo.setCustomValidity("");

        const correo = correoFactura.value.trim();

        const confirmacion =
            confirmarCorreo.value.trim();

        if (correo === "") {

            correoFactura.setCustomValidity(
                "Ingresá el correo electrónico."
            );

            return false;
        }

        if (!correoFactura.validity.valid) {

            return false;
        }

        if (confirmacion === "") {

            confirmarCorreo.setCustomValidity(
                "Confirmá el correo electrónico."
            );

            return false;
        }

        if (correo !== confirmacion) {

            confirmarCorreo.setCustomValidity(
                "Los correos electrónicos no coinciden."
            );

            return false;
        }

        return confirmarCorreo.validity.valid;
    }

    // ==================================================
    // VALIDAR CAMPO DE TEXTO
    // ==================================================

    function validarTexto(id, mensaje) {

        const campo = document.getElementById(id);

        if (!campo) {

            return false;
        }

        campo.setCustomValidity("");

        if (campo.value.trim() === "") {

            campo.setCustomValidity(mensaje);

            return false;
        }

        return campo.validity.valid;
    }

    // ==================================================
    // VALIDAR SINPE MOVIL
    // ==================================================

    function validarSinpe() {

        const nombreValido = validarTexto(
            "nombreSinpe",
            "Ingresá el nombre ficticio del remitente."
        );

        const referenciaValida = validarTexto(
            "referenciaSinpe",
            "Ingresá una referencia de prueba."
        );

        return nombreValido && referenciaValida;
    }

    // ==================================================
    // VALIDAR TRANSFERENCIA
    // ==================================================

    function validarTransferencia() {

        const banco = document.getElementById(
            "bancoOrigen"
        );

        const titularValido = validarTexto(
            "titularTransferencia",
            "Ingresá el nombre ficticio del titular."
        );

        const referenciaValida = validarTexto(
            "referenciaTransferencia",
            "Ingresá una referencia ficticia."
        );

        return banco.value !== ""
            && titularValido
            && referenciaValida;
    }

    // ==================================================
    // VALIDAR TARJETA
    // ==================================================

    function validarTarjeta() {

        const tipo = document.getElementById(
            "tipoTarjeta"
        );

        const numero = document.getElementById(
            "numeroTarjeta"
        );

        const vencimiento = document.getElementById(
            "vencimientoTarjeta"
        );

        const codigo = document.getElementById(
            "codigoTarjeta"
        );

        const titularValido = validarTexto(
            "titularTarjeta",
            "Ingresá el nombre ficticio del titular."
        );

        /*
         * UNICAMENTE SE ACEPTAN DATOS
         * BANCARIOS DE DEMOSTRACION.
         */

        const numeroValido =
            numero.value.replace(/\s/g, "")
            === "4242424242424242";

        const vencimientoValido =
            vencimiento.value === "12/29";

        const codigoValido =
            codigo.value === "123";

        return titularValido
            && tipo.value !== ""
            && numeroValido
            && vencimientoValido
            && codigoValido;
    }

    // ==================================================
    // ACTUALIZAR TARJETA DE DEMOSTRACION
    // ==================================================

    function actualizarTarjetaDemostracion() {

        const tipo = document.getElementById(
            "tipoTarjeta"
        );

        const numero = document.getElementById(
            "numeroTarjeta"
        );

        /*
         * NUMEROS DE PRUEBA SEGUN
         * EL TIPO DE TARJETA SELECCIONADO.
         */

        if (tipo.value === "MASTERCARD") {

            numero.value = "5555 5555 5555 4444";

        } else {

            numero.value = "4242 4242 4242 4242";
        }
    }

    // ==================================================
    // VALIDAR TARJETA SEGUN TIPO
    // ==================================================

    function validarTarjetaSeleccionada() {

        const tipo = document.getElementById(
            "tipoTarjeta"
        );

        const numero = document.getElementById(
            "numeroTarjeta"
        );

        if (tipo.value === "MASTERCARD") {

            const titularValido = validarTexto(
                "titularTarjeta",
                "Ingresá el nombre ficticio del titular."
            );

            return titularValido
                && numero.value.replace(/\s/g, "")
                === "5555555555554444"
                && document.getElementById(
                    "vencimientoTarjeta"
                ).value === "12/29"
                && document.getElementById(
                    "codigoTarjeta"
                ).value === "123";
        }

        return validarTarjeta();
    }

    // ==================================================
    // VALIDAR EFECTIVO
    // ==================================================

    function validarEfectivo() {

        const lugarPago = document.getElementById(
            "lugarPagoEfectivo"
        );

        return lugarPago.value !== "";
    }

    // ==================================================
    // VALIDAR METODO SELECCIONADO
    // ==================================================

    function validarMetodo() {

        switch (metodoSeleccionado) {

            case "SINPE MOVIL":

                return validarSinpe();

            case "TRANSFERENCIA":

                return validarTransferencia();

            case "TARJETA":

                return validarTarjetaSeleccionada();

            case "EFECTIVO":

                return validarEfectivo();

            default:

                return false;
        }
    }

    // ==================================================
    // VALIDAR FORMULARIO COMPLETO
    // ==================================================

    function validarFormulario(mostrarErrores) {

        if (!metodoSeleccionado) {

            if (mostrarErrores) {

                mostrarMensaje(
                    "Seleccioná un método de pago.",
                    "error"
                );
            }

            return false;
        }

        const metodoValido = validarMetodo();

        const correosValidos = validarCorreos();

        const condicionesValidas =
            aceptarCondiciones.checked;

        const formularioValido =
            formulario.checkValidity();

        if (!metodoValido
            || !correosValidos
            || !condicionesValidas
            || !formularioValido) {

            if (mostrarErrores) {

                mostrarMensaje(
                    "Revisá los campos requeridos antes de continuar.",
                    "error"
                );

                formulario.reportValidity();
            }

            return false;
        }

        return true;
    }

    // ==================================================
    // ACTUALIZAR BOTONES
    // ==================================================

    function actualizarBotones() {

        if (operacionProcesada) {

            btnContinuar.disabled = true;

            btnConfirmar.disabled = true;

            return;
        }

        btnContinuar.disabled =
            !metodoSeleccionado;

        btnConfirmar.disabled =
            !verificacionIniciada
            || codigoVerificacion.value.length !== 6;
    }

    // ==================================================
    // VERIFICAR SI REQUIERE CODIGO BANCARIO
    // ==================================================

    function requiereVerificacion() {

        return metodoSeleccionado === "TARJETA"
            || metodoSeleccionado === "TRANSFERENCIA";
    }

    // ==================================================
    // INICIAR VERIFICACION BANCARIA
    // ==================================================

    function iniciarVerificacion() {

        verificacionIniciada = true;

        camposVerificacion.disabled = false;

        mostrarElemento(
            panelVerificacion,
            true
        );

        mostrarElemento(
            btnContinuar,
            false
        );

        mostrarElemento(
            btnConfirmar,
            true
        );

        btnConfirmar.disabled = true;

        mostrarMensaje(
            "Ingresá el código de demostración 123456 para continuar.",
            "info"
        );

        panelVerificacion.scrollIntoView({

            behavior: "smooth",

            block: "center"

        });

        codigoVerificacion.focus();
    }

    // ==================================================
    // VALIDAR CODIGO DE VERIFICACION
    // ==================================================

    function validarCodigo() {

        codigoVerificacion.setCustomValidity("");

        const codigo =
            codigoVerificacion.value.trim();

        if (codigo !== CODIGO_DEMOSTRACION) {

            codigoVerificacion.setCustomValidity(
                "El código de demostración es incorrecto."
            );

            mostrarMensaje(
                "Código incorrecto. Utilizá el código 123456.",
                "error"
            );

            codigoVerificacion.reportValidity();

            return false;
        }

        return true;
    }

    // ==================================================
    // GENERAR REFERENCIA DE DEMOSTRACION
    // ==================================================

    function generarReferencia() {

        let prefijo = "DEMO";

        switch (metodoSeleccionado) {

            case "SINPE MOVIL":

                prefijo = "DEMO-SINPE";

                break;

            case "TRANSFERENCIA":

                prefijo = "DEMO-TR";

                break;

            case "TARJETA":

                prefijo = "DEMO-TC";

                break;

            case "EFECTIVO":

                prefijo = "DEMO-EF";

                break;
        }

        const fecha = new Date();

        const anio = fecha.getFullYear();

        const mes = String(
            fecha.getMonth() + 1
        ).padStart(2, "0");

        const dia = String(
            fecha.getDate()
        ).padStart(2, "0");

        const hora = String(
            fecha.getHours()
        ).padStart(2, "0");

        const minuto = String(
            fecha.getMinutes()
        ).padStart(2, "0");

        const segundo = String(
            fecha.getSeconds()
        ).padStart(2, "0");

        return prefijo
            + "-"
            + anio
            + mes
            + dia
            + "-"
            + hora
            + minuto
            + segundo
            + "-"
            + idFactura;
    }

    // ==================================================
    // MOSTRAR RESULTADO DE DEMOSTRACION
    // ==================================================

    function mostrarResultado() {

        const referencia = generarReferencia();

        referenciaResultado.textContent =
            referencia;

        estadoCorreoResultado.textContent =
            "No enviado - Integración pendiente";

        if (requiereVerificacion()) {

            tituloResultado.textContent =
                "Simulación bancaria exitosa";

            descripcionResultado.textContent =
                "La verificación bancaria de demostración "
                + "se completó correctamente. "
                + "No se realizó ningún cargo ni se "
                + "registró un pago en Oracle.";

            estadoResultado.textContent =
                "SIMULACIÓN COMPLETADA";

            iconoResultado.className =
                "bi bi-check-circle-fill";

        } else {

            tituloResultado.textContent =
                "Simulación de solicitud de pago";

            descripcionResultado.textContent =
                "La demostración se completó. "
                + "No se registró ninguna solicitud real. "
                + "El pago requerirá confirmación administrativa "
                + "cuando se habilite la integración.";

            estadoResultado.textContent =
                "DEMOSTRACIÓN - SIN REGISTRAR";

            iconoResultado.className =
                "bi bi-clock-fill";
        }

        operacionProcesada = true;

        mostrarElemento(
            formulario,
            false
        );

        mostrarElemento(
            panelResultado,
            true
        );

        actualizarBotones();

        panelResultado.scrollIntoView({

            behavior: "smooth",

            block: "start"

        });
    }

    // ==================================================
    // PROCESAR OPERACION
    // ==================================================

    function procesarOperacion() {

        if (operacionProcesada) {

            return;
        }

        if (!validarFormulario(true)) {

            return;
        }

        if (requiereVerificacion()) {

            if (!verificacionIniciada) {

                iniciarVerificacion();

                return;
            }

            if (!validarCodigo()) {

                return;
            }
        }

        /*
         * PROTECCION TEMPORAL.
         *
         * NO SE REALIZAN SOLICITUDES AL SERVIDOR
         * HASTA INTEGRAR EL SERVICIO DE PAGOS.
         */

        if (procesamientoDisponible) {

            mostrarMensaje(
                "El procesamiento del servidor todavía "
                + "no se encuentra integrado.",
                "advertencia"
            );

            return;
        }

        mostrarResultado();
    }

    // ==================================================
    // EVENTOS DE METODOS DE PAGO
    // ==================================================

    metodosPago.forEach(function (radio) {

        radio.addEventListener(
            "change",
            function () {

                if (radio.checked) {

                    seleccionarMetodo(
                        radio.value
                    );
                }
            }
        );
    });

    // ==================================================
    // EVENTOS DE CORREO ELECTRONICO
    // ==================================================

    correoFactura.addEventListener(
        "input",
        function () {

            validarCorreos();

            actualizarResumen();

            limpiarMensaje();
        }
    );

    confirmarCorreo.addEventListener(
        "input",
        function () {

            validarCorreos();

            limpiarMensaje();
        }
    );

    // ==================================================
    // EVENTO TIPO DE TARJETA
    // ==================================================

    document.getElementById(
        "tipoTarjeta"
    ).addEventListener(
        "change",
        actualizarTarjetaDemostracion
    );

    // ==================================================
    // EVENTOS DE CAMPOS DEL FORMULARIO
    // ==================================================

    formulario.addEventListener(
        "input",
        function (evento) {

            const campo = evento.target;

            if (typeof campo.setCustomValidity
                === "function"
                && campo !== correoFactura
                && campo !== confirmarCorreo) {

                campo.setCustomValidity("");
            }

            /*
             * SI CAMBIAN LOS DATOS DE PAGO,
             * SE DEBE INICIAR NUEVAMENTE
             * LA VERIFICACION.
             */

            if (verificacionIniciada
                && campo !== codigoVerificacion) {

                reiniciarVerificacion();

                limpiarMensaje();
            }

            actualizarBotones();
        }
    );

    formulario.addEventListener(
        "change",
        function (evento) {

            if (verificacionIniciada
                && evento.target !== codigoVerificacion) {

                reiniciarVerificacion();
            }

            actualizarBotones();
        }
    );

    // ==================================================
    // EVENTO CODIGO DE VERIFICACION
    // ==================================================

    codigoVerificacion.addEventListener(
        "input",
        function () {

            codigoVerificacion.value =
                codigoVerificacion.value
                    .replace(/\D/g, "")
                    .substring(0, 6);

            codigoVerificacion.setCustomValidity("");

            limpiarMensaje();

            actualizarBotones();
        }
    );

    // ==================================================
    // BOTON CONTINUAR
    // ==================================================

    btnContinuar.addEventListener(
        "click",
        function () {

            limpiarMensaje();

            procesarOperacion();
        }
    );

    // ==================================================
    // BOTON CONFIRMAR
    // ==================================================

    btnConfirmar.addEventListener(
        "click",
        function () {

            limpiarMensaje();

            procesarOperacion();
        }
    );

    // ==================================================
    // EVITAR ENVIO NO CONTROLADO
    // ==================================================

    formulario.addEventListener(
        "submit",
        function (evento) {

            evento.preventDefault();

            procesarOperacion();
        }
    );

    // ==================================================
    // INICIALIZAR PANTALLA
    // ==================================================

    function inicializar() {

        ocultarPaneles();

        reiniciarVerificacion();

        limpiarMensaje();

        mostrarElemento(
            panelResultado,
            false
        );

        const seleccionado = formulario.querySelector(
            'input[name="metodoPago"]:checked'
        );

        if (seleccionado) {

            seleccionarMetodo(
                seleccionado.value
            );

        } else {

            actualizarResumen();

            actualizarBotones();
        }

        console.info(
            "RESCATE VIAL CR - PORTAL DE PAGOS INICIALIZADO"
        );
    }

    inicializar();

});