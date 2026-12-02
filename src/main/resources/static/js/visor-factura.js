/*
 * VISOR DE FACTURAS
 *
 * DESCRIPCION:
 * CUALQUIER ENLACE CON EL ATRIBUTO data-visor-factura ABRE
 * EL PDF DE LA FACTURA EN UNA VENTANA APARTE, DENTRO DEL
 * VISOR DEL NAVEGADOR (DESDE AHI SE PUEDE DESCARGAR O IMPRIMIR).
 *
 * USO:
 *   <a href="/ruta/al/pdf" target="_blank" rel="noopener"
 *      data-visor-factura="ID_FACTURA">Ver factura</a>
 *
 * - CADA FACTURA REUTILIZA SU PROPIA VENTANA.
 * - SI EL NAVEGADOR BLOQUEA LA VENTANA EMERGENTE, EL ENLACE
 *   SIGUE FUNCIONANDO Y SE ABRE EN UNA PESTAÑA NUEVA.
 *
 * PROYECTO: RESCATE VIAL CR
 */

(function () {

    "use strict";

    function abrirVisor(enlace) {

        const ancho = Math.min(1000, window.screen.availWidth - 40);
        const alto = Math.min(1200, window.screen.availHeight - 40);
        const izquierda = Math.max(0, Math.round((window.screen.availWidth - ancho) / 2));
        const arriba = Math.max(0, Math.round((window.screen.availHeight - alto) / 2));

        const nombre = "visor-factura-" + (enlace.dataset.visorFactura || "documento");

        const caracteristicas = [
            "popup=yes",
            "width=" + ancho,
            "height=" + alto,
            "left=" + izquierda,
            "top=" + arriba,
            "resizable=yes",
            "scrollbars=yes"
        ].join(",");

        const ventana = window.open(enlace.href, nombre, caracteristicas);

        if (!ventana) {
            return false;
        }

        // LA VENTANA DEL VISOR NO PUEDE CONTROLAR ESTA PAGINA
        try {
            ventana.opener = null;
        } catch (error) {
            // ALGUNOS NAVEGADORES NO PERMITEN MODIFICARLO; NO ES CRITICO
        }

        ventana.focus();

        return true;
    }

    document.addEventListener("click", function (evento) {

        if (evento.defaultPrevented
            || evento.button !== 0
            || evento.ctrlKey
            || evento.metaKey
            || evento.shiftKey
            || evento.altKey) {
            return;
        }

        const enlace = evento.target.closest("a[data-visor-factura]");

        if (!enlace || !enlace.href) {
            return;
        }

        if (abrirVisor(enlace)) {
            evento.preventDefault();
        }
    });

})();
