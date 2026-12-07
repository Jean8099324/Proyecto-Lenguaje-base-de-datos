/*
 * Procesos por pasos (técnico y grúa): cada paso guarda y carga la página del siguiente.
 * Si el técnico presiona "atrás", el navegador puede mostrar una copia vieja con el
 * formulario del paso anterior; se vuelve a pedir al servidor, que muestra el paso actual.
 */
window.addEventListener("pageshow", evento => {
    if (evento.persisted) {
        location.replace(location.href);
    }
});

/* El doble toque y la rueda de "Procesando…" los maneja guardando.js para todos los botones. */
