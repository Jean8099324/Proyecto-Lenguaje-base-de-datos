/*
 * PROYECTO: RESCATE VIAL CR
 *
 * DESCRIPCION:
 * ADMINISTRACION DE LA INTERFAZ
 * DEL MODULO DE VEHICULOS.
 *
 * FUNCIONALIDADES:
 *
 * - MENU LATERAL.
 * - BUSQUEDA DE VEHICULOS.
 * - VALIDACION DE PLACAS DUPLICADAS.
 * - FILTRADO DE MODELOS POR MARCA.
 * - SELECCION INDEPENDIENTE DE ANIOS.
 *
 * EL MODELO DEPENDE DE LA MARCA.
 * EL ANIO ES UN CATALOGO INDEPENDIENTE.
 */

document.addEventListener("DOMContentLoaded", () => {

    // ==================================================
    // MENU LATERAL
    // ==================================================

    const sidebar = document.getElementById("sidebar");

    const overlay = document.getElementById("sidebarOverlay");

    const cerrar = () => {

        sidebar?.classList.remove("open");

        overlay?.classList.remove("show");

    };

    document.getElementById("menuButton")
        ?.addEventListener("click", () => {

            sidebar?.classList.add("open");

            overlay?.classList.add("show");

        });

    document.getElementById("closeSidebar")
        ?.addEventListener("click", cerrar);

    overlay?.addEventListener("click", cerrar);

    // ==================================================
    // BUSQUEDA DE VEHICULOS
    // ==================================================

    const buscar = document.getElementById("buscarVehiculo");

    const filas = [
        ...document.querySelectorAll("#tablaVehiculos tr")
    ].filter(f => f.cells.length === 8);

    const cantidad = document.getElementById("cantidadVisible");

    buscar?.addEventListener("input", () => {

        let total = 0;

        const texto = buscar.value.trim().toLowerCase();

        filas.forEach(fila => {

            const coincide = fila.textContent
                .toLowerCase()
                .includes(texto);

            fila.hidden = !coincide;

            if (coincide) {

                total++;

            }

        });

        if (cantidad) {

            cantidad.textContent = String(total);

        }

    });

    // ==================================================
    // VALIDACION DE PLACAS DUPLICADAS
    // ==================================================

    const placa = document.getElementById("placa");

    const placaDuplicada = document.getElementById(
        "placaDuplicada"
    );

    const formularioVehiculo = placa?.form;

    const idVehiculo = document.getElementById("id");

    if (placa && placaDuplicada && formularioVehiculo) {

        let temporizador;

        let solicitud;

        let version = 0;

        let duplicada = false;

        let verificando = false;

        let envioPendiente = false;

        // ==============================================
        // NORMALIZAR PLACA
        // ==============================================

        const normalizarPlaca = valor => valor

            .replace(/[^a-z0-9]/gi, "")

            .toUpperCase();

        // ==============================================
        // VERIFICAR PLACA EN EL SERVIDOR
        // ==============================================

        const verificarPlaca = async (
            valor,
            versionActual
        ) => {

            solicitud = new AbortController();

            const parametros = new URLSearchParams({

                placa: valor

            });

            /*
             * EXCLUIR EL VEHICULO ACTUAL
             * CUANDO SE ESTA MODIFICANDO.
             */

            if (idVehiculo?.value) {

                parametros.set(
                    "id",
                    idVehiculo.value
                );

            }

            try {

                const endpoint =

                    formularioVehiculo.dataset.plateCheckUrl

                    || "/vehiculos/validar-placa";

                const respuesta = await fetch(

                    `${endpoint}?${parametros}`,

                    {

                        headers: {

                            Accept: "application/json"

                        },

                        signal: solicitud.signal,

                        cache: "no-store"

                    }

                );

                if (!respuesta.ok) {

                    throw new Error(

                        "No se pudo verificar la placa."

                    );

                }

                const resultado = await respuesta.json();

                /*
                 * EVITAR QUE UNA RESPUESTA ANTERIOR
                 * MODIFIQUE UNA PLACA NUEVA.
                 */

                if (

                    versionActual !== version

                    || normalizarPlaca(placa.value) !== valor

                ) {

                    return;

                }

                duplicada = resultado.duplicada === true;

                placaDuplicada.hidden = !duplicada;

                placa.setCustomValidity(

                    duplicada

                        ? "La placa ya está registrada."

                        : ""

                );

            } catch (error) {

                if (

                    error.name !== "AbortError"

                    && versionActual === version

                ) {

                    /*
                     * EL SERVIDOR VUELVE A VALIDAR
                     * LA PLACA AL GUARDAR.
                     */

                    console.error(error);

                }

            } finally {

                if (versionActual === version) {

                    verificando = false;

                    if (envioPendiente) {

                        envioPendiente = false;

                        if (duplicada) {

                            placa.reportValidity();

                        } else {

                            formularioVehiculo.requestSubmit();

                        }

                    }

                }

            }

        };

        // ==============================================
        // DETECTAR CAMBIOS EN LA PLACA
        // ==============================================

        placa.addEventListener("input", () => {

            const valor = normalizarPlaca(placa.value);

            clearTimeout(temporizador);

            solicitud?.abort();

            version++;

            duplicada = false;

            placa.setCustomValidity("");

            placaDuplicada.hidden = true;

            if (!valor) {

                verificando = false;

                envioPendiente = false;

                return;

            }

            verificando = true;

            const versionActual = version;

            temporizador = setTimeout(

                () => verificarPlaca(

                    valor,

                    versionActual

                ),

                400

            );

        });

        // ==============================================
        // VALIDAR ANTES DE ENVIAR EL FORMULARIO
        // ==============================================

        formularioVehiculo.addEventListener(

            "submit",

            event => {

                if (duplicada) {

                    event.preventDefault();

                    placa.reportValidity();

                } else if (verificando) {

                    event.preventDefault();

                    envioPendiente = true;

                }

            }

        );

    }

    // ==================================================
    // CATALOGOS DE VEHICULOS
    // ==================================================

    const marca = document.getElementById("idMarca");

    const modelo = document.getElementById("idModelo");

    const anio = document.getElementById("idAnio");

    /*
     * SI LA PAGINA NO CONTIENE EL FORMULARIO
     * DE VEHICULOS, NO SE EJECUTAN LOS FILTROS.
     */

    if (!marca || !modelo || !anio) {

        return;

    }

    // ==================================================
    // FILTRAR MODELOS POR MARCA
    // ==================================================

    /*
     * LOS MODELOS TIENEN UNA RELACION
     * DIRECTA CON LAS MARCAS.
     *
     * SE UTILIZA DATA-PADRE PARA IDENTIFICAR
     * LA MARCA A LA QUE PERTENECE CADA MODELO.
     */

    function filtrarModelos() {

        const idMarca = marca.value;

        let modeloValido = false;

        [...modelo.options].forEach(opcion => {

            /*
             * CONSERVAR LA OPCION INICIAL.
             */

            if (!opcion.value) {

                opcion.hidden = false;

                opcion.disabled = false;

                return;

            }

            /*
             * VALIDAR QUE EL MODELO
             * PERTENEZCA A LA MARCA.
             */

            const coincide =

                !!idMarca

                && opcion.dataset.padre === idMarca;

            opcion.hidden = !coincide;

            opcion.disabled = !coincide;

            /*
             * CONSERVAR EL MODELO SELECCIONADO
             * SI CORRESPONDE A LA MARCA.
             */

            if (

                coincide

                && modelo.value === opcion.value

            ) {

                modeloValido = true;

            }

        });

        /*
         * LIMPIAR EL MODELO SI NO
         * CORRESPONDE A LA MARCA.
         */

        if (!modeloValido) {

            modelo.value = "";

        }

        /*
         * DESHABILITAR MODELOS HASTA
         * QUE SE SELECCIONE UNA MARCA.
         */

        modelo.disabled = !idMarca;

    }

    // ==================================================
    // HABILITAR CATALOGO DE ANIOS
    // ==================================================

    /*
     * LOS ANIOS SON INDEPENDIENTES
     * DE LAS MARCAS Y LOS MODELOS.
     *
     * NO SE UTILIZA DATA-PADRE.
     *
     * LOS ANIOS ACTIVOS SON CARGADOS
     * DESDE ORACLE MEDIANTE THYMELEAF.
     *
     * SE CONSERVA EL ANIO SELECCIONADO
     * AL MODIFICAR UN VEHICULO.
     */

    function habilitarAnios() {

        [...anio.options].forEach(opcion => {

            opcion.hidden = false;

            opcion.disabled = false;

        });

        /*
         * EL CATALOGO DE ANIOS PERMANECE
         * DISPONIBLE INDEPENDIENTEMENTE
         * DE LA MARCA Y DEL MODELO.
         */

        anio.disabled = false;

    }

    // ==================================================
    // ACTUALIZAR CATALOGOS
    // ==================================================

    function actualizar() {

        filtrarModelos();

        habilitarAnios();

    }

    // ==================================================
    // DETECTAR CAMBIO DE MARCA
    // ==================================================

    marca.addEventListener("change", () => {

        /*
         * LIMPIAR EL MODELO ANTERIOR
         * PORQUE DEPENDE DE LA MARCA.
         */

        modelo.value = "";

        /*
         * NO LIMPIAR EL ANIO.
         *
         * EL ANIO NO DEPENDE DE LA MARCA.
         */

        actualizar();

    });

    // ==================================================
    // DETECTAR CAMBIO DE MODELO
    // ==================================================

    modelo.addEventListener("change", () => {

        /*
         * CONSERVAR EL ANIO SELECCIONADO.
         *
         * NO EXISTE UNA RELACION DIRECTA
         * ENTRE EL MODELO Y EL ANIO.
         */

        habilitarAnios();

    });

    // ==================================================
    // INICIALIZAR FORMULARIO
    // ==================================================

    actualizar();

});