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
        logos.setAttribute('aria-label', 'Administradores conectados');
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

    if (!panel) return;


    const borde = elemento('button', 'observacion-borde', '‹');
    borde.type = 'button';
    borde.setAttribute('aria-label', 'Abrir panel de observación');
    borde.setAttribute('aria-controls', 'observacion-temporal');
    borde.setAttribute('aria-expanded', 'false');

    const lateral = elemento('aside', 'observacion-panel');
    lateral.id = 'observacion-temporal';
    lateral.setAttribute('aria-labelledby', 'observacion-titulo');
    lateral.inert = true;

    const encabezado = elemento('header', 'observacion-encabezado');
    const titulo = elemento('h2');
    const iconoTitulo = elemento('i', 'bi bi-people');
    iconoTitulo.setAttribute('aria-hidden', 'true');
    titulo.append(iconoTitulo, ' Conexiones');
    titulo.id = 'observacion-titulo';
    const cerrar = elemento('button', 'observacion-cerrar', '×');
    cerrar.type = 'button';
    cerrar.setAttribute('aria-label', 'Cerrar panel de observación');
    encabezado.append(titulo, cerrar);

    const estado = elemento('p', 'observacion-estado', 'Cargando…');
    estado.setAttribute('role', 'status');
    const conexiones = elemento('ul', 'observacion-conexiones');
    const conectados = elemento('ul', 'observacion-personas');
    const desconectados = elemento('ul', 'observacion-personas');
    const noConectados = elemento('p', 'observacion-vacio', 'No hay usuarios conectados.');
    const noDesconectados = elemento('p', 'observacion-vacio', 'No hay usuarios desconectados.');
    lateral.append(encabezado, estado, elemento('h3', '', 'Conexiones SSH'), conexiones,
        elemento('h3', 'observacion-grupo', 'Conectados'), noConectados, conectados,
        elemento('h3', 'observacion-grupo', 'Desconectados'), noDesconectados, desconectados);
    document.body.append(borde, lateral);

    function mostrarConexiones(datos) {
        conexiones.replaceChildren();
        if (!datos.sshDisponible) {
            conexiones.append(elemento('li', '', 'Estado de SSH no disponible.'));
        } else if (datos.conexiones.length === 0) {
            conexiones.append(elemento('li', '', 'No hay conexiones SSH activas.'));
        }
        for (const conexion of datos.conexiones) {
            const fila = elemento('li', conexion.atenuada ? 'observacion-atenuada' : '');
            const estadoConexion = conexion.activa ? 'Conexión activa' : 'Conexión reciente';
            fila.append(elemento('strong', '', conexion.origen || estadoConexion),
                elemento('span', '', `IP ${conexion.direccion}`));
            if (conexion.origen && !conexion.activa) fila.append(elemento('span', '', estadoConexion));
            conexiones.append(fila);
        }
    }

    let ultimaListaPersonas = '';

    const particulasNombre = new Set(['de', 'del', 'la', 'las', 'los', 'y', 'e']);

    function nombreVisible(nombre) {
        return nombre.trim().toLocaleLowerCase('es').replace(/[\p{L}\p{M}]+/gu, (palabra, posicion) => {
            if (posicion > 0 && particulasNombre.has(palabra)) return palabra;
            const [inicial, ...resto] = palabra;
            return inicial.toLocaleUpperCase('es') + resto.join('');
        });
    }

    function inicialesPersona(persona) {
        if (persona.iniciales) return persona.iniciales;
        const palabras = persona.nombre.trim().match(/[\p{L}\p{N}]+/gu) || [];
        if (palabras.length === 0) return '?';
        const primera = Array.from(palabras[0])[0];
        const ultima = palabras.length > 1 ? Array.from(palabras.at(-1))[0] : '';
        return (primera + ultima).toLocaleUpperCase('es');
    }

    function mostrarPersonas(datos) {
        const lista = JSON.stringify(datos.personas);
        if (lista === ultimaListaPersonas) return;
        ultimaListaPersonas = lista;
        const cuentaEnFoco = document.activeElement?.dataset.observacionCuenta;
        conectados.replaceChildren();
        desconectados.replaceChildren();
        for (const persona of datos.personas) {
            const fila = elemento('li', `observacion-persona ${clasePresencia(persona.estado)}`);
            if (!persona.conectado) fila.classList.add('observacion-inactiva');
            const avatar = elemento('span', 'observacion-avatar', inicialesPersona(persona));
            avatar.title = nombresEstado[persona.estado] || '';
            avatar.setAttribute('aria-hidden', 'true');
            const nombre = nombreVisible(persona.nombre);
            const textoNombre = elemento('strong', 'observacion-nombre', nombre);
            if (persona.estado === 'AUSENTE') textoNombre.append(elemento('span', 'observacion-ausente', ' · Ausente'));
            else if (persona.estado === 'CONECTADO') textoNombre.append(elemento('span', 'observacion-en-linea', ' · En línea'));
            else if (persona.estado === 'SALIENDO') textoNombre.append(elemento('span', 'observacion-desconectando', ' · Desconectando'));
            fila.append(avatar, textoNombre);
            if (chat && persona.cuenta !== cuentaActual) {
                const mensaje = elemento('a', 'observacion-persona-chat');
                mensaje.href = chat + '#' + encodeURIComponent(persona.cuenta);
                mensaje.title = 'Enviar mensaje a ' + nombre;
                mensaje.setAttribute('aria-label', mensaje.title);
                mensaje.dataset.observacionCuenta = persona.cuenta;
                const icono = elemento('i', 'bi bi-chat-dots');
                icono.setAttribute('aria-hidden', 'true');
                mensaje.append(icono);
                fila.append(mensaje);
                // Toda la fila abre el chat con esa persona, no solo el ícono.
                fila.classList.add('observacion-persona-con-chat');
                fila.addEventListener('click', evento => {
                    if (!evento.target.closest('a')) mensaje.click();
                });
            }
            (persona.conectado ? conectados : desconectados).append(fila);
            if (cuentaEnFoco === persona.cuenta) fila.querySelector('a')?.focus({ preventScroll: true });
        }
        noConectados.hidden = conectados.childElementCount > 0;
        noDesconectados.hidden = desconectados.childElementCount > 0;
    }

    let abierta = false;
    let consulta = null;
    let repetir = false;

    async function actualizar() {
        if (consulta) {
            repetir = true;
            return;
        }
        if (!abierta || document.hidden) return;
        const controlador = new AbortController();
        consulta = controlador;
        try {
            const respuesta = await fetch(panel, {
                cache: 'no-store', signal: controlador.signal, headers: { Accept: 'application/json' }
            });
            if (!respuesta.ok || respuesta.redirected) throw new Error();
            const datos = await respuesta.json();
            mostrarConexiones(datos);
            mostrarPersonas(datos);
            estado.textContent = '';
        } catch (error) {
            if (error.name !== 'AbortError') estado.textContent = 'No se pudo actualizar el panel.';
        } finally {
            if (consulta === controlador) consulta = null;
            if (repetir) {
                repetir = false;
                actualizar();
            }
        }
    }

    function alternar(abrir, moverFoco = false) {
        if (abierta === abrir) return;
        abierta = abrir;
        lateral.classList.toggle('observacion-abierto', abrir);
        borde.setAttribute('aria-expanded', String(abrir));
        lateral.inert = !abrir;
        if (abrir) {
            actualizar();
            if (moverFoco) cerrar.focus();
        } else {
            consulta?.abort();
            consulta = null;
            if (moverFoco) borde.focus();
        }
    }

    // El borde de la pantalla abre el panel sin interceptar clics en el contenido.
    document.addEventListener('pointermove', evento => {
        if (evento.pointerType === 'mouse' && evento.clientX >= window.innerWidth - 3) alternar(true);
    }, { passive: true });
    borde.addEventListener('click', () => alternar(!abierta, true));
    cerrar.addEventListener('click', () => alternar(false, true));
    document.addEventListener('keydown', evento => {
        if (evento.key === 'Escape' && abierta) alternar(false, lateral.contains(document.activeElement));
    });
    document.addEventListener('pointerdown', evento => {
        if (abierta && !lateral.contains(evento.target) && evento.target !== borde) alternar(false);
    });
    window.setInterval(() => {
        if (Date.now() - ultimaInteraccion < limiteConsulta) actualizar();
    }, 8_000);

    // Tiempo real: la app avisa en el instante en que cambian las conexiones SSH o la presencia de los usuarios.
    // Una sola pestaña (la líder) mantiene la conexión y reparte los eventos a las demás: Chrome admite
    // 6 conexiones por servidor y, con una conexión por pestaña, las páginas se quedaban cargando.
    // El sonido suena una sola vez, en la última pestaña que se mostró; si ninguna está a la vista, en la líder.
    if (window.EventSource) {
        const url = panel.replace(/\/panel$/, '/eventos');
        const miId = Math.random().toString(36).slice(2);
        const visibles = new Map(); // id de pestaña → momento en que se mostró

        const aplicar = (tipo, datos, sonidoEn) => {
            // SSH: solo se actualiza el panel, sin sonido.
            if (tipo === 'conexiones') {
                actualizar();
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
                eventos.addEventListener('conexiones', repartir('conexiones'));
                eventos.addEventListener('usuarios', repartir('usuarios'));
            }));
        } else {
            // Navegadores sin BroadcastChannel o Web Locks: solo la pestaña visible se conecta.
            let eventos = null;
            const abrirEventos = () => {
                if (eventos) return;
                eventos = new EventSource(url);
                eventos.addEventListener('conexiones', evento => aplicar('conexiones', evento.data, miId));
                eventos.addEventListener('usuarios', evento => aplicar('usuarios', evento.data, miId));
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
