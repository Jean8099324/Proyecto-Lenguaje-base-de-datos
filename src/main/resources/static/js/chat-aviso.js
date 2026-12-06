// Abre una ventana flotante con la conversación cuando llega un mensaje nuevo en cualquier pantalla.
(() => {
    if (window.top !== window) return;
    const { api, chat } = document.currentScript.dataset;
    const CLAVE = 'rescatevial-chat-ultimo';
    // La ventana abierta (y si está minimizada) se conserva al cambiar de pantalla en esta pestaña.
    const CLAVE_VENTANA = 'rescatevial-chat-ventana';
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

    function guardarVentana(fila) {
        try {
            if (fila) sessionStorage.setItem(CLAVE_VENTANA, JSON.stringify(fila));
            else sessionStorage.removeItem(CLAVE_VENTANA);
        } catch {
            // Sin almacenamiento, la ventana se cierra al cambiar de pantalla.
        }
    }

    function leerVentana() {
        try {
            const fila = JSON.parse(sessionStorage.getItem(CLAVE_VENTANA));
            return fila && fila.contacto != null && typeof fila.nombre === 'string' ? fila : null;
        } catch {
            return null;
        }
    }

    function estaMinimizada() {
        return ventana?.classList.contains('chat-flotante-minimizado') ?? false;
    }

    function minimizar(valor) {
        if (!ventana) return;
        ventana.classList.toggle('chat-flotante-minimizado', valor);
        if (!valor) ventana.classList.remove('chat-flotante-nuevo');
        const boton = ventana.querySelector('.chat-flotante-minimizar');
        const texto = valor ? 'Restaurar chat' : 'Minimizar chat';
        boton.title = texto;
        boton.setAttribute('aria-label', texto);
        boton.setAttribute('aria-expanded', String(!valor));
        boton.querySelector('i').className = valor ? 'bi bi-chevron-up' : 'bi bi-dash-lg';
        const guardada = leerVentana();
        if (guardada) guardarVentana({ ...guardada, minimizado: valor });
    }

    function cerrarVentana() {
        ventana?.remove();
        ventana = null;
        contactoAbierto = null;
        guardarVentana(null);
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
        if (evento.data?.tipo === 'rescatevial-chat-preguntando') {
            window.clearTimeout(esperaCierre);
            // La pregunta del respaldo debe verse aunque la ventana estuviera minimizada.
            minimizar(false);
        }
        if (evento.data?.tipo === 'rescatevial-chat-cerrado') {
            window.clearTimeout(esperaCierre);
            cerrarVentana();
        }
    });

    function boton(etiqueta, clases, texto, icono) {
        const nodo = elemento(etiqueta, 'chat-flotante-boton ' + clases);
        nodo.title = texto;
        nodo.setAttribute('aria-label', texto);
        const imagen = elemento('i', icono);
        imagen.setAttribute('aria-hidden', 'true');
        nodo.append(imagen);
        if (etiqueta === 'button') nodo.type = 'button';
        return nodo;
    }

    function abrirVentana(fila, minimizada = false) {
        if (!ventana) {
            ventana = elemento('section', 'chat-flotante');
            ventana.setAttribute('role', 'dialog');
            const cabecera = elemento('header', 'chat-flotante-cabecera');
            const titulo = elemento('strong');
            // Con la ventana minimizada, toda la barra sirve para restaurarla.
            titulo.addEventListener('click', () => { if (estaMinimizada()) minimizar(false); });
            const ampliar = boton('a', 'chat-flotante-ampliar', 'Abrir en Mensajes', 'bi bi-box-arrow-up-right');
            const reducir = boton('button', 'chat-flotante-minimizar', 'Minimizar chat', 'bi bi-dash-lg');
            reducir.addEventListener('click', () => minimizar(!estaMinimizada()));
            const salir = boton('button', 'chat-flotante-salir', 'Cerrar sesión del chat', 'bi bi-box-arrow-right');
            salir.addEventListener('click', pedirCierre);
            cabecera.append(titulo, ampliar, reducir, salir);
            ventana.append(cabecera, elemento('iframe'));
            document.body.append(ventana);
            minimizar(minimizada);
        }
        if (contactoAbierto === fila.contacto) return;
        contactoAbierto = fila.contacto;
        guardarVentana({ contacto: fila.contacto, nombre: fila.nombre, minimizado: estaMinimizada() });
        const nombre = nombreVisible(fila.nombre);
        ventana.setAttribute('aria-label', 'Chat con ' + nombre);
        ventana.querySelector('strong').textContent = nombre;
        ventana.querySelector('a').href = chat + '#contacto-' + fila.contacto;
        const marco = ventana.querySelector('iframe');
        marco.title = 'Conversación con ' + nombre;
        marco.src = chat + '?embebido=1#contacto-' + fila.contacto;
    }

    // Mensaje nuevo con la ventana minimizada: se marca la barra en lugar de abrirla de golpe.
    function marcarNuevo() {
        if (estaMinimizada()) ventana.classList.add('chat-flotante-nuevo');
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
            if (!nueva) return;
            if (contactoAbierto === nueva.contacto) {
                marcarNuevo();
                return;
            }
            abrirVentana(nueva);
            marcarNuevo();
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
    const guardada = leerVentana();
    if (guardada) abrirVentana(guardada, guardada.minimizado === true);
    revisar();
    window.setInterval(revisar, 5000);
    document.addEventListener('visibilitychange', revisar);
})();
