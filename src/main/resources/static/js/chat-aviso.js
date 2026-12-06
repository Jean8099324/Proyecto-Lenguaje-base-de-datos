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
    let pedirFoco = false;
    const LISTA = { contacto: 'lista', nombre: 'Mensajes', lista: true };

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
            // Desde una conversación se vuelve a la lista sin cerrarla (no se pregunta por el respaldo).
            const atras = boton('button', 'chat-flotante-atras', 'Volver a las conversaciones', 'bi bi-arrow-left');
            atras.addEventListener('click', () => {
                pedirFoco = true;
                abrirVentana(LISTA);
            });
            const reducir = boton('button', 'chat-flotante-minimizar', 'Minimizar chat', 'bi bi-dash-lg');
            reducir.addEventListener('click', () => minimizar(!estaMinimizada()));
            const salir = boton('button', 'chat-flotante-salir', 'Cerrar sesión del chat', 'bi bi-box-arrow-right');
            salir.addEventListener('click', pedirCierre);
            // Sin botón para ampliar: el chat siempre se usa en esta ventana, nunca en pantalla completa.
            cabecera.append(atras, titulo, reducir, salir);
            const marco = elemento('iframe');
            // Abierta por el usuario: el cursor queda listo para escribir. Abierta sola por un mensaje nuevo: no
            // se le quita el foco a lo que esté haciendo en la página.
            marco.addEventListener('load', () => {
                // Al crearse, el marco vacío dispara un load de about:blank: ese no cuenta.
                if (!pedirFoco || !marco.getAttribute('src')) return;
                pedirFoco = false;
                marco.contentWindow?.focus();
                marco.contentWindow?.postMessage({ tipo: 'rescatevial-enfocar' }, location.origin);
            });
            ventana.append(cabecera, marco);
            document.body.append(ventana);
            minimizar(minimizada);
        }
        if (contactoAbierto === fila.contacto) return;
        ventana.classList.toggle('chat-flotante-lista', fila.lista === true);
        contactoAbierto = fila.contacto;
        // fila.lista: lista de conversaciones; fila.hash: contacto por cuenta (#cuenta); si no, por id.
        guardarVentana({ contacto: fila.contacto, nombre: fila.nombre, hash: fila.hash, lista: fila.lista,
            minimizado: estaMinimizada() });
        const nombre = fila.lista ? fila.nombre : nombreVisible(fila.nombre);
        const hash = fila.lista ? '' : '#' + (fila.hash || 'contacto-' + fila.contacto);
        ventana.setAttribute('aria-label', fila.lista ? nombre : 'Chat con ' + nombre);
        ventana.querySelector('strong').textContent = nombre;
        const marco = ventana.querySelector('iframe');
        marco.title = fila.lista ? 'Conversaciones' : 'Conversación con ' + nombre;
        marco.src = chat + '?embebido=1' + (fila.lista ? '&lista=1' : '') + hash;
    }

    // El ícono de Mensajes y las filas de personas del panel abren el chat en esta ventana, sin salir de la página.
    document.addEventListener('click', evento => {
        if (evento.defaultPrevented || evento.button !== 0) return;
        const persona = evento.target.closest('a.observacion-persona-chat');
        const acceso = persona ? null : evento.target.closest('[data-acceso-chat], .observacion-acceso-chat a.topbar-action');
        if (!persona && !acceso) return;
        evento.preventDefault();
        pedirFoco = true;
        if (persona) {
            const cuenta = persona.dataset.observacionCuenta;
            const nombre = persona.closest('.observacion-persona')?.querySelector('.observacion-nombre')
                ?.firstChild?.textContent || cuenta;
            abrirVentana({ contacto: 'cuenta:' + cuenta, nombre, hash: encodeURIComponent(cuenta) });
        } else if (contactoAbierto === null) {
            abrirVentana(LISTA);
        }
        // Con una ventana ya abierta, el ícono solo la muestra (restaura si estaba minimizada).
        minimizar(false);
    });

    // Desde la lista de conversaciones se elige un contacto: la ventana pasa a esa conversación.
    window.addEventListener('message', evento => {
        const marco = ventana?.querySelector('iframe')?.contentWindow;
        if (evento.origin !== location.origin || !marco || evento.source !== marco
            || evento.data?.tipo !== 'rescatevial-chat-abrir') return;
        pedirFoco = true;
        abrirVentana({ contacto: Number(evento.data.contacto), nombre: String(evento.data.nombre || '') });
    });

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
