document.addEventListener('DOMContentLoaded', () => {
    const links = [...document.querySelectorAll('[data-taller-nav]')];
    const panels = [...document.querySelectorAll('.taller-panel')];
    function update() {
        const hash = location.hash.slice(1);
        const requested = hash || (panels.length ? 'resumen' : 'diagnosticos');
        const active = links.some(a => a.dataset.tallerNav === requested) ? requested : 'resumen';
        links.forEach(a => { const selected = a.dataset.tallerNav === active; a.classList.toggle('active', selected); if (selected) a.setAttribute('aria-current', 'page'); else a.removeAttribute('aria-current'); });
        panels.forEach(panel => { panel.hidden = panel.id !== active; });
        if (panels.length) window.scrollTo(0, 0);
    }
    window.addEventListener('hashchange', update);
    update();
});
