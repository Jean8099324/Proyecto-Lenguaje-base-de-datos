// CALCULAR SUBTOTALES INFORMATIVOS DE REPUESTOS

const formulario = document.getElementById('formDiagnostico');

if (formulario) {

    const formato = new Intl.NumberFormat('es-CR', {
        style: 'currency',
        currency: 'CRC'
    });

    const cantidades = formulario.querySelectorAll('.cantidad-repuesto');

    function actualizarTotal() {

        let total = 0;

        cantidades.forEach(campo => {

            const subtotal = Number(campo.value || 0)
                * Number(campo.dataset.precio);

            campo.closest('tr')
                .querySelector('.subtotal-repuesto')
                .textContent = formato.format(subtotal);

            total += subtotal;
        });

        document.getElementById('totalRepuestos')
            .textContent = formato.format(total);
    }

    cantidades.forEach(campo =>
        campo.addEventListener('input', actualizarTotal)
    );

    actualizarTotal();

    // CONFIRMAR FINALIZACION DEL DIAGNOSTICO

    formulario.addEventListener('submit', evento => {

        if (!window.confirm(
            '¿Finalizar diagnóstico y generar la proforma con las cantidades seleccionadas?'
        )) {

            evento.preventDefault();

            return;
        }

        // EVITAR EL ENVIO DUPLICADO DEL FORMULARIO

        formulario.querySelector('button[type="submit"]')
            .disabled = true;
    });
}