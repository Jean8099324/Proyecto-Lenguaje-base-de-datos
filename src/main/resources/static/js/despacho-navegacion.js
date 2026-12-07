/* Selección exacta de la sección de despacho. */
(function () {
    function actualizar() {
        const menu = document.querySelector('.dispatch-nav');
        if (!menu) return;
        const enDespacho = location.pathname.replace(/\/$/, '') === '/despacho';
        const hash = location.hash || '#tituloAsignacion';
        menu.querySelectorAll('a.nav-link').forEach(a => {
            const activo = enDespacho && new URL(a.href).hash === hash;
            a.classList.toggle('active', activo);
            if (activo) a.setAttribute('aria-current', 'location'); else a.removeAttribute('aria-current');
        });
        if (enDespacho) menu.open = true;
    }
    window.addEventListener('load', actualizar);
    window.addEventListener('hashchange', actualizar);
    actualizar();
})();
