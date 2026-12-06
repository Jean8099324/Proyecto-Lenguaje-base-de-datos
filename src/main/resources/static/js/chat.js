(() => {
    const { api, csrfHeader, csrfToken } = document.currentScript.dataset;
    const directorio = document.querySelector('#chat-directorio');
    const filtro = document.querySelector('#chat-filtro');
    const listaContactos = document.querySelector('#chat-contactos');
    const sinContactos = document.querySelector('#chat-sin-contactos');
    const bandeja = document.querySelector('#chat-conversaciones');
    const titulo = document.querySelector('#chat-contacto');
    const historial = document.querySelector('#chat-mensajes');
    const anteriores = document.querySelector('#chat-anteriores');
    const formulario = document.querySelector('#chat-enviar');
    const texto = document.querySelector('#chat-texto');
    const enviar = formulario.querySelector('[type="submit"]');
    const zumbido = document.querySelector('#chat-zumbido');
    const hilo = formulario.closest('.chat-hilo');
    const estado = document.querySelector('#chat-estado');
    const embebido = document.body.classList.contains('chat-embebido');
    // Ventana flotante en modo lista: al elegir un contacto, la ventana (página padre) abre esa conversación.
    const lista = embebido && new URLSearchParams(location.search).has('lista');
    if (lista) document.body.classList.add('chat-lista');
    function elegir(destino) {
        if (lista) parent.postMessage({ tipo: 'rescatevial-chat-abrir', contacto: destino.id, nombre: destino.nombre }, location.origin);
        else abrir(destino);
    }
    const dialogo = document.querySelector('#chat-respaldo');
    const estadoRespaldo = document.querySelector('#chat-respaldo-estado');
    const botonesRespaldo = dialogo.querySelectorAll('button');
    const fecha = new Intl.DateTimeFormat('es-CR', { dateStyle: 'short', timeStyle: 'short' });
    let contacto;
    let mensajes = new Map();
    let firmaBandeja = '';
    let versionHilo = 0;
    let versionBusqueda = 0;
    let solicitudPendiente;
    let actualizando = false;
    let envioEnCurso = false;
    let pendiente = null; // burbuja «Enviando…» del mensaje en curso
    let ultimaInteraccion = Date.now();
    let historialCargado = false;
    let proximoZumbido = 0;
    let contactos = [];
    const particulasNombre = new Set(['de', 'del', 'la', 'las', 'los', 'y', 'e']);

    function nombreVisible(nombre) {
        return nombre.trim().toLocaleLowerCase('es').replace(/[\p{L}\p{M}]+/gu, (palabra, posicion) => {
            if (posicion > 0 && particulasNombre.has(palabra)) return palabra;
            const [inicial, ...resto] = palabra;
            return inicial.toLocaleUpperCase('es') + resto.join('');
        });
    }

    function normalizar(texto) {
        return texto.normalize('NFD').replace(/\p{M}/gu, '').toLocaleLowerCase('es');
    }

    async function consultar(ruta, opciones = {}) {
        const respuesta = await fetch(api + ruta, { cache: 'no-store', ...opciones });
        if (respuesta.redirected || respuesta.status === 401 || respuesta.status === 403) {
            throw new Error('La sesión ya no permite acceder al chat. Vuelve a iniciar sesión.');
        }
        if (respuesta.status === 404) throw new Error('Ese contacto no está disponible.');
        if (respuesta.status === 409) throw new Error('El envío cambió. Inténtalo de nuevo.');
        if (respuesta.status === 429) throw new Error('Espera un momento antes de intentarlo otra vez.');
        if (respuesta.status === 422) throw new Error('Escribe un correo electrónico válido.');
        if (respuesta.status === 503) throw new Error('No se pudo enviar el correo. Inténtalo de nuevo.');
        if (!respuesta.ok) throw new Error('El chat no pudo completar la solicitud. Inténtalo de nuevo.');
        if (respuesta.status !== 204) return respuesta.json();
    }

    function identificador() {
        if (crypto.randomUUID) return crypto.randomUUID();
        const bytes = crypto.getRandomValues(new Uint8Array(16));
        bytes[6] = (bytes[6] & 15) | 64;
        bytes[8] = (bytes[8] & 63) | 128;
        const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
        return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-');
    }

    function crear(etiqueta, contenido) {
        const nodo = document.createElement(etiqueta);
        if (contenido) nodo.textContent = contenido;
        return nodo;
    }

    // Círculo con las iniciales; el color sale del nombre para distinguir a las personas de un vistazo.
    function avatar(nombre) {
        const partes = nombreVisible(nombre).split(/\s+/).filter(p => p && p[0] === p[0].toLocaleUpperCase('es'));
        // Nombre y primer apellido: con cuatro palabras o más, el apellido es la penúltima.
        const apellido = partes.length >= 4 ? partes[partes.length - 2] : partes[1];
        const nodo = crear('span', ((partes[0]?.[0] || '') + (apellido?.[0] || '')).toLocaleUpperCase('es') || '?');
        nodo.className = 'chat-avatar';
        nodo.setAttribute('aria-hidden', 'true');
        let tono = 0;
        for (const letra of nombre) tono = (tono * 31 + letra.codePointAt(0)) % 360;
        nodo.style.setProperty('--tono', tono);
        return nodo;
    }

    async function cargarBandeja() {
        const filas = await consultar('/bandeja');
        const firma = JSON.stringify(filas);
        if (firma === firmaBandeja) return;
        firmaBandeja = firma;
        bandeja.replaceChildren();
        for (const fila of filas) {
            const item = crear('li');
            const boton = crear('button');
            boton.type = 'button';
            boton.setAttribute('aria-pressed', String(fila.contacto === contacto?.id));
            boton.dataset.contacto = fila.contacto;
            boton.append(avatar(fila.nombre), crear('strong', nombreVisible(fila.nombre)), crear('span', fila.ultimoMensaje));
            boton.addEventListener('click', () => elegir({ id: fila.contacto, nombre: fila.nombre }));
            item.append(boton);
            bandeja.append(item);
        }
    }

    function dibujarContactos() {
        const consulta = normalizar(filtro.value.trim());
        listaContactos.replaceChildren();
        for (const persona of contactos) {
            if (consulta && !normalizar(persona.nombre).includes(consulta)) continue;
            const item = crear('li');
            const boton = crear('button');
            boton.type = 'button';
            boton.dataset.contacto = persona.id;
            boton.setAttribute('aria-pressed', String(persona.id === contacto?.id));
            boton.append(avatar(persona.nombre), crear('strong', nombreVisible(persona.nombre)),
                crear('span', persona.equipo ? 'Equipo RescateVial' : 'Cliente'));
            boton.addEventListener('click', () => elegir({ id: persona.id, nombre: persona.nombre }));
            item.append(boton);
            listaContactos.append(item);
        }
        sinContactos.hidden = listaContactos.childElementCount > 0;
    }

    async function cargarContactos() {
        try {
            contactos = await consultar('/contactos');
            dibujarContactos();
        } catch (error) {
            estado.textContent = error.message;
        }
    }

    function dibujarMensajes(recientes, alFondo) {
        const cercaDelFondo = historial.scrollHeight - historial.clientHeight - historial.scrollTop < 48;
        const altura = historial.scrollHeight;
        const posicion = historial.scrollTop;
        const filas = [...mensajes.values()].sort((a, b) => a.id - b.id);
        historial.replaceChildren();
        for (const mensaje of filas) {
            const fila = crear('li');
            fila.className = mensaje.propio ? 'chat-mensaje chat-propio' : 'chat-mensaje';
            const hora = crear('time', fecha.format(new Date(mensaje.enviado)));
            hora.dateTime = mensaje.enviado;
            if (mensaje.zumbido) fila.classList.add('chat-aviso-zumbido');
            fila.append(crear('p', mensaje.zumbido ? (mensaje.propio ? 'Enviaste un zumbido' : 'Recibiste un zumbido') : mensaje.texto), hora);
            historial.append(fila);
        }
        // El mensaje que se está enviando sigue a la vista aunque llegue una actualización mientras tanto.
        if (pendiente) historial.append(pendiente);
        historial.scrollTop = alFondo || (recientes && cercaDelFondo)
            ? historial.scrollHeight : recientes ? posicion : posicion + historial.scrollHeight - altura;
    }

    async function cargarMensajes(destino, version, antes, alFondo = false) {
        const ruta = '/mensajes/' + destino.id + (antes ? '?antes=' + antes : '');
        const filas = await consultar(ruta);
        if (version !== versionHilo) return;
        if (antes || mensajes.size === 0) anteriores.hidden = filas.length < 50;
        let nuevos = false;
        let llegoZumbido = false;
        let llegoMensaje = false;
        for (const fila of filas) {
            if (!mensajes.has(fila.id)) {
                nuevos = true;
                llegoZumbido ||= historialCargado && !antes && fila.zumbido && !fila.propio;
                llegoMensaje ||= historialCargado && !antes && !fila.zumbido && !fila.propio;
            }
            mensajes.set(fila.id, fila);
        }
        if (!antes) historialCargado = true;
        if (nuevos) dibujarMensajes(!antes, alFondo);
        const efectos = window.rescatevialChatEfectos;
        if (llegoZumbido && !document.hidden) {
            estado.textContent = 'Zumbido de ' + nombreVisible(destino.nombre);
            efectos?.zumbido(embebido ? null : document.querySelector('.chat-pagina'));
            // En la ventana flotante se sacude la ventana completa de la página que la contiene.
            if (embebido) parent.postMessage({ tipo: 'rescatevial-zumbido' }, location.origin);
        } else if (llegoMensaje && !document.hidden) {
            efectos?.aviso();
        }
    }

    async function abrir(destino) {
        if (envioEnCurso) return;
        versionBusqueda++;
        if (contacto?.id === destino.id) return;
        const version = ++versionHilo;
        contacto = destino;
        mensajes = new Map();
        historialCargado = false;
        titulo.textContent = nombreVisible(destino.nombre);
        historial.replaceChildren();
        anteriores.hidden = true;
        texto.value = '';
        solicitudPendiente = undefined;
        formulario.hidden = false;
        estado.textContent = '';
        for (const boton of document.querySelectorAll('#chat-conversaciones button, #chat-contactos button')) {
            boton.setAttribute('aria-pressed', String(Number(boton.dataset.contacto) === destino.id));
        }
        try {
            await cargarMensajes(destino, version, null, true);
        } catch (error) {
            if (version === versionHilo) estado.textContent = error.message;
        }
    }

    async function buscarContacto(nombre) {
        const version = ++versionBusqueda;
        try {
            const destino = await consultar('/contacto?' + new URLSearchParams({ cuenta: nombre }));
            if (version === versionBusqueda) await abrir(destino);
        } catch (error) {
            if (version === versionBusqueda) estado.textContent = error.message;
        }
    }

    // La ventana flotante abre la conversación por id: primero en la bandeja y, si aún no hay conversación
    // (contacto nuevo elegido en la lista), en el directorio de contactos.
    async function abrirPorId(id) {
        try {
            const fila = (await consultar('/bandeja')).find(conversacion => conversacion.contacto === id);
            const persona = fila ? null : (await consultar('/contactos')).find(contactoDirectorio => contactoDirectorio.id === id);
            if (fila || persona) await abrir({ id, nombre: fila ? fila.nombre : persona.nombre });
            else estado.textContent = 'Ese contacto no está disponible.';
        } catch (error) {
            estado.textContent = error.message;
        }
    }

    filtro.addEventListener('input', dibujarContactos);
    anteriores.addEventListener('click', async () => {
        const version = versionHilo;
        anteriores.disabled = true;
        try {
            await cargarMensajes(contacto, version, Math.min(...mensajes.keys()));
        } catch (error) {
            if (version === versionHilo) estado.textContent = error.message;
        } finally {
            anteriores.disabled = false;
        }
    });
    function actualizarBotones() {
        enviar.disabled = envioEnCurso;
        zumbido.disabled = envioEnCurso || Date.now() < proximoZumbido;
    }

    async function enviarAlContacto(esZumbido) {
        const mensaje = esZumbido ? '' : texto.value.trim();
        if ((!esZumbido && !mensaje) || !contacto || envioEnCurso) return;
        envioEnCurso = true;
        actualizarBotones();
        estado.textContent = '';
        // Se puede seguir escribiendo el siguiente mensaje mientras este se envía.
        // Se muestra al instante como «Enviando…» y el cuadro queda libre; si falla, el texto vuelve al cuadro.
        if (!esZumbido) {
            pendiente = crear('li');
            pendiente.className = 'chat-mensaje chat-propio chat-enviando';
            pendiente.append(crear('p', mensaje), crear('time', 'Enviando…'));
            historial.append(pendiente);
            historial.scrollTop = historial.scrollHeight;
            texto.value = '';
        }
        try {
            if (!esZumbido && solicitudPendiente?.mensaje !== mensaje) {
                solicitudPendiente = { mensaje, id: identificador() };
            }
            const solicitud = esZumbido
                ? { zumbido: true, solicitud: identificador() }
                : { texto: mensaje, solicitud: solicitudPendiente.id };
            await consultar('/mensajes/' + contacto.id, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json', [csrfHeader]: csrfToken },
                body: JSON.stringify(solicitud)
            });
            if (esZumbido) {
                proximoZumbido = Date.now() + 10_000;
                setTimeout(actualizarBotones, 10_000);
                estado.textContent = 'Zumbido enviado.';
            } else {
                solicitudPendiente = undefined;
            }
            await Promise.all([cargarBandeja(), cargarMensajes(contacto, versionHilo, null, true)]);
        } catch (error) {
            estado.textContent = error.message;
            // Mismo texto = misma solicitud: al reintentar no se duplica el mensaje.
            if (!esZumbido && !texto.value) texto.value = mensaje;
        } finally {
            pendiente?.remove();
            pendiente = null;
            envioEnCurso = false;
            actualizarBotones();
            texto.readOnly = false;
            if (!esZumbido) texto.focus();
        }
    }

    formulario.addEventListener('submit', evento => {
        evento.preventDefault();
        enviarAlContacto(false);
    });
    zumbido.addEventListener('click', () => enviarAlContacto(true));

    function registrarInteraccion() {
        const volver = Date.now() - ultimaInteraccion > 300_000;
        ultimaInteraccion = Date.now();
        if (volver) actualizar();
    }

    async function actualizar() {
        if (actualizando || document.hidden || envioEnCurso || (!embebido && Date.now() - ultimaInteraccion > 300_000)) return;
        actualizando = true;
        try {
            const lecturas = [cargarBandeja()];
            if (contacto) lecturas.push(cargarMensajes(contacto, versionHilo));
            await Promise.all(lecturas);
        } catch (error) {
            estado.textContent = error.message;
        } finally {
            actualizando = false;
        }
    }

    // Conversación abierta desde un usuario concreto: no se ofrece buscar otros contactos.
    function abrirDesdeEnlace() {
        const cuentaEnlace = location.hash.slice(1);
        if (!cuentaEnlace) return false;
        directorio.hidden = true;
        const porId = /^contacto-(\d+)$/.exec(cuentaEnlace);
        if (porId) {
            abrirPorId(Number(porId[1]));
        } else {
            try {
                buscarContacto(decodeURIComponent(cuentaEnlace));
            } catch {
                estado.textContent = 'No se pudo abrir ese contacto.';
            }
        }
        history.replaceState(null, '', location.pathname + location.search);
        return true;
    }

    // Al cerrar o volver: se pregunta si se respalda la conversación abierta en el correo.
    // Sí: se envía al correo y se borra. No: se borra. Escape: se queda en el chat.
    let alSalir = null;
    let respaldo = null;
    const correoRespaldo = document.querySelector('#chat-respaldo-correo');
    const compartir = document.querySelector('#chat-respaldo-compartir');
    // En el teléfono se puede compartir la conversación (WhatsApp, correo, notas...) con el menú del sistema.
    const puedeCompartir = Boolean(navigator.share) && window.matchMedia('(pointer: coarse)').matches;

    function preguntarAlSalir(continuar) {
        if (!contacto || mensajes.size === 0 || !dialogo.showModal) return false;
        alSalir = continuar;
        respaldo = null;
        document.querySelector('#chat-respaldo-contacto').textContent = nombreVisible(contacto.nombre);
        estadoRespaldo.textContent = '';
        correoRespaldo.value = '';
        compartir.hidden = !puedeCompartir;
        dialogo.showModal();
        // Se precarga el correo registrado y el texto, para que Compartir abra el menú al instante.
        const id = contacto.id;
        consultar('/conversaciones/' + id + '/respaldo').then(datos => {
            if (contacto?.id !== id || !dialogo.open) return;
            respaldo = datos;
            if (!correoRespaldo.value) correoRespaldo.value = datos.correo || '';
            if (!datos.correo) estadoRespaldo.textContent = 'No tienes un correo registrado. Escribe uno para recibir el respaldo.';
        }).catch(error => { estadoRespaldo.textContent = error.message; });
        return true;
    }

    async function compartirConversacion() {
        if (!respaldo) {
            estadoRespaldo.textContent = 'Preparando la conversación, inténtalo de nuevo en un momento.';
            return;
        }
        try {
            await navigator.share({ title: 'Chat con ' + nombreVisible(respaldo.contacto), text: respaldo.texto });
        } catch (error) {
            if (error.name !== 'AbortError') estadoRespaldo.textContent = 'No se pudo compartir la conversación.';
            return;
        }
        await salir(false);
    }

    async function salir(respaldar) {
        const encabezados = { [csrfHeader]: csrfToken };
        if (respaldar) {
            correoRespaldo.required = true;
            const valido = correoRespaldo.reportValidity();
            correoRespaldo.required = false;
            if (!valido) return;
        }
        botonesRespaldo.forEach(boton => boton.disabled = true);
        try {
            if (respaldar) {
                estadoRespaldo.textContent = 'Enviando el respaldo a tu correo…';
                await consultar('/conversaciones/' + contacto.id + '/respaldo', {
                    method: 'POST',
                    headers: { ...encabezados, 'Content-Type': 'application/json' },
                    body: JSON.stringify({ correo: correoRespaldo.value.trim() })
                });
            }
            await consultar('/conversaciones/' + contacto.id, { method: 'DELETE', headers: encabezados });
            const continuar = alSalir;
            alSalir = null;
            dialogo.close();
            continuar?.();
        } catch (error) {
            estadoRespaldo.textContent = error.message;
        } finally {
            botonesRespaldo.forEach(boton => boton.disabled = false);
        }
    }

    document.querySelector('#chat-respaldo-si').addEventListener('click', () => salir(true));
    document.querySelector('#chat-respaldo-no').addEventListener('click', () => salir(false));
    compartir.addEventListener('click', compartirConversacion);
    dialogo.addEventListener('cancel', () => { alSalir = null; });

    const volver = document.querySelector('.chat-cabecera a');
    volver.addEventListener('click', evento => {
        if (preguntarAlSalir(() => { location.href = volver.href; })) evento.preventDefault();
    });

    // Ventana flotante: su botón × pide permiso para cerrar.
    window.addEventListener('message', evento => {
        if (evento.origin !== location.origin || evento.source !== parent || evento.data?.tipo !== 'rescatevial-cerrar-chat') return;
        const avisar = tipo => parent.postMessage({ tipo }, location.origin);
        if (preguntarAlSalir(() => avisar('rescatevial-chat-cerrado'))) avisar('rescatevial-chat-preguntando');
        else avisar('rescatevial-chat-cerrado');
    });

    // La ventana flotante pide el foco cuando la abrió el usuario: cursor en el mensaje (o en el buscador, en la lista).
    let quiereFoco = false;
    function enfocar() {
        if (lista) filtro.focus({ preventScroll: true });
        else if (!formulario.hidden) texto.focus({ preventScroll: true });
        else return false;
        return true;
    }
    window.addEventListener('message', evento => {
        if (evento.origin !== location.origin || evento.source !== parent || evento.data?.tipo !== 'rescatevial-enfocar') return;
        quiereFoco = !enfocar();
    });
    new MutationObserver(() => { if (quiereFoco && enfocar()) quiereFoco = false; })
        .observe(formulario, { attributes: true, attributeFilter: ['hidden'] });

    // Enter envía; Shift+Enter hace salto de línea (y no se envía mientras se compone un acento o carácter especial).
    texto.addEventListener('keydown', evento => {
        if (evento.key !== 'Enter' || evento.shiftKey || evento.isComposing) return;
        evento.preventDefault();
        formulario.requestSubmit();
    });

    if (!abrirDesdeEnlace()) cargarContactos();
    // El panel lateral también enlaza a /chat#cuenta estando ya en esta página.
    window.addEventListener('hashchange', abrirDesdeEnlace);
    actualizar();
    setInterval(actualizar, 5000);
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden) registrarInteraccion();
    });
    for (const evento of ['pointerdown', 'keydown']) {
        document.addEventListener(evento, registrarInteraccion, { passive: true });
    }
})();
