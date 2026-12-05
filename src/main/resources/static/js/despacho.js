document.addEventListener("DOMContentLoaded", () => {
    const search = document.getElementById("buscarDespacho");
    const items = [...document.querySelectorAll(".dispatch-item")];
    const empty = document.getElementById("sinResultadosDespacho");
    const normalize = value => (value || "").normalize("NFD").replace(/[\u0300-\u036f]/g, "").toLowerCase();

    search?.addEventListener("input", () => {
        const query = normalize(search.value.trim());
        let visible = 0;
        items.forEach(item => {
            const matches = !query || normalize(item.dataset.search).includes(query);
            item.hidden = !matches;
            if (matches) visible++;
        });
        if (empty) empty.hidden = visible !== 0 || items.length === 0;
    });
});


/* Despacho elige el taller del incidente y solo ve los técnicos de ese taller. */
document.querySelectorAll('.dispatch-taller').forEach(function (selectTaller) {
    var responsable = document.getElementById(selectTaller.dataset.responsable);
    if (!responsable) return;
    var aviso = selectTaller.form.querySelector('.dispatch-sin-tecnico');
    function filtrar() {
        var taller = selectTaller.value;
        var visibles = 0;
        Array.prototype.forEach.call(responsable.options, function (opcion) {
            if (!opcion.value) return;
            var delTaller = taller !== '' && opcion.dataset.taller === taller;
            opcion.hidden = !delTaller;
            opcion.disabled = !delTaller;
            if (delTaller) visibles++;
        });
        if (responsable.selectedOptions.length && responsable.selectedOptions[0].disabled) responsable.value = '';
        responsable.options[0].textContent = taller === '' ? 'Seleccione primero el taller' : 'Seleccione un técnico';
        if (aviso) aviso.hidden = taller === '' || visibles > 0;
    }
    selectTaller.addEventListener('change', filtrar);
    filtrar();
});
