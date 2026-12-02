
/*
 * PANTALLA 22: REPUESTOS
 * DESCRIPCION: BUSQUEDA Y CONFIRMACION DE ELIMINACION.
 */

document.addEventListener("DOMContentLoaded", function () {

    // BUSCAR REPUESTOS EN ORACLE: LA BUSQUEDA SE ENVIA AL SERVIDOR
    // AL PRESIONAR ENTER, Y AL BORRAR EL TEXTO SE VUELVE AL LISTADO COMPLETO
    const buscar = document.getElementById("buscarRepuesto");

    if (buscar && buscar.form) {

        buscar.addEventListener("search", function () {

            if (buscar.value.trim() === "") {
                buscar.form.submit();
            }
        });
    }

    // CONFIRMAR ELIMINACION
    const formularios = document.querySelectorAll(".form-eliminar");

    formularios.forEach(function (formulario) {

        formulario.addEventListener("submit", function (evento) {

            const confirmar = window.confirm(
                "¿Está seguro de que desea eliminar este repuesto?"
            );

            if (!confirmar) {
                evento.preventDefault();
            }
        });
    });

});
