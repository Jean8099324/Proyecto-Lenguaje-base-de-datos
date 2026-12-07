// Abre una ventana flotante con la conversación cuando llega un mensaje nuevo en cualquier pantalla.
(() => {
    if (window.top !== window) return;
    const { api, chat, rol, soporte, soporteApi, csrfHeader, csrfToken } = document.currentScript.dataset;
    // Cliente: su ventana es el chat de soporte (bot y asesores). Equipo: el chat interno y los clientes.
    const esCliente = rol === 'cliente';
    const CLAVE = esCliente ? 'rescatevial-soporte-ultimo' : 'rescatevial-chat-ultimo';
    const CLAVE_CLIENTES = 'rescatevial-clientes-ultimo';
    // La ventana abierta (y si está minimizada) se conserva al cambiar de pantalla en esta pestaña.
    const CLAVE_VENTANA = 'rescatevial-chat-ventana';
    const particulasNombre = new Set(['de', 'del', 'la', 'las', 'los', 'y', 'e']);
    let base = leer();
    let ventana = null;
    let contactoAbierto = null;
    let consultando = false;
    let pedirFoco = false;
    let filaActual = null;
    // Vista pedida mientras el marco aún carga: se le envía apenas termine.
    let pedidoPendiente = null;
    const LISTA = esCliente
        ? { contacto: 'soporte', nombre: 'Soporte RescateVial', lista: true, pagina: soporte }
        : { contacto: 'lista', nombre: 'Mensajes', lista: true };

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

    // Ya no se minimiza abajo: "minimizar" esconde la ventana hacia la derecha (vuelve con el borde derecho).
    function estaMinimizada() {
        return false;
    }

    function estaEscondida() {
        return ventana?.classList.contains('chat-flotante-escondida') ?? false;
    }

    // Escondida: la ventana no se ve pero sigue cargada (la conversación y lo escrito se conservan).
    function esconder(valor) {
        if (!ventana || estaEscondida() === valor) return;
        ventana.classList.toggle('chat-flotante-escondida', valor);
        const guardada = leerVentana();
        if (guardada) guardarVentana({ ...guardada, escondida: valor, minimizado: false });
        if (!valor) {
            ventana.classList.remove('chat-flotante-nuevo');
            enfocarMarco();
        }
    }

    function minimizar(valor) {
        esconder(valor);
    }

    function cerrarVentana() {
        ventana?.remove();
        ventana = null;
        contactoAbierto = null;
        guardarVentana(null);
    }

    // "Cerrar sesión del chat" ofrece lo mismo que cerrar sesión (enviar copia, compartir, cerrar sin copia o
    // cancelar), pero solo termina el chat: la sesión de la aplicación sigue abierta.
    let esperaCierre = null;
    async function pedirCierre() {
        let datos = null;
        try {
            const respuesta = await fetch(apiSalida, { cache: 'no-store' });
            if (respuesta.ok && !respuesta.redirected) datos = await respuesta.json();
        } catch {
            // Sin datos se cierra la ventana como siempre.
        }
        if (datos?.conversaciones > 0) preguntarSalida(null, datos);
        else cerrarVentana();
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

    // Íconos de línea fina (trazo 1.75) para la cabecera: más livianos que los glifos rellenos.
    const TRAZOS = {
        atras: '<path d="M19 12H5"/><path d="m11 18-6-6 6-6"/>',
        esconder: '<path d="m9 18 6-6-6-6"/>',
        // Puerta abierta con flecha hacia afuera: salir del chat (dibujada sobre una cuadrícula de 512).
        salir: '<path d="M24 62 206 22v456L24 438Z"/><path d="M206 72h148v70"/><path d="M206 438h148v-70"/>'
            + '<path d="M158 256h.01"/><path d="M290 256h196"/><path d="m424 190 66 66-66 66"/>'
    };
    function icono(nombre) {
        const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg');
        for (const [clave, valor] of Object.entries({
            viewBox: '0 0 24 24', width: '18', height: '18', fill: 'none',
            stroke: 'currentColor', 'stroke-width': '1.75', 'stroke-linecap': 'round', 'stroke-linejoin': 'round',
            'aria-hidden': 'true', focusable: 'false' })) svg.setAttribute(clave, valor);
        // La puerta lleva más detalle: un poco más grande y de línea más fina para que se distinga.
        if (nombre === 'salir') {
            svg.setAttribute('viewBox', '0 0 512 512');
            svg.setAttribute('width', '23');
            svg.setAttribute('height', '23');
            svg.setAttribute('stroke-width', '31');
        }
        svg.innerHTML = TRAZOS[nombre];
        return svg;
    }

    function boton(etiqueta, clases, texto, nombreIcono) {
        const nodo = elemento(etiqueta, 'chat-flotante-boton ' + clases);
        nodo.title = texto;
        nodo.setAttribute('aria-label', texto);
        nodo.append(icono(nombreIcono));
        if (etiqueta === 'button') nodo.type = 'button';
        return nodo;
    }

    // Arrastrar la ventana por la cabecera. Al moverla queda "despegada" (un poco más baja, para poder llevarla
    // también arriba o abajo) y el lugar se recuerda. Doble clic en la cabecera la regresa a su sitio.
    const CLAVE_POSICION = 'rescatevial-chat-posicion';
    function leerPosicion() {
        try {
            return JSON.parse(localStorage.getItem(CLAVE_POSICION));
        } catch {
            return null;
        }
    }
    function colocar(x, y, recordar) {
        if (!ventana) return;
        const tope = parseFloat(ventana.style.getPropertyValue('--chat-tope')) || 0;
        const izquierda = Math.max(8, Math.min(x, window.innerWidth - ventana.offsetWidth - 8));
        const arriba = Math.max(tope + 8, Math.min(y, window.innerHeight - ventana.offsetHeight - 8));
        ventana.style.left = izquierda + 'px';
        ventana.style.top = arriba + 'px';
        if (recordar) {
            try { localStorage.setItem(CLAVE_POSICION, JSON.stringify({ x: izquierda, y: arriba })); } catch { /* sin almacenamiento */ }
        }
    }
    function acoplar() {
        if (!ventana) return;
        ventana.classList.remove('chat-flotante-movida');
        ventana.style.left = '';
        ventana.style.top = '';
        try { localStorage.removeItem(CLAVE_POSICION); } catch { /* sin almacenamiento */ }
    }
    function activarArrastre(cabecera) {
        cabecera.title = 'Arrastra para mover · doble clic para regresarla a su lugar';
        let agarre = null;
        cabecera.addEventListener('pointerdown', evento => {
            if (evento.button !== 0 || evento.target.closest('button, a')) return;
            const caja = ventana.getBoundingClientRect();
            agarre = {
                id: evento.pointerId, x: evento.clientX, y: evento.clientY,
                dx: evento.clientX - caja.left, dy: evento.clientY - caja.top, moviendo: false
            };
        });
        cabecera.addEventListener('pointermove', evento => {
            if (!agarre || evento.pointerId !== agarre.id) return;
            if (!agarre.moviendo) {
                // Un pequeño margen para que un clic no se tome como arrastre.
                if (Math.hypot(evento.clientX - agarre.x, evento.clientY - agarre.y) < 5) return;
                agarre.moviendo = true;
                cabecera.setPointerCapture(evento.pointerId);
                ventana.classList.add('chat-flotante-movida', 'chat-flotante-arrastrando');
                agarre.dx = Math.min(agarre.dx, ventana.offsetWidth - 40);
            }
            colocar(evento.clientX - agarre.dx, evento.clientY - agarre.dy, false);
        });
        const soltar = () => {
            if (agarre?.moviendo && ventana) {
                ventana.classList.remove('chat-flotante-arrastrando');
                colocar(parseFloat(ventana.style.left), parseFloat(ventana.style.top), true);
            }
            agarre = null;
        };
        cabecera.addEventListener('pointerup', soltar);
        cabecera.addEventListener('pointercancel', soltar);
        cabecera.addEventListener('dblclick', evento => { if (!evento.target.closest('button, a')) acoplar(); });
        window.addEventListener('resize', () => {
            if (ventana?.classList.contains('chat-flotante-movida')) {
                colocar(parseFloat(ventana.style.left), parseFloat(ventana.style.top), false);
            }
        }, { passive: true });
    }

    function enfocarMarco() {
        const marco = ventana?.querySelector('iframe');
        if (!pedirFoco || !marco?.dataset.listo) return;
        pedirFoco = false;
        marco.contentWindow?.focus();
        marco.contentWindow?.postMessage({ tipo: 'rescatevial-enfocar' }, location.origin);
    }

    // precarga: la ventana se crea oculta al acercar el mouse al ícono, para que al hacer clic ya esté cargada.
    function abrirVentana(fila, minimizada = false, precarga = false) {
        if (!ventana) {
            ventana = elemento('section', 'chat-flotante' + (precarga ? ' chat-flotante-precargada' : ''));
            ventana.setAttribute('role', 'dialog');
            const cabecera = elemento('header', 'chat-flotante-cabecera');
            const titulo = elemento('strong');
            // Con la ventana minimizada, toda la barra sirve para restaurarla.
            titulo.addEventListener('click', () => { if (estaMinimizada()) minimizar(false); });
            // Desde una conversación se vuelve a la lista sin cerrarla (no se pregunta por el respaldo).
            const atras = boton('button', 'chat-flotante-atras', 'Volver a las conversaciones', 'atras');
            atras.addEventListener('click', () => {
                pedirFoco = true;
                abrirVentana(LISTA);
            });
            const reducir = boton('button', 'chat-flotante-minimizar', 'Esconder chat a la derecha', 'esconder');
            reducir.addEventListener('click', () => esconder(true));
            const salir = boton('button', 'chat-flotante-salir', 'Cerrar sesión del chat', 'salir');
            salir.addEventListener('click', pedirCierre);
            // Sin botón para ampliar: el chat siempre se usa en esta ventana, nunca en pantalla completa.
            cabecera.append(atras, titulo, reducir, salir);
            const marco = elemento('iframe');
            // Abierta por el usuario: el cursor queda listo para escribir. Abierta sola por un mensaje nuevo: no
            // se le quita el foco a lo que esté haciendo en la página.
            marco.addEventListener('load', () => {
                // Al crearse, el marco vacío dispara un load de about:blank: ese no cuenta.
                if (!marco.getAttribute('src')) return;
                // Ya cargado: los cambios de vista siguientes se piden por mensaje, sin recargar el marco.
                marco.dataset.listo = '1';
                if (pedidoPendiente) {
                    marco.contentWindow?.postMessage({ ...pedidoPendiente, foco: pedirFoco }, location.origin);
                    pedidoPendiente = null;
                }
                enfocarMarco();
            });
            ventana.append(cabecera, marco);
            document.body.append(ventana);
            // La ventana llega hasta el encabezado fijo de la página (barra superior del panel o del portal).
            const medirTope = () => {
                const barra = document.querySelector('.topbar, .cliente-topbar, body > header, .navbar.sticky-top, .navbar.fixed-top');
                const abajo = barra && getComputedStyle(barra).position.match(/sticky|fixed/) ? barra.getBoundingClientRect().bottom : 0;
                ventana?.style.setProperty('--chat-tope', Math.max(0, Math.round(abajo)) + 'px');
            };
            medirTope();
            window.addEventListener('resize', medirTope, { passive: true });
            activarArrastre(cabecera);
            const posicion = leerPosicion();
            if (posicion) {
                ventana.classList.add('chat-flotante-movida');
                colocar(posicion.x, posicion.y, false);
            }
            minimizar(minimizada);
        }
        const precargada = ventana.classList.contains('chat-flotante-precargada');
        if (precargada && !precarga) {
            // Se muestra la ventana precargada; desde ahora se conserva al cambiar de pantalla.
            ventana.classList.remove('chat-flotante-precargada');
            if (filaActual) guardarVentana({ ...filaActual, minimizado: estaMinimizada() });
            if (contactoAbierto === fila.contacto) enfocarMarco();
        }
        if (contactoAbierto === fila.contacto) return;
        ventana.classList.toggle('chat-flotante-lista', fila.lista === true);
        contactoAbierto = fila.contacto;
        // fila.lista: lista de conversaciones; fila.hash: contacto por cuenta (#cuenta); si no, por id.
        filaActual = { contacto: fila.contacto, nombre: fila.nombre, hash: fila.hash, lista: fila.lista, pagina: fila.pagina };
        if (!precarga) guardarVentana({ ...filaActual, minimizado: estaMinimizada() });
        const nombre = fila.lista ? fila.nombre : nombreVisible(fila.nombre);
        const hash = fila.lista ? '' : '#' + (fila.hash || 'contacto-' + fila.contacto);
        ventana.setAttribute('aria-label', fila.lista ? nombre : 'Chat con ' + nombre);
        ventana.querySelector('strong').textContent = nombre;
        const marco = ventana.querySelector('iframe');
        marco.title = fila.lista ? 'Conversaciones' : 'Conversación con ' + nombre;
        // El marco ya cambió de vista por su cuenta (contacto elegido en la lista).
        if (fila.desdeMarco) return;
        // Otra página (soporte de un cliente, o volver desde ella a la lista): el marco se carga de nuevo.
        const pagina = fila.pagina || 'chat';
        if (marco.dataset.pagina !== pagina) {
            delete marco.dataset.listo;
            pedidoPendiente = null;
            marco.dataset.pagina = pagina;
            marco.src = fila.pagina ? fila.pagina + '?embebido=1' : chat + '?embebido=1' + (fila.lista ? '&lista=1' : '') + hash;
            return;
        }
        const pedido = {
            tipo: 'rescatevial-chat-ver', ...(fila.lista ? { lista: true }
                : fila.hash ? { cuenta: decodeURIComponent(fila.hash) } : { contacto: fila.contacto })
        };
        if (marco.dataset.listo) {
            marco.contentWindow?.postMessage({ ...pedido, foco: pedirFoco }, location.origin);
            if (pedirFoco) marco.contentWindow?.focus();
            pedirFoco = false;
            return;
        }
        if (marco.getAttribute('src')) {
            pedidoPendiente = pedido;
            return;
        }
        marco.src = chat + '?embebido=1' + (fila.lista ? '&lista=1' : '') + hash;
    }

    // El ícono de Mensajes y las filas de personas del panel abren el chat en esta ventana, sin salir de la página.
    document.addEventListener('click', evento => {
        if (evento.defaultPrevented || evento.button !== 0) return;
        const persona = evento.target.closest('a.observacion-persona-chat');
        const conversacion = persona ? null : evento.target.closest('[data-chat-contacto]');
        const acceso = persona || conversacion ? null
            : evento.target.closest('[data-acceso-chat], .observacion-acceso-chat a.topbar-action');
        if (!persona && !conversacion && !acceso) return;
        evento.preventDefault();
        // El borde derecho alterna: con el chat a la vista lo esconde; si no, lo muestra.
        if (acceso?.classList.contains('observacion-borde') && ventana && !estaEscondida()
            && !ventana.classList.contains('chat-flotante-precargada') && !estaMinimizada()) {
            esconder(true);
            return;
        }
        pedirFoco = true;
        if (persona) {
            const cuenta = persona.dataset.observacionCuenta;
            const nombre = persona.closest('.observacion-persona')?.querySelector('.observacion-nombre')
                ?.firstChild?.textContent || cuenta;
            abrirVentana({ contacto: 'cuenta:' + cuenta, nombre, hash: encodeURIComponent(cuenta) });
        } else if (conversacion) {
            abrirVentana({ contacto: Number(conversacion.dataset.chatContacto), nombre: conversacion.dataset.chatNombre || '' });
        } else if (contactoAbierto === null || ventana?.classList.contains('chat-flotante-precargada')) {
            abrirVentana(LISTA);
        }
        // Con una ventana ya abierta, el ícono solo la muestra (restaura si estaba minimizada o escondida).
        usada = true;
        cancelarEsconder();
        esconder(false);
        minimizar(false);
    });

    // Al trabajar fuera del chat (clic o foco en la página), la ventana se esconde a los 3 s.
    // No se esconde si: hay texto sin enviar, está abierto el aviso de respaldo, está minimizada,
    // el mouse vuelve a la ventana, o se abrió sola por un mensaje nuevo y aún no se ha usado.
    let esperaEsconder = null;
    let usada = false;
    function cancelarEsconder() {
        window.clearTimeout(esperaEsconder);
        esperaEsconder = null;
    }
    function puedeEsconderse() {
        if (!ventana || !usada || estaEscondida() || estaMinimizada()
            || ventana.classList.contains('chat-flotante-precargada') || ventana.matches(':hover')) return false;
        // Con el diálogo de cerrar abierto (o enviando la copia) la ventana no se esconde.
        if (document.querySelector('dialog.chat-salida[open]')) return false;
        try {
            const pagina = ventana.querySelector('iframe')?.contentDocument;
            if (pagina?.querySelector('#chat-texto')?.value.trim() || pagina?.querySelector('dialog[open]')) return false;
        } catch {
            // Sin acceso al contenido del marco: se esconde igual.
        }
        return true;
    }
    function programarEsconder(evento) {
        if (!ventana || ventana.contains(evento.target) || evento.target.closest?.('.observacion-borde')) return;
        if (!puedeEsconderse()) return;
        cancelarEsconder();
        esperaEsconder = window.setTimeout(() => {
            esperaEsconder = null;
            if (puedeEsconderse()) esconder(true);
        }, 3000);
    }
    document.addEventListener('pointerdown', programarEsconder, { passive: true });
    document.addEventListener('focusin', programarEsconder);
    // Usar la ventana (el foco entra al marco o el mouse vuelve) cancela el escondido.
    window.addEventListener('blur', () => {
        if (document.activeElement === ventana?.querySelector('iframe')) {
            usada = true;
            cancelarEsconder();
        }
    });
    document.addEventListener('pointerover', evento => {
        if (ventana?.contains(evento.target)) {
            usada = true;
            cancelarEsconder();
        }
    }, { passive: true });

    // Acercar el mouse al borde derecho de la pantalla muestra el chat (como el antiguo panel).
    document.addEventListener('pointermove', evento => {
        if (evento.pointerType !== 'mouse' || evento.clientX < window.innerWidth - 3) return;
        if (ventana && !estaEscondida() && !ventana.classList.contains('chat-flotante-precargada')) return;
        document.querySelector('.observacion-borde')?.click();
    }, { passive: true });

    // Al acercar el mouse (o el dedo, o el teclado) al ícono o a una persona, la ventana empieza a cargar oculta:
    // el clic llega unos cientos de milisegundos después y la encuentra lista.
    function precargar(evento) {
        if (ventana || !evento.target.closest?.('a.observacion-persona-chat, [data-chat-contacto], [data-acceso-chat], .observacion-acceso-chat a.topbar-action')) return;
        abrirVentana(LISTA, false, true);
    }
    for (const tipo of ['pointerover', 'pointerdown', 'focusin']) document.addEventListener(tipo, precargar, { passive: true });

    // Desde la lista se eligió un contacto: el marco ya muestra la conversación; aquí solo cambia la cabecera.
    window.addEventListener('message', evento => {
        const marco = ventana?.querySelector('iframe')?.contentWindow;
        if (evento.origin !== location.origin || !marco || evento.source !== marco
            || evento.data?.tipo !== 'rescatevial-chat-abierto') return;
        abrirVentana({ contacto: Number(evento.data.contacto), nombre: String(evento.data.nombre || ''), desdeMarco: true });
    });

    // Desde la lista, el equipo abre el chat de soporte de un cliente.
    window.addEventListener('message', evento => {
        const marco = ventana?.querySelector('iframe')?.contentWindow;
        if (evento.origin !== location.origin || !marco || evento.source !== marco
            || evento.data?.tipo !== 'rescatevial-soporte-abrir') return;
        pedirFoco = true;
        const cliente = Number(evento.data.cliente);
        abrirVentana({
            contacto: 'soporte:' + cliente, nombre: String(evento.data.nombre || 'Cliente'),
            pagina: soporte + '/clientes/' + cliente
        });
    });

    // Mensaje nuevo con la ventana minimizada: se marca la barra en lugar de abrirla de golpe.
    function marcarNuevo() {
        if (estaEscondida()) ventana.classList.add('chat-flotante-nuevo');
    }

    // Insignia del enlace Mensajes del encabezado: chats con mensajes sin leer (cliente: mensajes sin leer).
    let pendientesChat = 0;
    let pendientesClientes = 0;
    function ponerInsignia() {
        const total = pendientesChat + pendientesClientes;
        document.querySelectorAll('.topbar-mensajes').forEach(enlace => {
            let insignia = enlace.querySelector('.topbar-insignia');
            if (!insignia) {
                insignia = elemento('span', 'topbar-insignia');
                insignia.setAttribute('aria-hidden', 'true');
                enlace.append(insignia);
            }
            insignia.hidden = total === 0;
            insignia.textContent = total > 9 ? '9+' : String(total);
            const texto = total ? 'Mensajes, ' + total + ' sin leer' : 'Mensajes';
            enlace.title = texto;
            enlace.setAttribute('aria-label', texto);
        });
    }

    async function revisar() {
        if (document.hidden || consultando) return;
        consultando = true;
        try {
            if (esCliente) {
                await revisarSoporte();
                return;
            }
            revisarClientes();
            const respuesta = await fetch(api + '/bandeja', { cache: 'no-store', headers: { Accept: 'application/json' } });
            if (!respuesta.ok || respuesta.redirected) return;
            const filas = await respuesta.json();
            pendientesChat = filas.filter(fila => fila.sinLeer > 0).length;
            ponerInsignia();
            const maximo = filas.reduce((mayor, fila) => Math.max(mayor, fila.ultimoId), 0);
            const anterior = base;
            if (anterior === null || maximo > anterior) guardar(maximo);
            if (anterior === null) return;
            // La bandeja viene ordenada de la conversación más reciente a la más antigua.
            const nueva = filas.find(fila => fila.recibido && fila.ultimoId > anterior);
            // Con la conversación ya abierta, la propia ventana muestra el mensaje y avisa.
            if (!nueva) return;
            // Un mensaje no abre la ventana: se marca en rojo el borde del chat y la insignia cuenta los pendientes.
            // Con la ventana escondida, queda lista en esa conversación para cuando la abra; si está a la vista
            // (la persona la está usando) no se le cambia la conversación.
            if (!ventana) abrirVentana(nueva, true);
            else if (estaEscondida() && contactoAbierto !== nueva.contacto) abrirVentana(nueva);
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

    // Cliente: si el bot o un asesor escribió y no lo ha visto, se abre (o muestra) su ventana de soporte.
    async function revisarSoporte() {
        const respuesta = await fetch(soporteApi + '/resumen', { cache: 'no-store', headers: { Accept: 'application/json' } });
        if (!respuesta.ok || respuesta.redirected) return;
        const datos = await respuesta.json();
        pendientesChat = datos.sinLeer;
        ponerInsignia();
        const anterior = base;
        if (anterior === null || datos.ultimoId > anterior) guardar(datos.ultimoId);
        if (datos.sinLeer === 0 || (anterior !== null && datos.ultimoId === anterior)) return;
        if (anterior !== null && datos.ultimoId < anterior) guardar(datos.ultimoId);
        const aLaVista = ventana && !estaEscondida() && !estaMinimizada()
            && !ventana.classList.contains('chat-flotante-precargada');
        if (aLaVista) return; // La propia ventana muestra el mensaje y suena.
        abrirVentana(LISTA);
        esconder(false);
        marcarNuevo();
        window.rescatevialChatEfectos?.aviso();
    }

    // Equipo: un cliente escribió (pidió asesor o respondió): suena y se muestra la lista con Clientes.
    let baseClientes = null;
    try { baseClientes = Number(localStorage.getItem(CLAVE_CLIENTES)) || null; } catch { /* sin almacenamiento */ }
    async function revisarClientes() {
        if (!soporteApi) return;
        try {
            const respuesta = await fetch(soporteApi + '/clientes', { cache: 'no-store', headers: { Accept: 'application/json' } });
            if (!respuesta.ok || respuesta.redirected) return;
            const filas = await respuesta.json();
            pendientesClientes = filas.filter(fila => fila.sinLeer > 0 && fila.estado !== 'ATENDIDO').length;
            ponerInsignia();
            const maximo = filas.filter(fila => fila.ultimoAutor === 'CLIENTE' && fila.estado !== 'ATENDIDO')
                .reduce((mayor, fila) => Math.max(mayor, fila.ultimoId), 0);
            const anterior = baseClientes;
            if (anterior === null || maximo > anterior) {
                baseClientes = maximo;
                try { localStorage.setItem(CLAVE_CLIENTES, String(maximo)); } catch { /* sin almacenamiento */ }
            }
            if (anterior === null || maximo <= anterior) return;
            // Igual que los mensajes del equipo: no se abre la ventana, solo se marca el borde y la insignia.
            if (!ventana) abrirVentana(LISTA, true);
            else if (estaEscondida() || ventana.classList.contains('chat-flotante-precargada')) abrirVentana(LISTA);
            marcarNuevo();
            window.rescatevialChatEfectos?.aviso();
        } catch {
            // Se reintenta en la próxima consulta.
        }
    }

    // Llamada entrante (chat-llamadas.js): esta sí abre la ventana, en la conversación de quien llama.
    window.addEventListener('rescatevial-llamada-entrante', evento => {
        const { contacto, nombre } = evento.detail;
        abrirVentana({ contacto, nombre });
        cancelarEsconder();
        esconder(false);
    });

    window.addEventListener('message', evento => {
        if (evento.origin !== location.origin || evento.data?.tipo !== 'rescatevial-zumbido' || !ventana) return;
        window.rescatevialChatEfectos?.sacudir(ventana);
    });
    // Al cerrar el chat (botón de la ventana) con conversaciones guardadas se pregunta si enviar una copia.
    const apiSalida = (esCliente ? soporteApi : api) + '/salida';
    let saliendo = false;

    function cerrarSesion(formulario) {
        saliendo = true;
        guardarVentana(null);
        formulario.submit();
    }

    // formulario: el de cerrar sesión; null cuando se cierra solo el chat (botón de la ventana).
    function preguntarSalida(formulario, datos) {
        const soloChat = !formulario;
        const dialogo = elemento('dialog', 'chat-salida');
        dialogo.setAttribute('aria-labelledby', 'chat-salida-titulo');
        const cabecera = elemento('div', 'chat-salida-cabecera');
        const titulo = elemento('h2', '', soloChat ? 'Cerrar sesión del chat' : 'Cerrar sesión');
        titulo.id = 'chat-salida-titulo';
        // La X de la esquina equivale a Cancelar.
        const equis = elemento('button', 'chat-salida-x');
        equis.setAttribute('aria-label', 'Cancelar');
        equis.title = 'Cancelar';
        const equisIcono = elemento('i', 'bi bi-x-lg');
        equisIcono.setAttribute('aria-hidden', 'true');
        equis.append(equisIcono);
        cabecera.append(titulo, equis);
        // Primero, qué va a pasar; después, cómo conservar una copia.
        const quien = esCliente ? 'Tu conversación con Soporte RescateVial se borrará'
            : datos.conversaciones === 1 ? 'Tu conversación del chat se borrará'
                : 'Tus ' + datos.conversaciones + ' conversaciones del chat se borrarán';
        const explicacion = elemento('p', '', quien + '. ¿Quieres guardar una copia?');

        // El correo registrado se muestra como dato; "Cambiar" (o no tener correo) abre el campo.
        const destino = elemento('div', 'chat-salida-destino');
        // Una sola línea discreta: "Se enviará a correo · Cambiar".
        const datoCorreo = elemento('span');
        datoCorreo.append('Se enviará a ', elemento('strong', '', datos.correo || ''));
        const cambiar = elemento('button', 'chat-salida-enlace', 'Cambiar');
        destino.append(datoCorreo, cambiar);
        const campo = elemento('div', 'chat-salida-campo');
        const etiqueta = elemento('label', '', 'Correo para la copia');
        etiqueta.htmlFor = 'chat-salida-correo';
        const correo = elemento('input');
        Object.assign(correo, {
            id: 'chat-salida-correo', type: 'email', maxLength: 254, autocomplete: 'email',
            placeholder: 'tucorreo@ejemplo.com', value: datos.correo || ''
        });
        campo.append(etiqueta, correo);
        function editarCorreo(enfocar = true) {
            destino.hidden = true;
            campo.hidden = false;
            if (enfocar) correo.focus();
        }
        if (datos.correo) campo.hidden = true;
        else destino.hidden = true;
        cambiar.addEventListener('click', () => editarCorreo());

        const estado = elemento('p', 'chat-salida-estado');
        estado.setAttribute('role', 'status');
        const acciones = elemento('div', 'chat-salida-acciones');
        const enviar = elemento('button', 'chat-salida-principal');
        const avion = elemento('i', 'bi bi-send-fill');
        avion.setAttribute('aria-hidden', 'true');
        enviar.append(avion, soloChat ? ' Enviar al correo y cerrar el chat' : ' Enviar al correo y cerrar sesión');
        // Compartir: menú del sistema (WhatsApp, correo, notas…); sin él, se copia la conversación al portapapeles.
        const puedeCompartir = Boolean(navigator.share);
        const compartir = elemento('button', 'chat-salida-compartir');
        const flechas = elemento('i', puedeCompartir ? 'bi bi-share' : 'bi bi-clipboard');
        flechas.setAttribute('aria-hidden', 'true');
        // Compartir cierra después (la copia queda donde se compartió); copiar solo copia, no cierra.
        compartir.append(flechas, puedeCompartir ? (soloChat ? ' Compartir y cerrar el chat' : ' Compartir y cerrar sesión')
            : ' Copiar la conversación');
        compartir.hidden = !datos.texto || (!puedeCompartir && !navigator.clipboard);
        // Salidas al pie, separadas de las opciones de copia: Cancelar (neutral) y Cerrar sin copia (borra).
        const eliminar = elemento('button', 'chat-salida-eliminar', 'Cerrar sin copia');
        eliminar.title = soloChat ? 'Cerrar el chat y borrar la conversación' : 'Cerrar sesión y borrar el chat';
        const cancelar = elemento('button', 'chat-salida-cancelar', 'Cancelar');
        [cambiar, cancelar, eliminar, enviar, compartir, equis].forEach(b => { b.type = 'button'; });
        const pie = elemento('div', 'chat-salida-pie');
        pie.append(cancelar, eliminar);
        acciones.append(enviar, compartir, pie);
        dialogo.append(cabecera, explicacion, destino, campo, estado, acciones);
        document.body.append(dialogo);

        // Cancelar (o Escape): no se cierra la sesión y el chat queda a mano, minimizado.
        dialogo.addEventListener('close', () => {
            dialogo.remove();
            // Desde el botón del chat, cancelar deja la ventana tal como estaba.
            if (saliendo || soloChat) return;
            if (ventana) minimizar(true);
            else abrirVentana(LISTA, true);
            esconder(false);
        });
        cancelar.addEventListener('click', () => dialogo.close());
        equis.addEventListener('click', () => dialogo.close());

        async function salir(respaldar) {
            if (respaldar) {
                if (!correo.value) editarCorreo(false);
                correo.required = true;
                const valido = correo.reportValidity();
                correo.required = false;
                if (!valido) return;
            }
            acciones.querySelectorAll('button').forEach(b => { b.disabled = true; });
            estado.textContent = respaldar ? 'Enviando la copia a tu correo…' : soloChat ? 'Cerrando el chat…' : 'Cerrando sesión…';
            try {
                const respuesta = await fetch(apiSalida, {
                    method: 'POST',
                    headers: { 'Content-Type': 'application/json', [csrfHeader]: csrfToken },
                    body: JSON.stringify({ respaldar, correo: correo.value.trim() })
                });
                if (respuesta.status === 503) throw new Error('No se pudo enviar el correo. Inténtalo de nuevo o cierra sin copia.');
                if (respuesta.status === 429) throw new Error('Espera unos minutos antes de enviar otro respaldo.');
                if (respuesta.status === 422) throw new Error('Revisa el correo electrónico.');
                if (!respuesta.ok) throw new Error('No se pudo completar. Inténtalo de nuevo.');
                if (soloChat) {
                    dialogo.close();
                    cerrarVentana();
                    revisar();
                } else {
                    cerrarSesion(formulario);
                }
            } catch (error) {
                estado.textContent = error.message;
                acciones.querySelectorAll('button').forEach(b => { b.disabled = false; });
            }
        }
        enviar.addEventListener('click', () => salir(true));
        eliminar.addEventListener('click', () => salir(false));
        compartir.addEventListener('click', async () => {
            const titulo = esCliente ? 'Chat con Soporte RescateVial' : 'Chats de RescateVial';
            if (puedeCompartir) {
                try {
                    await navigator.share({ title: titulo, text: datos.texto });
                } catch (error) {
                    if (error.name !== 'AbortError') estado.textContent = 'No se pudo compartir la conversación.';
                    return;
                }
                // Ya quedó guardada donde la compartió: se cierra la sesión sin enviar otra copia.
                salir(false);
                return;
            }
            try {
                await navigator.clipboard.writeText(datos.texto);
                estado.textContent = 'Conversación copiada. Pégala donde quieras guardarla.';
            } catch {
                estado.textContent = 'No se pudo copiar la conversación.';
            }
        });
        dialogo.showModal();
        enviar.focus();
    }

    // Cerrar sesión de la aplicación no pregunta nada sobre el chat: solo olvida la ventana abierta.
    // Las conversaciones siguen su vencimiento normal (24 h) y la copia llega al correo.
    document.addEventListener('submit', evento => {
        const formulario = evento.target;
        if (formulario instanceof HTMLFormElement
            && new URL(formulario.action, location.href).pathname.endsWith('/logout')) guardarVentana(null);
    }, true);

    let guardada = leerVentana();
    // Ventana guardada de otro tipo (p. ej. el chat interno en una cuenta de cliente): no se restaura.
    if (guardada && esCliente !== Boolean(guardada.pagina && guardada.contacto === 'soporte')) {
        if (esCliente || guardada.contacto === 'soporte') guardada = null;
    }
    if (guardada) {
        abrirVentana(guardada);
        if (guardada.escondida || guardada.minimizado) ventana.classList.add('chat-flotante-escondida');
    }
    revisar();
    window.setInterval(revisar, 5000);
    document.addEventListener('visibilitychange', revisar);
})();
