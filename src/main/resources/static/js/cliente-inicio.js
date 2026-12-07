/*
 * PROYECTO: RESCATE VIAL CR
 *
 * ARCHIVO: cliente-inicio.js
 *
 * DESCRIPCION:
 * ADMINISTRA EL PORTAL DEL CLIENTE,
 * EL FORMULARIO DE INCIDENTES,
 * LA CONSULTA DE VEHICULOS,
 * LOS CATALOGOS, LAS VALIDACIONES
 * Y LA NAVEGACION DEL PORTAL.
 */

document.addEventListener("DOMContentLoaded", () => {

    "use strict";

    /*
     * ==================================================
     * MENU LATERAL
     * ==================================================
     */

    /* ==================================================
     * RESPUESTA DE COTIZACIONES: FOCO Y OBSERVACIONES
     * ================================================== */
    document.querySelectorAll('dialog').forEach(ventana => {
        const campo = ventana.querySelector('textarea[name="observaciones"]');
        const formularioRespuesta = ventana.querySelector('form[action*="/proformas/"]');
        if (!campo || !formularioRespuesta) return;

        const contenedor = ventana.parentElement;
        const boton = contenedor.querySelector('button[type="button"]');
        if (!boton) return;
        ventana.classList.add('rv-respuesta-cotizacion');

        boton.addEventListener('click', evento => {
            evento.preventDefault();
            evento.stopImmediatePropagation();
            if (ventana.open) return;
            // EVITAR QUE LA TABLA INTERFIERA CON EL DIALOGO.
            document.body.appendChild(ventana);
            ventana.showModal();
            campo.focus();
        }, true);

        ventana.addEventListener('close', () => {
            contenedor.appendChild(ventana);
            boton.focus();
        });
    });

    const sidebar = document.getElementById("sidebar");

    const sidebarOverlay =
        document.getElementById("sidebarOverlay");

    function cerrarSidebar() {

        sidebar?.classList.remove("open");

        sidebarOverlay?.classList.remove("show");

    }

    if (sidebar) {

        sidebar.querySelectorAll('a[href*="#"]')
            .forEach(link => {

                link.addEventListener(
                    "click",
                    cerrarSidebar
                );

            });

    }

    /*
     * ==================================================
     * NAVEGACION DEL PORTAL DEL CLIENTE
     * ==================================================
     */

    const seccionesPortal = [

        "mis-vehiculos",
        "mis-incidentes",
        "mis-proformas",
        "mis-facturas",
        "mis-pagos",
        "accesos-rapidos"

    ];

    document.querySelectorAll('a[href^="#"]')
        .forEach(enlace => {

            enlace.addEventListener("click", evento => {

                const destino =
                    enlace.getAttribute("href");

                if (!destino || destino === "#") {

                    return;

                }

                const id = destino.substring(1);

                if (!seccionesPortal.includes(id)) {

                    return;

                }

                const seccion =
                    document.getElementById(id);

                if (!seccion) {

                    return;

                }

                evento.preventDefault();

                cerrarSidebar();

                const reducirMovimiento =
                    window.matchMedia(
                        "(prefers-reduced-motion: reduce)"
                    ).matches;

                seccion.scrollIntoView({

                    behavior: reducirMovimiento
                        ? "auto"
                        : "smooth",

                    block: "start"

                });

                if (window.location.hash !== destino) {

                    window.history.replaceState(
                        window.history.state,
                        "",
                        destino
                    );

                }

            });

        });

    /*
     * ==================================================
     * MODAL DE INCIDENTES
     * ==================================================
     */

    const modal =
        document.getElementById("incidentModal");

    const openers =
        document.querySelectorAll("[data-open-incident]");

    let ultimoElementoEnfocado = null;

    function abrirModal(evento) {

        evento?.preventDefault();

        if (!modal || !modal.hidden) {

            return;

        }

        ultimoElementoEnfocado =
            document.activeElement;

        cerrarSidebar();

        modal.hidden = false;

        document.body.classList.add(
            "incident-modal-open"
        );

        const primerCampo = Array.from(
            modal.querySelectorAll(
                'form select:not([disabled]), '
                + 'form input:not([type="hidden"]):not([disabled]), '
                + 'form textarea:not([disabled])'
            )
        ).find(elemento => {

            return elemento.getClientRects().length > 0;

        });

        if (primerCampo) {

            primerCampo.focus();

        } else {

            modal.querySelector(
                "[data-close-incident].incident-modal-close"
            )?.focus();

        }

    }

    function cerrarModal() {

        if (!modal || modal.hidden) {

            return;

        }

        modal.hidden = true;

        document.body.classList.remove(
            "incident-modal-open"
        );

        if (ultimoElementoEnfocado
            && ultimoElementoEnfocado.isConnected) {

            ultimoElementoEnfocado.focus();

        }

        ultimoElementoEnfocado = null;

    }

    if (modal) {

        openers.forEach(boton => {

            boton.addEventListener(
                "click",
                abrirModal
            );

        });

        modal.querySelectorAll("[data-close-incident]")
            .forEach(boton => {

                boton.addEventListener(
                    "click",
                    cerrarModal
                );

            });

    }

    /*
     * ==================================================
     * CERRAR MODAL O MENU CON ESCAPE
     * ==================================================
     */

    document.addEventListener("keydown", evento => {

        if (evento.key !== "Escape") {

            return;

        }

        if (modal && !modal.hidden) {

            evento.preventDefault();

            cerrarModal();

        } else {

            cerrarSidebar();

        }

    });

    /*
     * ==================================================
     * MANTENER EL FOCO DENTRO DEL MODAL
     * ==================================================
     */

    document.addEventListener("keydown", evento => {

        if (evento.key !== "Tab"
            || !modal
            || modal.hidden) {

            return;

        }

        const elementos = Array.from(
            modal.querySelectorAll(
                'button:not([disabled]), '
                + 'input:not([disabled]):not([type="hidden"]), '
                + 'select:not([disabled]), '
                + 'textarea:not([disabled]), '
                + 'a[href]'
            )
        ).filter(elemento => {

            return elemento.getClientRects().length > 0
                && elemento.tabIndex >= 0;

        });

        if (elementos.length === 0) {

            evento.preventDefault();

            return;

        }

        const primero = elementos[0];

        const ultimo =
            elementos[elementos.length - 1];

        if (!modal.contains(document.activeElement)) {

            evento.preventDefault();

            primero.focus();

            return;

        }

        if (evento.shiftKey
            && document.activeElement === primero) {

            evento.preventDefault();

            ultimo.focus();

        } else if (!evento.shiftKey
            && document.activeElement === ultimo) {

            evento.preventDefault();

            primero.focus();

        }

    });

    /*
     * ==================================================
     * UBICACION DEL INCIDENTE
     * ==================================================
     */

    const gruposUbicacion = [];

    document.querySelectorAll("[data-location]")
        .forEach(grupo => {

            const provincia =
                grupo.querySelector("[data-province]");

            const canton =
                grupo.querySelector("[data-canton]");

            const distrito =
                grupo.querySelector("[data-district]");

            if (!provincia || !canton || !distrito) {

                return;

            }

            /*
             * FILTRAR OPCIONES SEGUN EL PADRE
             */

            function filtrar(
                select,
                padre,
                conservarSeleccion = false
            ) {

                const valorAnterior =
                    select.value;

                const padreNormalizado =
                    String(padre || "");

                Array.from(select.options)
                    .forEach(opcion => {

                        const corresponde =
                            !opcion.value
                            || (
                                padreNormalizado !== ""
                                && opcion.dataset.parent
                                === padreNormalizado
                            );

                        opcion.hidden = !corresponde;

                        opcion.disabled = !corresponde;

                    });

                const seleccionValida =
                    Array.from(select.options)
                        .some(opcion => {

                            return opcion.value
                                === valorAnterior
                                && !opcion.disabled;

                        });

                select.value =
                    conservarSeleccion && seleccionValida
                        ? valorAnterior
                        : "";

                select.disabled =
                    !padreNormalizado;

            }

            /*
             * CAMBIO DE PROVINCIA
             */

            provincia.addEventListener("change", () => {

                filtrar(
                    canton,
                    provincia.value
                );

                filtrar(
                    distrito,
                    ""
                );

            });

            /*
             * CAMBIO DE CANTON
             */

            canton.addEventListener("change", () => {

                filtrar(
                    distrito,
                    canton.value
                );

            });

            /*
             * INICIALIZAR UBICACION
             */

            function inicializarUbicacion() {

                filtrar(
                    canton,
                    provincia.value,
                    true
                );

                filtrar(
                    distrito,
                    canton.value,
                    true
                );

            }

            inicializarUbicacion();

            gruposUbicacion.push(
                inicializarUbicacion
            );

        });

    /*
     * ==================================================
     * FORMULARIO DE INCIDENTES
     * ==================================================
     */

    const formulario =
        document.getElementById("formReportarIncidente");

    if (!formulario) {

        if (new URLSearchParams(window.location.search)
            .has("abrirIncidente")) {

            abrirModal();

        }

        return;

    }

    /*
     * ==================================================
     * ELEMENTOS DEL FORMULARIO
     * ==================================================
     */

    const modoVehiculo =
        document.getElementById("modoVehiculo");

    const seccionPropio =
        document.getElementById("seccionVehiculoPropio");

    const seccionOtro =
        document.getElementById("seccionOtroVehiculo");

    const idVehiculo =
        document.getElementById("idVehiculo");

    const placa =
        document.getElementById("placaIncidente");

    const codigoChasis =
        document.getElementById("codigoChasisIncidente");

    const datosVehiculoNuevo =
        document.getElementById("datosVehiculoNuevo");

    const marca =
        document.getElementById("idMarcaIncidente");

    const modelo =
        document.getElementById("idModeloIncidente");

    const anio =
        document.getElementById("idAnioIncidente");

    const tipoIncidente =
        document.getElementById("idTipoIncidente");

    const detalles =
        document.getElementById("detallesIncidente");

    const otrasSenas =
        document.getElementById("otrasSenasIncidente");

    const contador =
        document.getElementById("contadorDetallesIncidente");

    const telefono =
        document.getElementById("telefonoIncidente");

    const mensajePlaca =
        document.getElementById("mensajePlacaIncidente");

    const mensajeFormulario =
        document.getElementById("mensajeFormularioIncidente");

    const btnVerificar =
        document.getElementById("btnVerificarPlaca");

    const btnEnviar =
        document.getElementById("btnEnviarIncidente");

    /*
     * ==================================================
     * VERIFICAR ELEMENTOS NECESARIOS
     * ==================================================
     */

    const elementosRequeridos = [

        modoVehiculo,
        seccionPropio,
        seccionOtro,
        idVehiculo,
        placa,
        codigoChasis,
        datosVehiculoNuevo,
        marca,
        modelo,
        anio,
        tipoIncidente,
        detalles,
        otrasSenas,
        contador,
        telefono,
        mensajePlaca,
        mensajeFormulario,
        btnVerificar,
        btnEnviar

    ];

    if (elementosRequeridos.some(elemento => !elemento)) {

        console.error(
            "FORMULARIO DE INCIDENTES INCOMPLETO."
        );

        formulario.addEventListener("submit", evento => {

            evento.preventDefault();

            window.alert(
                "El formulario no está disponible correctamente. "
                + "Recarga la página."
            );

        });

        return;

    }

    const contenidoOriginalBoton =
        btnEnviar.innerHTML;

    const contenidoOriginalVerificar =
        btnVerificar.innerHTML;

    /*
     * ==================================================
     * RUTAS DEL CONTROLADOR SPRING BOOT
     * ==================================================
     */

    const urlMarcas =
        formulario.dataset.urlMarcas;

    const urlModelos =
        formulario.dataset.urlModelos;

    const urlAnios =
        formulario.dataset.urlAnios;

    const urlValidarPlaca =
        formulario.dataset.urlValidarPlaca;

    /*
     * ==================================================
     * VARIABLES DE CONTROL
     * ==================================================
     */

    let placaVerificada = null;

    let placaExistente = false;

    let marcasCargadas = false;

    let enviando = false;

    let verificando = false;

    let versionPlaca = 0;

    let versionModelos = 0;

    let versionAnios = 0;

    let solicitudMarcas = null;

    let controladorPlaca = null;

    let controladorModelos = null;

    let controladorAnios = null;

    /*
     * ==================================================
     * MENSAJES DEL FORMULARIO
     * ==================================================
     */

    function mostrarError(mensaje) {

        mensajeFormulario.textContent = mensaje;

        mensajeFormulario.hidden = false;

        mensajeFormulario.scrollIntoView({

            behavior: "smooth",

            block: "nearest"

        });

    }

    function limpiarError() {

        mensajeFormulario.textContent = "";

        mensajeFormulario.hidden = true;

    }

    function mostrarMensajePlaca(mensaje, tipo) {

        mensajePlaca.className =
            "portal-wide alert alert-" + tipo;

        mensajePlaca.textContent = mensaje;

        mensajePlaca.hidden = false;

    }

    function limpiarMensajePlaca() {

        mensajePlaca.textContent = "";

        mensajePlaca.hidden = true;

    }

    /*
     * ==================================================
     * NORMALIZAR PLACA
     * ==================================================
     */

    function normalizarPlaca(valor) {

        return String(valor || "")
            .trim()
            .toUpperCase();

    }

    /*
     * ==================================================
     * ADMINISTRACION DE SELECTORES
     * ==================================================
     */

    function limpiarSelect(select, mensaje) {

        select.replaceChildren();

        const opcion =
            document.createElement("option");

        opcion.value = "";

        opcion.textContent = mensaje;

        select.appendChild(opcion);

    }

    function cargarOpciones(select, datos, mensaje) {

        if (!Array.isArray(datos)) {

            throw new Error(
                "El catálogo recibido no es válido."
            );

        }

        limpiarSelect(
            select,
            mensaje
        );

        const identificadores = new Set();

        datos.forEach(dato => {

            if (!dato
                || dato.id === null
                || dato.id === undefined) {

                return;

            }

            const identificador =
                String(dato.id);

            if (identificadores.has(identificador)) {

                return;

            }

            identificadores.add(identificador);

            const opcion =
                document.createElement("option");

            opcion.value = identificador;

            opcion.textContent =
                String(dato.nombre || "Sin nombre");

            select.appendChild(opcion);

        });

    }

    /*
     * ==================================================
     * CONSULTAR INFORMACION DEL SERVIDOR
     * ==================================================
     */

    async function consultarJson(
        url,
        parametros = {},
        signal = undefined
    ) {

        if (!url) {

            throw new Error(
                "No se configuró la ruta del controlador."
            );

        }

        const destino =
            new URL(url, window.location.origin);

        if (destino.origin !== window.location.origin) {

            throw new Error(
                "La ruta del controlador no es válida."
            );

        }

        Object.entries(parametros)
            .forEach(([nombre, valor]) => {

                destino.searchParams.set(
                    nombre,
                    String(valor)
                );

            });

        const respuesta =
            await fetch(destino.toString(), {

                method: "GET",

                credentials: "same-origin",

                cache: "no-store",

                signal: signal,

                headers: {

                    "Accept": "application/json"

                }

            });

        if (respuesta.status === 401
            || respuesta.status === 403
            || respuesta.redirected) {

            throw new Error(
                "No tienes acceso a esta consulta "
                + "o tu sesión ha expirado."
            );

        }

        if (!respuesta.ok) {

            throw new Error(
                "Error del servidor: "
                + respuesta.status
            );

        }

        const tipoContenido =
            respuesta.headers.get("content-type") || "";

        if (!tipoContenido.includes("application/json")) {

            throw new Error(
                "La respuesta del servidor no es válida."
            );

        }

        return await respuesta.json();

    }

    /*
     * ==================================================
     * CANCELAR CONSULTAS ANTERIORES
     * ==================================================
     */

    function cancelarConsultaPlaca() {

        ++versionPlaca;

        controladorPlaca?.abort();

        controladorPlaca = null;

        verificando = false;

        btnVerificar.innerHTML =
            contenidoOriginalVerificar;

        btnVerificar.disabled =
            modoVehiculo.value !== "OTRO";

    }

    function cancelarConsultaModelos() {

        ++versionModelos;

        controladorModelos?.abort();

        controladorModelos = null;

    }

    function cancelarConsultaAnios() {

        ++versionAnios;

        controladorAnios?.abort();

        controladorAnios = null;

    }

    /*
     * ==================================================
     * CARGAR MARCAS
     * ==================================================
     */

    async function cargarMarcas() {

        if (marcasCargadas) {

            return;

        }

        if (solicitudMarcas) {

            return solicitudMarcas;

        }

        marca.disabled = true;

        limpiarSelect(
            marca,
            "Cargando marcas..."
        );

        solicitudMarcas = (async () => {

            try {

                const registros =
                    await consultarJson(urlMarcas);

                cargarOpciones(
                    marca,
                    registros,
                    "Selecciona la marca"
                );

                if (marca.options.length <= 1) {

                    throw new Error(
                        "No hay marcas disponibles."
                    );

                }

                marcasCargadas = true;

            } catch (error) {

                marcasCargadas = false;

                console.error(
                    "ERROR AL CARGAR MARCAS:",
                    error
                );

                limpiarSelect(
                    marca,
                    "No fue posible cargar las marcas"
                );

                throw error;

            } finally {

                marca.disabled =
                    modoVehiculo.value !== "OTRO"
                    || datosVehiculoNuevo.hidden
                    || placaExistente
                    || !marcasCargadas;

                solicitudMarcas = null;

            }

        })();

        return solicitudMarcas;

    }

    /*
     * ==================================================
     * CARGAR MODELOS SEGUN LA MARCA
     * ==================================================
     */

    async function cargarModelos() {

        cancelarConsultaModelos();

        cancelarConsultaAnios();

        const versionActual =
            versionModelos;

        const marcaSeleccionada =
            marca.value;

        limpiarSelect(
            modelo,
            "Selecciona el modelo"
        );

        limpiarSelect(
            anio,
            "Selecciona el modelo primero"
        );

        modelo.disabled = true;

        anio.disabled = true;

        if (!marcaSeleccionada
            || modoVehiculo.value !== "OTRO"
            || datosVehiculoNuevo.hidden
            || placaExistente) {

            return;

        }

        limpiarError();

        limpiarSelect(
            modelo,
            "Cargando modelos..."
        );

        const controlador =
            new AbortController();

        controladorModelos =
            controlador;

        try {

            const registros =
                await consultarJson(
                    urlModelos,
                    {
                        idMarca: marcaSeleccionada
                    },
                    controlador.signal
                );

            if (versionActual !== versionModelos
                || marca.value !== marcaSeleccionada
                || modoVehiculo.value !== "OTRO"
                || placaExistente
                || datosVehiculoNuevo.hidden) {

                return;

            }

            cargarOpciones(
                modelo,
                registros,
                "Selecciona el modelo"
            );

            modelo.disabled =
                modelo.options.length <= 1;

            if (modelo.disabled) {

                mostrarError(
                    "No hay modelos disponibles "
                    + "para la marca seleccionada."
                );

            }

        } catch (error) {

            if (error.name === "AbortError"
                || versionActual !== versionModelos) {

                return;

            }

            console.error(
                "ERROR AL CARGAR MODELOS:",
                error
            );

            limpiarSelect(
                modelo,
                "No fue posible cargar los modelos"
            );

            modelo.disabled = true;

            mostrarError(
                "No fue posible cargar los modelos. "
                + "Selecciona nuevamente la marca."
            );

        } finally {

            if (controladorModelos === controlador) {

                controladorModelos = null;

            }

        }

    }

    /*
     * ==================================================
     * CARGAR AÑOS SEGUN EL MODELO
     * ==================================================
     */

    async function cargarAnios() {

        cancelarConsultaAnios();

        const versionActual =
            versionAnios;

        const modeloSeleccionado =
            modelo.value;

        limpiarSelect(
            anio,
            "Selecciona el año"
        );

        anio.disabled = true;

        if (!modeloSeleccionado
            || modoVehiculo.value !== "OTRO"
            || datosVehiculoNuevo.hidden
            || placaExistente) {

            return;

        }

        limpiarError();

        limpiarSelect(
            anio,
            "Cargando años..."
        );

        const controlador =
            new AbortController();

        controladorAnios =
            controlador;

        try {

            const registros =
                await consultarJson(
                    urlAnios,
                    {
                        idModelo: modeloSeleccionado
                    },
                    controlador.signal
                );

            if (versionActual !== versionAnios
                || modelo.value !== modeloSeleccionado
                || modoVehiculo.value !== "OTRO"
                || placaExistente
                || datosVehiculoNuevo.hidden) {

                return;

            }

            cargarOpciones(
                anio,
                registros,
                "Selecciona el año"
            );

            anio.disabled =
                anio.options.length <= 1;

            if (anio.disabled) {

                mostrarError(
                    "No hay años disponibles "
                    + "para el modelo seleccionado."
                );

            }

        } catch (error) {

            if (error.name === "AbortError"
                || versionActual !== versionAnios) {

                return;

            }

            console.error(
                "ERROR AL CARGAR AÑOS:",
                error
            );

            limpiarSelect(
                anio,
                "No fue posible cargar los años"
            );

            anio.disabled = true;

            mostrarError(
                "No fue posible cargar los años. "
                + "Selecciona nuevamente el modelo."
            );

        } finally {

            if (controladorAnios === controlador) {

                controladorAnios = null;

            }

        }

    }

    /*
     * ==================================================
     * MOSTRAR DATOS DEL VEHICULO NUEVO
     * ==================================================
     */

    function mostrarDatosVehiculoNuevo(mostrar) {

        datosVehiculoNuevo.hidden = !mostrar;

        marca.required = mostrar;

        modelo.required = mostrar;

        anio.required = mostrar;

        marca.disabled =
            !mostrar || !marcasCargadas;

        modelo.disabled =
            !mostrar
            || !marca.value
            || modelo.options.length <= 1;

        anio.disabled =
            !mostrar
            || !modelo.value
            || anio.options.length <= 1;

        codigoChasis.disabled = !mostrar;

        if (!mostrar) {

            cancelarConsultaModelos();

            cancelarConsultaAnios();

        }

    }

    /*
     * ==================================================
     * LIMPIAR DATOS DE VEHICULO NUEVO
     * ==================================================
     */

    function limpiarDatosVehiculoNuevo() {

        marca.value = "";

        codigoChasis.value = "";

        limpiarSelect(
            modelo,
            "Selecciona la marca primero"
        );

        limpiarSelect(
            anio,
            "Selecciona el modelo primero"
        );

        modelo.disabled = true;

        anio.disabled = true;

    }

    /*
     * ==================================================
     * CAMBIAR MODO DE VEHICULO
     * ==================================================
     */

    function cambiarModoVehiculo() {

        limpiarError();

        limpiarMensajePlaca();

        cancelarConsultaPlaca();

        cancelarConsultaModelos();

        cancelarConsultaAnios();

        placaVerificada = null;

        placaExistente = false;

        const esPropio =
            modoVehiculo.value === "PROPIO";

        seccionPropio.hidden = !esPropio;

        seccionOtro.hidden = esPropio;

        idVehiculo.disabled = !esPropio;

        idVehiculo.required = esPropio;

        placa.disabled = esPropio;

        placa.required = !esPropio;

        btnVerificar.disabled =
            modoVehiculo.value !== "OTRO";

        mostrarDatosVehiculoNuevo(false);

        limpiarDatosVehiculoNuevo();

    }

    /*
     * ==================================================
     * VALIDAR FORMATO DE PLACA
     * ==================================================
     */

    function formatoPlacaValido(valor) {

        return valor.length > 0
            && valor.length <= 10
            && /^[A-Z0-9][A-Z0-9 -]*$/.test(valor);

    }

    /*
     * ==================================================
     * VERIFICAR PLACA DEL VEHICULO
     * ==================================================
     */

    async function verificarPlaca() {

        limpiarError();

        if (verificando) {

            return false;

        }

        if (modoVehiculo.value !== "OTRO") {

            return true;

        }

        const valor =
            normalizarPlaca(placa.value);

        placa.value = valor;

        if (!valor) {

            mostrarMensajePlaca(
                "Debes ingresar la placa del vehículo.",
                "danger"
            );

            placa.focus();

            return false;

        }

        if (valor.length > 10) {

            mostrarMensajePlaca(
                "La placa admite un máximo "
                + "de 10 caracteres.",
                "danger"
            );

            placa.focus();

            return false;

        }

        if (!formatoPlacaValido(valor)) {

            mostrarMensajePlaca(
                "La placa contiene caracteres no válidos.",
                "danger"
            );

            placa.focus();

            return false;

        }

        /*
         * EVITAR REPETIR UNA CONSULTA
         * QUE YA FUE COMPLETADA.
         */

        if (placaVerificada === valor) {

            return true;

        }

        cancelarConsultaPlaca();

        const versionActual =
            versionPlaca;

        const controlador =
            new AbortController();

        controladorPlaca =
            controlador;

        verificando = true;

        btnVerificar.disabled = true;

        btnVerificar.innerHTML =
            '<i class="bi bi-hourglass-split"></i> '
            + 'Verificando...';

        placaVerificada = null;

        mostrarMensajePlaca(
            "Verificando la placa...",
            "info"
        );

        try {

            const respuesta =
                await consultarJson(
                    urlValidarPlaca,
                    {
                        placa: valor
                    },
                    controlador.signal
                );

            /*
             * IGNORAR RESPUESTAS ANTERIORES
             * SI EL CLIENTE CAMBIO LA PLACA.
             */

            if (versionActual !== versionPlaca
                || normalizarPlaca(placa.value) !== valor
                || modoVehiculo.value !== "OTRO") {

                return false;

            }

            if (!respuesta
                || typeof respuesta.duplicada !== "boolean") {

                throw new Error(
                    "La respuesta de validación "
                    + "de placa no es válida."
                );

            }

            placaExistente =
                respuesta.duplicada;

            /*
             * VEHICULO YA ATENDIDO EN OTRO INCIDENTE
             */

            if (placaExistente && respuesta.enProceso === true) {

                mostrarDatosVehiculoNuevo(false);

                limpiarDatosVehiculoNuevo();

                mostrarMensajePlaca(
                    "Este vehículo ya está siendo atendido "
                    + "en otro incidente en proceso.",
                    "danger"
                );

                return false;

            }

            /*
             * VEHICULO EXISTENTE
             *
             * NO SE MODIFICA SU PROPIETARIO.
             * NO SE MUESTRAN DATOS PRIVADOS.
             */

            if (placaExistente) {

                mostrarDatosVehiculoNuevo(false);

                limpiarDatosVehiculoNuevo();

                mostrarMensajePlaca(
                    "Puedes continuar con el reporte "
                    + "utilizando esta placa.",
                    "success"
                );

            } else {

                /*
                 * VEHICULO NO REGISTRADO
                 */

                mostrarDatosVehiculoNuevo(true);

                mostrarMensajePlaca(
                    "Completa la marca, modelo y año "
                    + "del vehículo para continuar.",
                    "info"
                );

                await cargarMarcas();

            }

            /*
             * VERIFICAR NUEVAMENTE DESPUES
             * DE CARGAR LOS CATALOGOS.
             */

            if (versionActual !== versionPlaca
                || normalizarPlaca(placa.value) !== valor
                || modoVehiculo.value !== "OTRO") {

                return false;

            }

            placaVerificada = valor;

            return true;

        } catch (error) {

            if (error.name === "AbortError"
                || versionActual !== versionPlaca) {

                return false;

            }

            console.error(
                "ERROR AL VERIFICAR PLACA:",
                error
            );

            placaVerificada = null;

            placaExistente = false;

            mostrarDatosVehiculoNuevo(false);

            mostrarMensajePlaca(
                "No fue posible verificar la placa "
                + "o cargar los datos del vehículo. "
                + "Inténtalo nuevamente.",
                "danger"
            );

            return false;

        } finally {

            if (controladorPlaca === controlador) {

                controladorPlaca = null;

                verificando = false;

                btnVerificar.innerHTML =
                    contenidoOriginalVerificar;

                btnVerificar.disabled =
                    modoVehiculo.value !== "OTRO";

            }

        }

    }

    /*
     * ==================================================
     * EVENTOS DEL VEHICULO
     * ==================================================
     */

    modoVehiculo.addEventListener(
        "change",
        cambiarModoVehiculo
    );

    placa.addEventListener("input", () => {

        placa.value =
            placa.value.toUpperCase();

        cancelarConsultaPlaca();

        placaVerificada = null;

        placaExistente = false;

        limpiarMensajePlaca();

        limpiarError();

        mostrarDatosVehiculoNuevo(false);

        limpiarDatosVehiculoNuevo();

    });

    placa.addEventListener("blur", () => {

        placa.value =
            normalizarPlaca(placa.value);

    });

    btnVerificar.addEventListener(
        "click",
        verificarPlaca
    );

    marca.addEventListener(
        "change",
        cargarModelos
    );

    modelo.addEventListener(
        "change",
        cargarAnios
    );

    codigoChasis.addEventListener("input", () => {

        codigoChasis.value =
            codigoChasis.value.toUpperCase();

    });

    /*
     * ==================================================
     * CONTADOR DE CARACTERES
     * ==================================================
     */

    function actualizarContador() {

        contador.textContent =
            detalles.value.length
            + " / 500 caracteres";

    }

    detalles.addEventListener(
        "input",
        actualizarContador
    );

    /*
     * ==================================================
     * VALIDAR TELEFONO
     * ==================================================
     */

    telefono.addEventListener("input", () => {

        telefono.value =
            telefono.value
                .replace(/[^0-9]/g, "")
                .slice(0, 8);

    });

    /*
     * ==================================================
     * RESTAURAR BOTON DE ENVIO
     * ==================================================
     */

    function restaurarBoton() {

        enviando = false;

        btnEnviar.disabled = false;

        btnEnviar.innerHTML =
            contenidoOriginalBoton;

    }

    /*
     * ==================================================
     * VALIDAR UBICACION
     * ==================================================
     */

    function validarUbicacion() {

        const grupos =
            formulario.querySelectorAll("[data-location]");

        if (grupos.length === 0) {

            mostrarError(
                "No fue posible encontrar "
                + "los campos de ubicación."
            );

            return false;

        }

        for (const grupo of grupos) {

            const provincia =
                grupo.querySelector("[data-province]");

            const canton =
                grupo.querySelector("[data-canton]");

            const distrito =
                grupo.querySelector("[data-district]");

            if (!provincia || !canton || !distrito) {

                mostrarError(
                    "La información de ubicación "
                    + "está incompleta."
                );

                return false;

            }

            if (!provincia.value || provincia.disabled) {

                mostrarError(
                    "Selecciona la provincia."
                );

                provincia.focus();

                return false;

            }

            if (!canton.value || canton.disabled) {

                mostrarError(
                    "Selecciona el cantón."
                );

                canton.focus();

                return false;

            }

            if (!distrito.value || distrito.disabled) {

                mostrarError(
                    "Selecciona el distrito."
                );

                distrito.focus();

                return false;

            }

            const opcionProvincia =
                provincia.selectedOptions[0];

            const opcionCanton =
                canton.selectedOptions[0];

            const opcionDistrito =
                distrito.selectedOptions[0];

            if (!opcionProvincia
                || opcionProvincia.disabled) {

                mostrarError(
                    "Selecciona una provincia válida."
                );

                return false;

            }

            if (!opcionCanton
                || opcionCanton.disabled
                || opcionCanton.dataset.parent
                !== provincia.value) {

                mostrarError(
                    "El cantón no corresponde "
                    + "a la provincia seleccionada."
                );

                return false;

            }

            if (!opcionDistrito
                || opcionDistrito.disabled
                || opcionDistrito.dataset.parent
                !== canton.value) {

                mostrarError(
                    "El distrito no corresponde "
                    + "al cantón seleccionado."
                );

                return false;

            }

        }

        return true;

    }

    /*
     * ==================================================
     * VALIDAR INFORMACION DEL VEHICULO
     * ==================================================
     */

    async function validarVehiculo() {

        /*
         * VEHICULO PROPIO
         */

        if (modoVehiculo.value === "PROPIO") {

            if (!idVehiculo.value
                || idVehiculo.disabled) {

                mostrarError(
                    "Selecciona uno de tus vehículos."
                );

                idVehiculo.focus();

                return false;

            }

            const opcion =
                idVehiculo.selectedOptions[0];

            if (!opcion || opcion.disabled) {

                mostrarError(
                    "Selecciona un vehículo válido."
                );

                return false;

            }

            return true;

        }

        /*
         * VALIDAR MODO DE VEHICULO
         */

        if (modoVehiculo.value !== "OTRO") {

            mostrarError(
                "Selecciona una opción válida de vehículo."
            );

            return false;

        }

        const valor =
            normalizarPlaca(placa.value);

        placa.value = valor;

        if (!formatoPlacaValido(valor)) {

            mostrarError(
                "Ingresa una placa válida del vehículo."
            );

            placa.focus();

            return false;

        }

        /*
         * VERIFICAR AUTOMATICAMENTE
         * SI TODAVIA NO SE HA VERIFICADO.
         */

        if (placaVerificada !== valor) {

            const resultado =
                await verificarPlaca();

            if (!resultado) {

                return false;

            }

        }

        /*
         * VERIFICAR QUE NO CAMBIO EL VEHICULO
         * DURANTE LA CONSULTA.
         */

        if (modoVehiculo.value !== "OTRO"
            || normalizarPlaca(placa.value)
            !== placaVerificada) {

            mostrarError(
                "Los datos del vehículo cambiaron. "
                + "Verifica nuevamente la placa."
            );

            return false;

        }

        /*
         * VEHICULO NUEVO
         */

        if (!placaExistente) {

            if (!marca.value
                || marca.disabled) {

                mostrarError(
                    "Selecciona la marca del vehículo."
                );

                marca.focus();

                return false;

            }

            if (!modelo.value
                || modelo.disabled) {

                mostrarError(
                    "Selecciona el modelo del vehículo."
                );

                modelo.focus();

                return false;

            }

            if (!anio.value
                || anio.disabled) {

                mostrarError(
                    "Selecciona el año del vehículo."
                );

                anio.focus();

                return false;

            }

            codigoChasis.value =
                codigoChasis.value
                    .trim()
                    .toUpperCase();

        }

        return true;

    }

    /*
     * ==================================================
     * VALIDAR TIPO DE INCIDENTE
     * ==================================================
     */

    function validarTipoIncidente() {

        if (!tipoIncidente.value
            || tipoIncidente.disabled) {

            mostrarError(
                "Selecciona el tipo de incidente."
            );

            tipoIncidente.focus();

            return false;

        }

        const opcion =
            tipoIncidente.selectedOptions[0];

        if (!opcion || opcion.disabled) {

            mostrarError(
                "Selecciona un tipo de incidente válido."
            );

            return false;

        }

        return true;

    }

    /*
     * ==================================================
     * VALIDAR DESCRIPCION DEL INCIDENTE
     * ==================================================
     */

    function validarDescripcion() {

        const descripcion =
            detalles.value.trim();

        if (!descripcion) {

            mostrarError(
                "Describe qué ocurrió con el vehículo."
            );

            detalles.focus();

            return false;

        }

        if (descripcion.length > 500) {

            mostrarError(
                "La descripción admite un máximo "
                + "de 500 caracteres."
            );

            detalles.focus();

            return false;

        }

        detalles.value = descripcion;

        actualizarContador();

        return true;

    }

    /*
     * ==================================================
     * VALIDAR OTRAS SEÑAS
     * ==================================================
     */

    function validarOtrasSenas() {

        const valor =
            otrasSenas.value.trim();

        if (!valor) {

            mostrarError(
                "Indica las señas de ubicación "
                + "del vehículo."
            );

            otrasSenas.focus();

            return false;

        }

        if (valor.length > 200) {

            mostrarError(
                "Las otras señas admiten un máximo "
                + "de 200 caracteres."
            );

            otrasSenas.focus();

            return false;

        }

        otrasSenas.value = valor;

        return true;

    }

    /*
     * ==================================================
     * VALIDAR DATOS DE CONTACTO
     * ==================================================
     */

    function validarContacto() {

        const nombre =
            formulario.elements.namedItem(
                "nombreContacto"
            );

        const primerApellido =
            formulario.elements.namedItem(
                "primerApellidoContacto"
            );

        const segundoApellido =
            formulario.elements.namedItem(
                "segundoApellidoContacto"
            );

        const correo =
            formulario.elements.namedItem(
                "correo"
            );

        /*
         * VALIDAR NOMBRE
         */

        if (!nombre
            || !nombre.value.trim()
            || nombre.value.trim().length > 100) {

            mostrarError(
                "Indica un nombre de contacto válido."
            );

            nombre?.focus();

            return false;

        }

        nombre.value =
            nombre.value.trim();

        /*
         * VALIDAR PRIMER APELLIDO
         */

        if (primerApellido) {

            primerApellido.value =
                primerApellido.value.trim();

            if (primerApellido.value.length > 100) {

                mostrarError(
                    "El primer apellido admite "
                    + "un máximo de 100 caracteres."
                );

                primerApellido.focus();

                return false;

            }

        }

        /*
         * VALIDAR SEGUNDO APELLIDO
         */

        if (segundoApellido) {

            segundoApellido.value =
                segundoApellido.value.trim();

            if (segundoApellido.value.length > 100) {

                mostrarError(
                    "El segundo apellido admite "
                    + "un máximo de 100 caracteres."
                );

                segundoApellido.focus();

                return false;

            }

        }

        /*
         * VALIDAR TELEFONO
         */

        telefono.value =
            telefono.value.trim();

        if (!/^[0-9]{8}$/.test(telefono.value)) {

            mostrarError(
                "El teléfono debe contener 8 dígitos."
            );

            telefono.focus();

            return false;

        }

        /*
         * VALIDAR CORREO ELECTRONICO
         */

        if (correo) {

            correo.value =
                correo.value.trim();

            if (correo.value) {

                const correoValido =
                    /^[^@\s]+@[^@\s]+\.[^@\s]+$/
                        .test(correo.value);

                if (!correoValido
                    || correo.value.length > 150) {

                    mostrarError(
                        "Indica un correo electrónico válido."
                    );

                    correo.focus();

                    return false;

                }

            }

        }

        return true;

    }

    /*
     * ==================================================
     * ENVIAR FORMULARIO DE INCIDENTES
     * ==================================================
     */

    formulario.addEventListener(
        "submit",
        async evento => {

            evento.preventDefault();

            /*
             * PREVENIR ENVIOS DUPLICADOS
             */

            if (enviando) {

                return;

            }

            if (verificando) {

                mostrarError(
                    "Espera a que finalice "
                    + "la verificación de la placa."
                );

                return;

            }

            enviando = true;

            btnEnviar.disabled = true;

            limpiarError();

            let enviado = false;

            try {

                /*
                 * VALIDAR VEHICULO
                 */

                const vehiculoValido =
                    await validarVehiculo();

                if (!vehiculoValido) {

                    return;

                }

                /*
                 * EVITAR ENVIAR SI EL CLIENTE
                 * CERRO EL FORMULARIO DURANTE
                 * UNA CONSULTA ASINCRONA.
                 */

                if (modal && modal.hidden) {

                    return;

                }

                /*
                 * VALIDAR TIPO DE INCIDENTE
                 */

                if (!validarTipoIncidente()) {

                    return;

                }

                /*
                 * VALIDAR DESCRIPCION
                 */

                if (!validarDescripcion()) {

                    return;

                }

                /*
                 * VALIDAR UBICACION
                 */

                if (!validarUbicacion()) {

                    return;

                }

                /*
                 * VALIDAR OTRAS SEÑAS
                 */

                if (!validarOtrasSenas()) {

                    return;

                }

                /*
                 * VALIDAR CONTACTO
                 */

                if (!validarContacto()) {

                    return;

                }

                /*
                 * VALIDAR RESTRICCIONES HTML
                 */

                if (!formulario.checkValidity()) {

                    formulario.reportValidity();

                    return;

                }

                /*
                 * CONFIRMAR REPORTE
                 */

                const confirmado =
                    window.confirm(

                        "¿Deseas registrar esta solicitud "
                        + "de asistencia vial?\n\n"
                        + "El personal de Rescate Vial CR "
                        + "revisará tu incidente y registrará "
                        + "los servicios correspondientes."

                    );

                if (!confirmado) {

                    return;

                }

                /*
                 * MOSTRAR ESTADO DE ENVIO
                 */

                btnEnviar.innerHTML =

                    '<i class="bi bi-hourglass-split"></i> '
                    + 'Enviando reporte...';

                btnEnviar.disabled = true;

                /*
                 * ENVIAR AL CONTROLADOR SPRING BOOT
                 *
                 * POST /cliente/incidentes
                 *
                 * SE CONSERVAN LOS CAMPOS HABILITADOS
                 * Y EL TOKEN CSRF DEL FORMULARIO.
                 */

                HTMLFormElement.prototype.submit.call(
                    formulario
                );

                enviado = true;

            } catch (error) {

                console.error(
                    "ERROR AL PREPARAR INCIDENTE:",
                    error
                );

                mostrarError(
                    "No fue posible preparar el reporte. "
                    + "Inténtalo nuevamente."
                );

            } finally {

                if (!enviado) {

                    restaurarBoton();

                }

            }

        }
    );

    /*
     * ==================================================
     * RESTAURAR PAGINA DESDE EL HISTORIAL
     * ==================================================
     */

    window.addEventListener("pageshow", evento => {

        if (!evento.persisted) {

            return;

        }

        restaurarBoton();

        cancelarConsultaPlaca();

        cancelarConsultaModelos();

        cancelarConsultaAnios();

        cambiarModoVehiculo();

        actualizarContador();

        gruposUbicacion.forEach(inicializar => {

            inicializar();

        });

    });

    /*
     * ==================================================
     * INICIALIZAR FORMULARIO
     * ==================================================
     */

    cambiarModoVehiculo();

    actualizarContador();

    /*
     * ==================================================
     * ABRIR MODAL AUTOMATICAMENTE
     * CUANDO EL CONTROLADOR LO SOLICITE.
     * ==================================================
     */

    const parametros =
        new URLSearchParams(window.location.search);

    if (parametros.has("abrirIncidente")) {

        abrirModal();

    }

});