(() => {
    const activos = new Map();
    const formularios = new Set();

    function iniciar(boton, deshabilitar = true, leyenda = 'Guardando…') {
        if (!boton || activos.has(boton)) return () => {};
        const contenido = [...boton.childNodes];
        const disabled = boton.disabled;
        const busy = boton.getAttribute('aria-busy');
        const ariaDisabled = boton.getAttribute('aria-disabled');
        const rueda = document.createElement('span');
        rueda.className = 'guardar-spinner';
        rueda.setAttribute('aria-hidden', 'true');
        const texto = document.createElement('span');
        texto.textContent = leyenda;
        texto.setAttribute('role', 'status');
        // Botones solo con ícono (cerrar sesión, etc.): solo la rueda, sin texto.
        if (leyenda) boton.replaceChildren(rueda, texto);
        else boton.replaceChildren(rueda);
        boton.classList.add('guardando');
        boton.setAttribute('aria-busy', 'true');
        boton.setAttribute('aria-disabled', 'true');
        if (deshabilitar) boton.disabled = true;
        const terminar = () => {
            boton.replaceChildren(...contenido);
            boton.classList.remove('guardando');
            boton.disabled = disabled;
            for (const [nombre, valor] of [['aria-busy', busy], ['aria-disabled', ariaDisabled]]) {
                if (valor === null) boton.removeAttribute(nombre);
                else boton.setAttribute(nombre, valor);
            }
            activos.delete(boton);
        };
        activos.set(boton, terminar);
        return terminar;
    }
    window.rescatevialGuardando = { iniciar };

    // Bloquea también Enter repetido, sin quitar del envío el nombre/valor del botón.
    document.addEventListener('submit', evento => {
        if (formularios.has(evento.target)) {
            evento.preventDefault();
            evento.stopImmediatePropagation();
        }
    }, true);
    document.addEventListener('click', evento => {
        if (activos.has(evento.target.closest('button'))) {
            evento.preventDefault();
            evento.stopImmediatePropagation();
        }
    }, true);

    // Se ejecuta después de las validaciones de cada formulario. Los fetch usan iniciar/finalizar.
    // Para excluir un botón de la rueda: atributo data-sin-carga.
    window.addEventListener('submit', evento => {
        if (evento.defaultPrevented) return;
        const formulario = evento.target;
        const boton = evento.submitter || [...formulario.elements]
            .find(control => control.tagName === 'BUTTON' && control.type === 'submit');
        if (!boton || boton.hasAttribute('data-sin-carga')) return;
        const esGuardar = /\bguardar\b/i.test(boton.textContent)
                || (/\bregistrar\b/i.test(boton.textContent) && /\/(guardar|actualizar)(?:\/|$)/.test(new URL(formulario.action).pathname));
        // Todo botón que envía un formulario POST (aceptar, confirmar, iniciar, llegué…) muestra la rueda.
        const esPost = (boton.getAttribute('formmethod') || formulario.getAttribute('method') || 'get').toLowerCase() === 'post';
        if (!esGuardar && !esPost) return;
        formularios.add(formulario);
        const leyenda = !boton.textContent.trim() ? '' : esGuardar ? 'Guardando…' : 'Procesando…';
        iniciar(boton, false, leyenda);
    });
    window.addEventListener('pageshow', () => {
        for (const terminar of [...activos.values()]) terminar();
        formularios.clear();
    });
})();
