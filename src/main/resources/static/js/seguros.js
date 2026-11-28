document.addEventListener('DOMContentLoaded', () => {
    const buscar = document.getElementById('buscarSeguro');
    const estado = document.getElementById('estadoSeguro');
    const filas = [...document.querySelectorAll('[data-seguro]')];
    const sinResultados = document.getElementById('sinSeguros');
    const normalizar = texto => texto.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();

    const filtrar = () => {
        filas.forEach(fila => {
            const texto = normalizar(fila.textContent);
            const coincideTexto = texto.includes(normalizar(buscar?.value || ''));
            const coincideEstado = !estado?.value || fila.dataset.estado === estado.value;
            fila.hidden = !(coincideTexto && coincideEstado);
        });
        if (sinResultados) sinResultados.hidden = !filas.length || filas.some(f => !f.hidden);
    };

    buscar?.addEventListener('input', filtrar);
    estado?.addEventListener('change', filtrar);
    document.querySelectorAll('[data-desactivar]').forEach(form => form.addEventListener('submit', event => {
        if (!window.confirm('¿Desactivar este registro? Se conservará la información histórica.')) {
            event.preventDefault();
        }
    }));
});
