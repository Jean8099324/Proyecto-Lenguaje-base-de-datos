// Llamadas de voz del chat del equipo (WebRTC). El servidor solo pasa las señales para conectar;
// el audio va directo entre los dos navegadores. Corre en todas las páginas del equipo para poder recibir llamadas.
(() => {
    const { api, csrfHeader, csrfToken } = document.currentScript.dataset;
    const SERVIDORES_ICE = [{ urls: 'stun:stun.l.google.com:19302' }];
    const ESPERA_RESPUESTA = 30_000;
    let ultimo = 0;
    let llamada = null; // { id, contacto, nombre, saliente, estado, conexion, microfono, oferta, inicio }
    const terminadas = new Set();
    let panel;
    let relojPanel;
    let relojTono;
    let audioContexto;

    // ---------- Señales ----------
    function senal(contacto, id, tipo, datos = null, alSalir = false) {
        return fetch(api + '/llamadas/' + contacto, {
            method: 'POST',
            keepalive: alSalir,
            headers: { 'Content-Type': 'application/json', [csrfHeader]: csrfToken },
            body: JSON.stringify({ llamada: id, tipo, datos })
        }).then(respuesta => {
            if (!respuesta.ok) throw new Error('No se pudo comunicar la llamada.');
        });
    }

    // Una sola pestaña (la que tiene el candado) espera las señales con una consulta larga y las reparte a las
    // demás; si esa pestaña se cierra, otra toma el candado. Sin temporizadores: funciona en segundo plano.
    const canal = window.BroadcastChannel ? new BroadcastChannel('rescatevial-llamadas') : null;
    canal?.addEventListener('message', evento => procesar(evento.data));

    async function escuchar() {
        for (;;) {
            try {
                const respuesta = await fetch(api + '/llamadas?esperar=true&desde=' + ultimo, { cache: 'no-store' });
                if (respuesta.redirected || respuesta.status === 401 || respuesta.status === 403) return;
                if (respuesta.ok) {
                    const { ultimo: numero, senales } = await respuesta.json();
                    ultimo = numero;
                    if (senales.length) {
                        procesar(senales);
                        canal?.postMessage(senales);
                    }
                    continue;
                }
            } catch {
                // Sin conexión o la aplicación se reinicia: se reintenta en un momento.
            }
            await new Promise(listo => setTimeout(listo, 3000));
        }
    }

    function iniciar() {
        if (navigator.locks && canal) navigator.locks.request('rescatevial-llamadas', () => escuchar());
        else escuchar();
    }

    function procesar(senales) {
        // Llamadas que ya terminaron (o que otra pestaña ya atendió): no deben sonar al abrir la página.
        for (const item of senales) {
            if (item.tipo !== 'oferta') terminadas.add(item.llamada);
        }
        for (const item of senales) {
            if (item.propia) {
                // Otra pestaña de este usuario contestó, rechazó o colgó: aquí deja de sonar.
                if (item.tipo !== 'oferta' && llamada?.id === item.llamada && !llamada.conexion) cerrar('');
                if (item.tipo === 'oferta' && llamada?.id !== item.llamada) terminadas.add(item.llamada);
                continue;
            }
            if (item.tipo === 'oferta') recibirOferta(item);
            else if (llamada?.id === item.llamada) {
                if (item.tipo === 'respuesta') recibirRespuesta(item.datos);
                else if (item.tipo === 'rechazar') cerrar('Llamada rechazada');
                else if (item.tipo === 'ocupado') cerrar('Está en otra llamada');
                else if (item.tipo === 'colgar') cerrar(llamada.estado === 'sonando' ? 'Llamada perdida' : 'Llamada finalizada');
            }
        }
    }

    function recibirOferta(item) {
        if (terminadas.has(item.llamada) || Date.now() - item.enviada > ESPERA_RESPUESTA) return;
        if (llamada) {
            if (llamada.id !== item.llamada) senal(item.contacto, item.llamada, 'ocupado').catch(() => {});
            return;
        }
        llamada = { id: item.llamada, contacto: item.contacto, nombre: item.nombre, saliente: false, estado: 'sonando', oferta: item.datos };
        mostrar();
        sonar('entrante');
        avisarFuera(item.nombre);
        // La ventana flotante del chat se abre en la conversación de quien llama (chat-aviso.js).
        dispatchEvent(new CustomEvent('rescatevial-llamada-entrante', { detail: { contacto: item.contacto, nombre: item.nombre } }));
        // Si nadie contesta, el que llama cuelga a los 30 s; por si esa señal no llega, se cierra igual.
        const id = llamada.id;
        setTimeout(() => { if (llamada?.id === id && llamada.estado === 'sonando') cerrar('Llamada perdida'); }, ESPERA_RESPUESTA + 5000);
    }

    // ---------- Conexión ----------
    async function preparar() {
        const microfono = await navigator.mediaDevices.getUserMedia({ audio: { echoCancellation: true, noiseSuppression: true } });
        const conexion = new RTCPeerConnection({ iceServers: SERVIDORES_ICE });
        microfono.getTracks().forEach(pista => conexion.addTrack(pista, microfono));
        const remoto = new Audio();
        remoto.autoplay = true;
        conexion.addEventListener('track', evento => { remoto.srcObject = evento.streams[0]; remoto.play().catch(() => {}); });
        conexion.addEventListener('connectionstatechange', () => {
            if (llamada?.conexion !== conexion) return;
            if (conexion.connectionState === 'connected' && llamada.estado !== 'activa') {
                llamada.estado = 'activa';
                llamada.inicio = Date.now();
                callar();
                mostrar();
            } else if (conexion.connectionState === 'failed') {
                senal(llamada.contacto, llamada.id, 'colgar').catch(() => {});
                cerrar('Se perdió la conexión');
            }
        });
        Object.assign(llamada, { conexion, microfono, remoto });
        return conexion;
    }

    // Se espera a reunir las rutas de red y se envía todo junto (una sola señal por lado).
    function rutasListas(conexion) {
        if (conexion.iceGatheringState === 'complete') return Promise.resolve();
        return new Promise(listo => {
            const fin = () => { if (conexion.iceGatheringState === 'complete') listo(); };
            conexion.addEventListener('icegatheringstatechange', fin);
            setTimeout(listo, 3000);
        });
    }

    async function llamar(destino) {
        if (llamada) {
            avisar(llamada.contacto === destino.id ? 'Ya estás en llamada con esta persona.' : 'Termina la llamada actual primero.');
            return;
        }
        if (!navigator.mediaDevices?.getUserMedia || !window.RTCPeerConnection) {
            avisar('Este navegador no permite llamadas.');
            return;
        }
        pedirNotificaciones();
        const id = crypto.randomUUID ? crypto.randomUUID() : nuevoId();
        llamada = { id, contacto: destino.id, nombre: destino.nombre, saliente: true, estado: 'preparando' };
        mostrar();
        try {
            const conexion = await preparar();
            await conexion.setLocalDescription(await conexion.createOffer());
            await rutasListas(conexion);
            if (llamada?.id !== id) return;
            await senal(destino.id, id, 'oferta', conexion.localDescription.sdp);
            llamada.estado = 'llamando';
            mostrar();
            sonar('saliente');
            setTimeout(() => {
                if (llamada?.id === id && llamada.estado === 'llamando') {
                    senal(destino.id, id, 'colgar').catch(() => {});
                    cerrar('No contestó');
                }
            }, ESPERA_RESPUESTA);
        } catch (error) {
            if (llamada?.id === id) cerrar(error.name === 'NotAllowedError'
                ? 'Permite el micrófono para llamar.' : 'No se pudo iniciar la llamada.');
        }
    }

    async function contestar() {
        if (!llamada || llamada.estado !== 'sonando') return;
        const { id, contacto } = llamada;
        pedirNotificaciones();
        llamada.estado = 'conectando';
        callar();
        mostrar();
        try {
            const conexion = await preparar();
            await conexion.setRemoteDescription({ type: 'offer', sdp: llamada.oferta });
            await conexion.setLocalDescription(await conexion.createAnswer());
            await rutasListas(conexion);
            if (llamada?.id !== id) return;
            await senal(contacto, id, 'respuesta', conexion.localDescription.sdp);
        } catch (error) {
            if (llamada?.id !== id) return;
            senal(contacto, id, 'colgar').catch(() => {});
            cerrar(error.name === 'NotAllowedError' ? 'Permite el micrófono para contestar.' : 'No se pudo conectar la llamada.');
        }
    }

    async function recibirRespuesta(sdp) {
        if (!llamada?.saliente || llamada.estado !== 'llamando') return;
        llamada.estado = 'conectando';
        callar();
        mostrar();
        try {
            await llamada.conexion.setRemoteDescription({ type: 'answer', sdp });
        } catch {
            senal(llamada.contacto, llamada.id, 'colgar').catch(() => {});
            cerrar('No se pudo conectar la llamada.');
        }
    }

    function colgar() {
        if (!llamada) return;
        const tipo = llamada.estado === 'sonando' ? 'rechazar' : 'colgar';
        senal(llamada.contacto, llamada.id, tipo).catch(() => {});
        cerrar(tipo === 'rechazar' ? '' : 'Llamada finalizada');
    }

    function cerrar(mensaje) {
        if (!llamada) return;
        terminadas.add(llamada.id);
        callar();
        llamada.microfono?.getTracks().forEach(pista => pista.stop());
        llamada.conexion?.close();
        if (llamada.remoto) llamada.remoto.srcObject = null;
        const duracion = llamada.inicio ? ' · ' + tiempo(Date.now() - llamada.inicio) : '';
        llamada = null;
        if (mensaje) {
            avisar(mensaje + duracion);
        } else {
            esconder();
        }
    }

    // Al salir de la página la llamada se corta: se avisa a la otra persona.
    addEventListener('pagehide', () => {
        if (llamada && llamada.estado !== 'preparando') {
            senal(llamada.contacto, llamada.id, llamada.estado === 'sonando' ? 'rechazar' : 'colgar', null, true).catch(() => {});
        }
    });

    // ---------- Panel ----------
    function crear(etiqueta, clase, texto) {
        const nodo = document.createElement(etiqueta);
        if (clase) nodo.className = clase;
        if (texto) nodo.textContent = texto;
        return nodo;
    }

    function boton(clase, icono, etiqueta, accion) {
        const nodo = crear('button', 'llamada-boton ' + clase);
        nodo.type = 'button';
        nodo.title = etiqueta;
        nodo.setAttribute('aria-label', etiqueta);
        const figura = crear('i', 'bi ' + icono);
        figura.setAttribute('aria-hidden', 'true');
        nodo.append(figura);
        nodo.addEventListener('click', accion);
        return nodo;
    }

    function asegurarPanel() {
        if (panel) return panel;
        panel = crear('div', 'llamada-panel');
        panel.setAttribute('role', 'dialog');
        panel.setAttribute('aria-live', 'polite');
        panel.hidden = true;
        panel.addEventListener('pointerdown', () => {
            contexto();
            if (llamada?.estado === 'sonando') setTimeout(() => { if (llamada?.estado === 'sonando') panel.querySelector('.llamada-estado').textContent = textoEstado(); }, 300);
        });
        document.body.append(panel);
        return panel;
    }

    function mostrar() {
        asegurarPanel();
        clearInterval(relojPanel);
        const icono = crear('i', 'bi bi-telephone-fill llamada-icono');
        icono.setAttribute('aria-hidden', 'true');
        const nombre = crear('strong', 'llamada-nombre', nombreVisible(llamada.nombre));
        const estado = crear('span', 'llamada-estado', textoEstado());
        const datos = crear('div', 'llamada-datos');
        datos.append(nombre, estado);
        const acciones = crear('div', 'llamada-acciones');
        if (llamada.estado === 'sonando') {
            acciones.append(boton('llamada-contestar', 'bi-telephone-fill', 'Contestar', contestar));
        }
        if (llamada.estado === 'activa' && llamada.microfono) {
            const silenciado = !llamada.microfono.getAudioTracks()[0]?.enabled;
            const silencio = boton('llamada-silencio', silenciado ? 'bi-mic-mute-fill' : 'bi-mic-fill',
                silenciado ? 'Activar micrófono' : 'Silenciar micrófono', () => {
                    llamada.microfono.getAudioTracks().forEach(pista => { pista.enabled = !pista.enabled; });
                    mostrar();
                });
            silencio.setAttribute('aria-pressed', String(silenciado));
            acciones.append(silencio);
        }
        acciones.append(boton('llamada-colgar', 'bi-telephone-x-fill', llamada.estado === 'sonando' ? 'Rechazar' : 'Colgar', colgar));
        panel.className = 'llamada-panel' + (llamada.estado === 'sonando' ? ' llamada-sonando' : '');
        panel.setAttribute('aria-label', 'Llamada con ' + nombreVisible(llamada.nombre));
        panel.replaceChildren(icono, datos, acciones);
        panel.hidden = false;
        if (llamada.estado === 'activa') relojPanel = setInterval(() => { estado.textContent = textoEstado(); }, 1000);
    }

    function textoEstado() {
        switch (llamada.estado) {
            case 'preparando': return 'Preparando micrófono…';
            case 'llamando': return 'Llamando…';
            case 'sonando': return sonidoBloqueado() ? 'Llamada entrante · toca aquí para oír el timbre' : 'Llamada entrante';
            case 'conectando': return 'Conectando…';
            default: return tiempo(Date.now() - llamada.inicio);
        }
    }

    function avisar(mensaje) {
        asegurarPanel();
        clearInterval(relojPanel);
        panel.className = 'llamada-panel llamada-aviso';
        panel.replaceChildren(crear('span', 'llamada-estado', mensaje));
        panel.hidden = false;
        relojPanel = setTimeout(esconder, 4000);
    }

    function esconder() {
        clearInterval(relojPanel);
        if (panel && !llamada) panel.hidden = true;
    }

    function tiempo(milisegundos) {
        const segundos = Math.floor(milisegundos / 1000);
        return Math.floor(segundos / 60) + ':' + String(segundos % 60).padStart(2, '0');
    }

    function nombreVisible(nombre) {
        return nombre.trim().toLocaleLowerCase('es').replace(/[\p{L}\p{M}]+/gu, palabra => palabra[0].toLocaleUpperCase('es') + palabra.slice(1));
    }

    function nuevoId() {
        const bytes = crypto.getRandomValues(new Uint8Array(16));
        bytes[6] = (bytes[6] & 15) | 64;
        bytes[8] = (bytes[8] & 63) | 128;
        const hex = Array.from(bytes, byte => byte.toString(16).padStart(2, '0')).join('');
        return [hex.slice(0, 8), hex.slice(8, 12), hex.slice(12, 16), hex.slice(16, 20), hex.slice(20)].join('-');
    }

    // ---------- Tonos ----------
    function contexto() {
        const Contexto = window.AudioContext || window.webkitAudioContext;
        if (!Contexto) return null;
        audioContexto ||= new Contexto();
        if (audioContexto.state === 'suspended') audioContexto.resume().catch(() => {});
        return audioContexto;
    }
    for (const evento of ['pointerdown', 'keydown']) {
        document.addEventListener(evento, () => contexto(), { once: true, passive: true });
    }

    function pitido(frecuencias, duracion, volumen) {
        const ctx = contexto();
        if (!ctx) return;
        const t = ctx.currentTime;
        const ganancia = ctx.createGain();
        ganancia.gain.setValueAtTime(0.0001, t);
        ganancia.gain.exponentialRampToValueAtTime(volumen, t + 0.03);
        ganancia.gain.setValueAtTime(volumen, t + duracion - 0.05);
        ganancia.gain.exponentialRampToValueAtTime(0.0001, t + duracion);
        ganancia.connect(ctx.destination);
        for (const frecuencia of frecuencias) {
            const oscilador = ctx.createOscillator();
            oscilador.frequency.setValueAtTime(frecuencia, t);
            oscilador.connect(ganancia);
            oscilador.start(t);
            oscilador.stop(t + duracion + 0.02);
        }
    }

    // Entrante: dos timbres cortos cada 2 s. Saliente: tono de espera de 1 s cada 3 s.
    function sonar(tipo) {
        callar();
        const tocar = tipo === 'entrante'
            ? () => { pitido([880, 1320], 0.35, 0.18); setTimeout(() => pitido([880, 1320], 0.35, 0.18), 450); }
            : () => pitido([425], 1, 0.08);
        tocar();
        relojTono = setInterval(tocar, tipo === 'entrante' ? 2000 : 3000);
        if (tipo === 'entrante') navigator.vibrate?.([300, 200, 300]);
    }

    function callar() {
        clearInterval(relojTono);
        clearInterval(relojTitulo);
        if (tituloOriginal !== null) document.title = tituloOriginal;
        tituloOriginal = null;
        notificacion?.close();
        notificacion = null;
    }

    // Fuera de la vista (otra pestaña u otra ventana) o sin sonido: el título de la pestaña parpadea y,
    // si la persona dio permiso, sale una notificación del sistema.
    let relojTitulo;
    let tituloOriginal = null;
    let notificacion = null;
    function avisarFuera(nombre) {
        tituloOriginal = document.title;
        const aviso = '📞 Llamada de ' + nombreVisible(nombre);
        let alterno = false;
        document.title = aviso;
        relojTitulo = setInterval(() => { alterno = !alterno; document.title = alterno ? tituloOriginal : aviso; }, 1000);
        if (window.Notification?.permission === 'granted' && (document.hidden || !document.hasFocus())) {
            notificacion = new Notification('Llamada entrante', { body: nombreVisible(nombre) + ' te está llamando', tag: 'rescatevial-llamada', requireInteraction: true });
            notificacion.addEventListener('click', () => { window.focus(); notificacion?.close(); });
        }
    }

    // El permiso de notificaciones se pide al usar las llamadas (al llamar o contestar), nunca de sorpresa.
    function pedirNotificaciones() {
        if (window.Notification?.permission === 'default') Notification.requestPermission().catch(() => {});
    }

    // Sin un toque previo en la página el navegador no deja sonar el timbre.
    function sonidoBloqueado() {
        return !audioContexto || audioContexto.state !== 'running';
    }

    window.rescatevialLlamadas = { llamar };
    iniciar();
})();
