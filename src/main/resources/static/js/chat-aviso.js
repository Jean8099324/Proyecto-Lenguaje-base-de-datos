// Abre una ventana flotante con la conversación cuando llega un mensaje nuevo en cualquier pantalla.
(() => {
    if (window.top !== window) return;
    const { api, chat } = document.currentScript.dataset;
    const CLAVE = 'rescatevial-chat-ultimo';
    const particulasNombre = new Set(['de', 'del', 'la', 'las', 'los', 'y', 'e']);
    let base = leer();
    let ventana = null;
    let contactoAbierto = null;
    let consultando = false;

    // El último mensaje visto se comparte entre pestañas para no reabrir conversaciones ya avisadas.
    function leer() {
        try {
            const valor = localStorage.getItem(CLAVE);
            return valor === null ? null : Number(valor) || 0;
        } catch {
            return null;
        }
    }

    function guardar(valor) {
        base = valor;
        try {
            localStorage.setItem(CLAVE, String(valor));
        } catch {
            // Sin almacenamiento, el aviso funciona mientras la página siga abierta.
        }
    }

    function nombreVisible(nombre) {
        return nombre.trim().toLocaleLowerCase('es').replace(/[\p{L}\p{M}]+/gu, (palabra, posicion) => {
            if (posicion > 0 && particulasNombre.has(palabra)) return palabra;
            const [inicial, ...resto] = palabra;
            return inicial.toLocaleUpperCase('es') + resto.join('');
        });
    }

    function elemento(etiqueta, clase, texto) {
        const nodo = document.createElement(etiqueta);
        if (clase) nodo.className = clase;
        if (texto) nodo.textContent = texto;
        return nodo;
    }

    function cerrarVentana() {
        ventana?.remove();
        ventana = null;
        contactoAbierto = null;
    }

    // La conversación pregunta si se respalda antes de cerrar; si no responde (aún cargando), se cierra igual.
    let esperaCierre = null;
    function pedirCierre() {
        const marco = ventana?.querySelector('iframe')?.contentWindow;
        if (!marco) {
            cerrarVentana();
            return;
        }
        window.clearTimeout(esperaCierre);
        esperaCierre = window.setTimeout(cerrarVentana, 1500);
        marco.postMessage({ tipo: 'rescatevial-cerrar-chat' }, location.origin);
    }

    window.addEventListener('message', evento => {
        const marco = ventana?.querySelector('iframe')?.contentWindow;
        if (evento.origin !== location.origin || !marco || evento.source !== marco) return;
        if (evento.data?.tipo === 'rescatevial-chat-preguntando') window.clearTimeout(esperaCierre);
        if (evento.data?.tipo === 'rescatevial-chat-cerrado') {
            window.clearTimeout(esperaCierre);
            cerrarVentana();
        }
    });

    function abrirVentana(fila) {
        if (!ventana) {
            ventana = elemento('section', 'chat-flotante');
            ventana.setAttribute('role', 'dialog');
            const cabecera = elemento('header', 'chat-flotante-cabecera');
            const ampliar = elemento('a', 'chat-flotante-boton');
            ampliar.title = 'Abrir en Mensajes';
            ampliar.setAttribute('aria-label', ampliar.title);
            const icono = elemento('i', 'bi bi-box-arrow-up-right');
            icono.setAttribute('aria-hidden', 'true');
            ampliar.append(icono);
            const cerrar = elemento('button', 'chat-flotante-boton', '×');
            cerrar.type = 'button';
            cerrar.setAttribute('aria-label', 'Cerrar chat');
            cerrar.addEventListener('click', pedirCierre);
            cabecera.append(elemento('strong'), ampliar, cerrar);
            ventana.append(cabecera, elemento('iframe'));
            document.body.append(ventana);
        }
        if (contactoAbierto === fila.contacto) return;
        contactoAbierto = fila.contacto;
        const nombre = nombreVisible(fila.nombre);
        ventana.setAttribute('aria-label', 'Chat con ' + nombre);
        ventana.querySelector('strong').textContent = nombre;
        ventana.querySelector('a').href = chat + '#contacto-' + fila.contacto;
        const marco = ventana.querySelector('iframe');
        marco.title = 'Conversación con ' + nombre;
        marco.src = chat + '?embebido=1#contacto-' + fila.contacto;
    }

    async function revisar() {
        if (document.hidden || consultando) return;
        consultando = true;
        try {
            const respuesta = await fetch(api + '/bandeja', { cache: 'no-store', headers: { Accept: 'application/json' } });
            if (!respuesta.ok || respuesta.redirected) return;
            const filas = await respuesta.json();
            const maximo = filas.reduce((mayor, fila) => Math.max(mayor, fila.ultimoId), 0);
            const anterior = base;
            if (anterior === null || maximo > anterior) guardar(maximo);
            if (anterior === null) return;
            // La bandeja viene ordenada de la conversación más reciente a la más antigua.
            const nueva = filas.find(fila => fila.recibido && fila.ultimoId > anterior);
            // Con la conversación ya abierta, la propia ventana muestra el mensaje y avisa.
            if (!nueva || contactoAbierto === nueva.contacto) return;
            abrirVentana(nueva);
            const efectos = window.rescatevialChatEfectos;
            if (nueva.zumbido) window.setTimeout(() => efectos?.zumbido(ventana), 250);
            else efectos?.aviso();
        } catch {
            // Un fallo de red no debe molestar en la pantalla actual; se reintenta en la próxima consulta.
        } finally {
            consultando = false;
        }
    }

    window.addEventListener('message', evento => {
        if (evento.origin !== location.origin || evento.data?.tipo !== 'rescatevial-zumbido' || !ventana) return;
        window.rescatevialChatEfectos?.sacudir(ventana);
    });
    revisar();
    window.setInterval(revisar, 5000);
    document.addEventListener('visibilitychange', revisar);
})();
