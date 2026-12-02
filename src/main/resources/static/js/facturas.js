
/*
 * PANTALLA 24: FACTURACION
 *
 * DESCRIPCION:
 * BUSQUEDA DE FACTURAS Y
 * CONFIRMACION DE ANULACION.
 *
 * PROYECTO: RESCATE VIAL CR
 */

document.addEventListener("DOMContentLoaded", function () {

    // BUSCAR FACTURAS
    const buscador = document.getElementById("buscarFactura");
    const tabla = document.getElementById("tablaFacturas");

    if (buscador && tabla) {

        buscador.addEventListener("input", function () {

            const texto = buscador.value.toLowerCase().trim();

            const filas = tabla.querySelectorAll("tbody tr");

            filas.forEach(function (fila) {

                const contenido = fila.textContent.toLowerCase();

                fila.style.display = contenido.includes(texto)
                    ? ""
                    : "none";

            });

        });

    }

    // CONFIRMAR ANULACION
    const formularios =
        document.querySelectorAll(".form-anular-factura");

    formularios.forEach(function (formulario) {

        formulario.addEventListener("submit", function (evento) {

            const confirmar = window.confirm(
                "¿Desea anular esta factura? Esta acción no se puede deshacer."
            );

            if (!confirmar) {
                evento.preventDefault();
            }

        });

    });

});
