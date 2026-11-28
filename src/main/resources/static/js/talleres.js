document.addEventListener('DOMContentLoaded', () => {
    const provincia = document.getElementById('idProvincia');
    const canton = document.getElementById('idCanton');
    const distrito = document.getElementById('idDistrito');
    if (provincia && canton && distrito) {
        const cantones = [...canton.options].filter(o => o.value);
        const distritos = [...distrito.options].filter(o => o.value);
        const filtrar = (select, opciones, padre, etiqueta) => {
            const anterior = select.value;
            const disponibles = opciones.filter(o => padre && o.dataset.padre === padre);
            select.replaceChildren(new Option(etiqueta, ''), ...disponibles);
            select.value = disponibles.some(o => o.value === anterior) ? anterior : '';
            select.disabled = !padre;
        };
        const actualizarDistrito = () => filtrar(distrito, distritos, canton.value, 'Seleccione distrito');
        const actualizarCanton = () => {
            filtrar(canton, cantones, provincia.value, 'Seleccione cantón');
            actualizarDistrito();
        };
        provincia.addEventListener('change', () => { canton.value = ''; distrito.value = ''; actualizarCanton(); });
        canton.addEventListener('change', () => { distrito.value = ''; actualizarDistrito(); });
        actualizarCanton();
    }
    const buscar = document.getElementById('buscarTaller');
    const estado = document.getElementById('estadoTaller');
    const filas = [...document.querySelectorAll('[data-taller]')];
    const normalizar = texto => texto.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
    const filtrar = () => {
        filas.forEach(fila => {
            fila.hidden = !normalizar(fila.textContent).includes(normalizar(buscar.value))
                || Boolean(estado.value && fila.dataset.estado !== estado.value);
        });
        document.getElementById('sinTalleres').hidden = !filas.length || filas.some(f => !f.hidden);
    };
    buscar?.addEventListener('input', filtrar);
    estado?.addEventListener('change', filtrar);
    document.querySelectorAll('[data-desactivar]').forEach(form => form.addEventListener('submit', event => {
        if (!window.confirm('¿Desactivar este taller? Sus incidentes conservarán la asignación.')) event.preventDefault();
    }));
});
