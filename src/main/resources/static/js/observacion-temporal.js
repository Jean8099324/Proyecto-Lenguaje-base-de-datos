(() => {
    const { presencia, panel, chat, administradores, cuentaActual, csrfHeader, csrfParam, csrfToken } = document.currentScript.dataset;
    const limiteConsulta = 600_000;
    // Cada pestaña abierta late cada 5 s; si dejan de llegar latidos, el servidor da al usuario por salido.
    const intervaloLatido = 5_000;
    // Una pestaña oculta y sin uso deja de latir a los 30 min, para que la sesión pueda expirar como siempre.
    const limiteOculta = 1_800_000;
    const pestana = window.crypto?.randomUUID?.() || `${Date.now()}-${Math.random().toString(36).slice(2)}`;
    let ultimaInteraccion = Date.now();

    // Avisa que la pestaña sigue abierta y cuántos segundos lleva sin mouse, teclado, toques ni desplazamiento.
    function latir() {
        const inactivo = Date.now() - ultimaInteraccion;
        if (document.hidden && inactivo >= limiteOculta) return;
        fetch(presencia, {
            method: 'POST', headers: { [csrfHeader]: csrfToken },
            body: new URLSearchParams({ pestana, inactivo: String(Math.floor(inactivo / 1000)) })
        }).catch(() => {});
    }

    function registrarActividad(evento) {
        if (document.hidden || (evento && !evento.isTrusted)) return;
        const quieto = Date.now() - ultimaInteraccion;
        ultimaInteraccion = Date.now();
        // Si estaba quieto (o ausente), se avisa al instante para que vuelva a verse conectado.
        if (quieto >= 60_000) latir();
    }

    // El reloj corre en un Worker: los navegadores frenan los temporizadores de las pestañas en segundo plano.
    function cadaCiertoTiempo(accion, intervalo) {
        try {
            const codigo = `setInterval(() => postMessage(0), ${intervalo});`;
            const reloj = new Worker(URL.createObjectURL(new Blob([codigo], { type: 'text/javascript' })));
            reloj.onmessage = accion;
            reloj.onerror = () => window.setInterval(accion, intervalo);
        } catch {
            window.setInterval(accion, intervalo);
        }
    }

    latir();
    cadaCiertoTiempo(latir, intervaloLatido);
    for (const evento of ['pointermove', 'pointerdown', 'keydown', 'scroll', 'visibilitychange']) {
        document.addEventListener(evento, registrarActividad, { passive: true });
    }
    // Volver con el botón Atrás restaura la página guardada: se avisa de nuevo al instante.
    window.addEventListener('pageshow', evento => {
        registrarActividad(evento);
        if (evento.persisted) latir();
    });
    // Al cerrar la pestaña o cambiar de página. Si en unos segundos no late otra pestaña, el usuario salió.
    window.addEventListener('pagehide', () => {
        navigator.sendBeacon?.(presencia, new URLSearchParams({ pestana, salida: 'true', [csrfParam || '_csrf']: csrfToken }));
    });

    const nombresEstado = { CONECTADO: 'Conectado', AUSENTE: 'Ausente', SALIENDO: 'Desconectándose', DESCONECTADO: 'Desconectado' };
    const clasePresencia = estado => `observacion-presencia-${String(estado || 'CONECTADO').toLowerCase()}`;
    let actualizarAdministradores = () => {};

    function elemento(etiqueta, clase, texto) {
        const nodo = document.createElement(etiqueta);
        if (clase) nodo.className = clase;
        if (texto) nodo.textContent = texto;
        return nodo;
    }

    if (administradores && chat) {
        const grupo = elemento('div', 'observacion-acceso-chat');
        const logos = elemento('div', 'observacion-administradores');
        logos.setAttribute('role', 'group');
        logos.setAttribute('aria-label', 'Personal conectado');
        logos.hidden = true;
        let enlace = document.querySelector('[data-acceso-chat]');
        // Los círculos van al extremo izquierdo de la barra, separados del ícono de chat.
        const izquierda = enlace?.closest('.topbar')?.querySelector('.topbar-left');
        if (izquierda) {
            izquierda.append(logos);
        } else if (enlace) {
            enlace.before(grupo);
        } else {
            grupo.classList.add('observacion-chat-superior');
            enlace = elemento('a', 'topbar-action');
            enlace.href = chat;
            enlace.title = 'Mensajes';
            enlace.setAttribute('aria-label', 'Mensajes');
            const icono = elemento('i', 'bi bi-chat-dots');
            icono.setAttribute('aria-hidden', 'true');
            enlace.append(icono);
            document.body.prepend(grupo);
        }
        if (!izquierda) grupo.append(logos, enlace);

        let consultando = false;
        actualizarAdministradores = async function () {
            if (document.hidden || Date.now() - ultimaInteraccion >= limiteConsulta) {
                logos.hidden = true;
                return;
            }
            if (consultando) return;
            consultando = true;
            try {
                const respuesta = await fetch(administradores, {
                    cache: 'no-store', headers: { Accept: 'application/json' }
                });
                if (!respuesta.ok || respuesta.redirected) throw new Error();
                const activos = await respuesta.json();
                logos.replaceChildren(...activos.map(admin => {
                    const logo = elemento('span', `observacion-logo-admin ${clasePresencia(admin.estado)}`, admin.iniciales);
                    logo.title = nombresEstado[admin.estado] || '';
                    return logo;
                }));
                logos.hidden = activos.length === 0 || document.hidden || Date.now() - ultimaInteraccion >= limiteConsulta;
            } catch {
                logos.hidden = true;
            } finally {
                consultando = false;
            }
        };
        actualizarAdministradores();
        window.setInterval(actualizarAdministradores, 5_000);
        document.addEventListener('visibilitychange', actualizarAdministradores);
    }

    // Para todos (también clientes y despacho): el chat escondido a la derecha vuelve con este borde.
    // El borde derecho abre la ventana de Mensajes, que muestra también quién está conectado y desconectado.
    // (chat-aviso.js atiende el clic por data-acceso-chat; al acercar el mouse, la ventana se precarga.)
    // Es el asa del chat (⋮): escondido, pegada al borde de la pantalla; a la vista, pegada al costado de la ventana.
    const borde = elemento('button', 'observacion-borde');
    const flecha = elemento('i', 'bi bi-grip-vertical observacion-borde-flecha');
    flecha.setAttribute('aria-hidden', 'true');
    borde.append(flecha);
    borde.type = 'button';
    borde.dataset.accesoChat = '';
    borde.title = 'Mensajes';
    borde.setAttribute('aria-label', 'Mostrar u ocultar mensajes');
    if (chat) document.body.append(borde);

    if (!panel) return;



    // Alguien entró o salió: la ventana de Mensajes (si está abierta) actualiza conectados y desconectados.
    function actualizar() {
        document.querySelector('.chat-flotante iframe')?.contentWindow
            ?.postMessage({ tipo: 'rescatevial-presencia' }, location.origin);
    }

    // Tiempo real: la app avisa en el instante en que cambia la presencia de los usuarios.
    // Una sola pestaña (la líder) mantiene la conexión y reparte los eventos a las demás: Chrome admite
    // 6 conexiones por servidor y, con una conexión por pestaña, las páginas se quedaban cargando.
    // El sonido suena una sola vez, en la última pestaña que se mostró; si ninguna está a la vista, en la líder.
    if (window.EventSource) {
        const url = panel.replace(/\/panel$/, '/eventos');
        const miId = Math.random().toString(36).slice(2);
        const visibles = new Map(); // id de pestaña → momento en que se mostró

        const aplicar = (tipo, datos, sonidoEn) => {
            if (tipo === 'servicios') {
                window.dispatchEvent(new Event('rescatevial-servicios'));
                return;
            }
            // Usuarios de la app: la puerta se abre al iniciar sesión y se cierra al salir o cortarse la conexión.
            let cambio = {};
            try {
                cambio = JSON.parse(datos);
            } catch {
                cambio = {};
            }
            if (sonidoEn === miId) {
                const otros = lista => (lista || []).some(cuenta => cuenta !== cuentaActual);
                const efectos = window.rescatevialChatEfectos;
                const entra = otros(cambio.entradas);
                if (entra) efectos?.entrada?.();
                if (otros(cambio.salidas)) window.setTimeout(() => efectos?.salida?.(), entra ? 700 : 0);
            }
            actualizar();
            actualizarAdministradores();
        };

        const canal = window.BroadcastChannel && navigator.locks ? new BroadcastChannel('rescatevial-eventos') : null;
        if (canal) {
            const registrar = aviso => {
                if (aviso.tipo === 'visible') visibles.set(aviso.id, aviso.momento);
                else visibles.delete(aviso.id);
            };
            const avisarVisibilidad = tipo => {
                const aviso = { tipo: tipo || (document.hidden ? 'oculta' : 'visible'), id: miId, momento: Date.now() };
                registrar(aviso);
                canal.postMessage(aviso);
            };
            const pestanaSonido = () => {
                let elegida = miId;
                let momento = -1;
                visibles.forEach((cuando, id) => {
                    if (cuando > momento) {
                        momento = cuando;
                        elegida = id;
                    }
                });
                return elegida;
            };
            canal.onmessage = ({ data }) => {
                if (data.tipo === 'evento') aplicar(data.evento, data.datos, data.sonidoEn);
                else if (data.tipo === 'visible' || data.tipo === 'oculta') registrar(data);
                else if (data.tipo === 'quien-visible' && !document.hidden) avisarVisibilidad('visible');
            };
            document.addEventListener('visibilitychange', () => {
                avisarVisibilidad();
                if (!document.hidden) actualizar();
            });
            window.addEventListener('pagehide', () => avisarVisibilidad('oculta'));
            avisarVisibilidad();

            // El candado lo conserva la pestaña líder mientras siga abierta; al cerrarla, lo toma otra.
            navigator.locks.request('rescatevial-eventos', () => new Promise(() => {
                canal.postMessage({ tipo: 'quien-visible' });
                const eventos = new EventSource(url);
                const repartir = tipo => evento => {
                    const sonidoEn = tipo === 'usuarios' ? pestanaSonido() : null;
                    canal.postMessage({ tipo: 'evento', evento: tipo, datos: evento.data, sonidoEn });
                    aplicar(tipo, evento.data, sonidoEn);
                };
                eventos.addEventListener('usuarios', repartir('usuarios'));
                eventos.addEventListener('servicios', repartir('servicios'));
                eventos.addEventListener('open', () => {
                    canal.postMessage({ tipo: 'evento', evento: 'servicios', datos: '{}' });
                    aplicar('servicios', '{}', null);
                });
            }));
        } else {
            // Navegadores sin BroadcastChannel o Web Locks: solo la pestaña visible se conecta.
            let eventos = null;
            const abrirEventos = () => {
                if (eventos) return;
                eventos = new EventSource(url);
                eventos.addEventListener('usuarios', evento => aplicar('usuarios', evento.data, miId));
                eventos.addEventListener('servicios', evento => aplicar('servicios', evento.data, null));
                eventos.addEventListener('open', () => aplicar('servicios', '{}', null));
            };
            const cerrarEventos = () => {
                eventos?.close();
                eventos = null;
            };
            document.addEventListener('visibilitychange', () => {
                if (document.hidden) {
                    cerrarEventos();
                } else {
                    abrirEventos();
                    actualizar();
                }
            });
            window.addEventListener('pagehide', cerrarEventos);
            if (!document.hidden) abrirEventos();
        }
    }
})();
