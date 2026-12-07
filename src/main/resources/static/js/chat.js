(() => {
    const { api, presencia, csrfHeader, csrfToken } = document.currentScript.dataset;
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
    const botonEmojis = document.querySelector('#chat-emojis');
    const panelEmojis = document.querySelector('#chat-panel-emojis');
    const botonAudio = document.querySelector('#chat-audio');
    const botonLlamar = document.querySelector('#chat-llamar');
    const hilo = formulario.closest('.chat-hilo');
    const estado = document.querySelector('#chat-estado');
    const embebido = document.body.classList.contains('chat-embebido');
    // Ventana flotante: la misma página muestra la lista o una conversación y cambia entre ellas sin recargarse
    // (recargar el marco tardaba más de un segundo). La ventana (página padre) solo actualiza su cabecera.
    let lista = embebido && new URLSearchParams(location.search).has('lista');
    function ponerLista(valor) {
        lista = valor;
        document.body.classList.toggle('chat-lista', valor);
    }
    ponerLista(lista);
    function elegir(destino) {
        if (lista) {
            ponerLista(false);
            parent.postMessage({ tipo: 'rescatevial-chat-abierto', contacto: destino.id, nombre: destino.nombre }, location.origin);
            // Misma conversación que ya estaba cargada: se marca como leída al verla.
            if (contacto?.id === destino.id) cargarMensajes(contacto, versionHilo).catch(() => {});
            // Cursor en el mensaje en cuanto se vea el cuadro de envío.
            quiereFoco = !enfocar();
        }
        abrir(destino);
    }
    const dialogo = document.querySelector('#chat-respaldo');
    const estadoRespaldo = document.querySelector('#chat-respaldo-estado');
    const botonesRespaldo = dialogo.querySelectorAll('button');
    const fecha = new Intl.DateTimeFormat('es-CR', { dateStyle: 'short', timeStyle: 'short' });
    const soloHora = new Intl.DateTimeFormat('es-CR', { hour: 'numeric', minute: '2-digit' });
    const diaMes = new Intl.DateTimeFormat('es-CR', { day: 'numeric', month: 'long' });
    // Separador de día en la conversación: Hoy, Ayer o la fecha.
    function nombreDia(instante) {
        const dia = new Date(instante.getFullYear(), instante.getMonth(), instante.getDate());
        const hoy = new Date();
        const diferencia = Math.round((new Date(hoy.getFullYear(), hoy.getMonth(), hoy.getDate()) - dia) / 86400000);
        return diferencia === 0 ? 'Hoy' : diferencia === 1 ? 'Ayer' : diaMes.format(instante);
    }
    const notaDuracion = document.querySelector('.chat-duracion');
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
        conversacionesActuales = new Map(filas.map(fila => [fila.contacto, fila]));
        if (contactos.length || !directorio.hidden) dibujarContactos();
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

    // Presencia (solo administradores): cuenta → { estado, conectado }. Sin permiso, no se vuelve a pedir.
    const listaConectados = document.querySelector('#chat-conectados');
    const listaDesconectados = document.querySelector('#chat-desconectados');
    const textoEstado = { CONECTADO: 'En línea', AUSENTE: 'Ausente', SALIENDO: 'Desconectándose', DESCONECTADO: 'Desconectado' };
    let presencias = null;
    let firmaPresencia = '';
    let presenciaNegada = !presencia;
    async function cargarPresencia() {
        if (presenciaNegada || document.hidden) return;
        try {
            const respuesta = await fetch(presencia, { cache: 'no-store', headers: { Accept: 'application/json' } });
            if (respuesta.redirected || respuesta.status === 401 || respuesta.status === 403) {
                presenciaNegada = true;
                return;
            }
            if (!respuesta.ok) return;
            const personas = (await respuesta.json()).personas || [];
            const firma = JSON.stringify(personas);
            if (firma === firmaPresencia) return;
            firmaPresencia = firma;
            presencias = new Map(personas.map(persona => [persona.cuenta, persona]));
            dibujarContactos();
        } catch {
            // Sin presencia por ahora: la lista sigue funcionando y se reintenta en la próxima actualización.
        }
    }

    let conversacionesActuales = new Map();

    // Clientes (administración y despacho): chats de soporte que pidieron asesor. Sin permiso, no se piden más.
    const soporteApi = api.replace(/\/chat$/, '/soporte');
    const listaClientes = document.querySelector('#chat-clientes');
    const plegableAtendidos = document.querySelector('#chat-atendidos');
    const listaAtendidos = document.querySelector('#chat-clientes-atendidos');
    let clientesActuales = [];
    let firmaClientes = '';
    let soporteNegado = false;
    async function cargarClientes() {
        if (soporteNegado || document.hidden) return;
        try {
            const respuesta = await fetch(soporteApi + '/clientes', { cache: 'no-store', headers: { Accept: 'application/json' } });
            if (respuesta.redirected || respuesta.status === 401 || respuesta.status === 403) {
                soporteNegado = true;
                return;
            }
            if (!respuesta.ok) return;
            const filas = await respuesta.json();
            const firma = JSON.stringify(filas);
            if (firma === firmaClientes) return;
            firmaClientes = firma;
            clientesActuales = filas;
            dibujarClientes();
        } catch {
            // Se reintenta en la próxima actualización.
        }
    }

    function abrirCliente(fila) {
        if (embebido) parent.postMessage({ tipo: 'rescatevial-soporte-abrir', cliente: fila.cliente, nombre: fila.nombre }, location.origin);
        else location.href = api.replace(/\/api\/chat$/, '') + '/soporte/clientes/' + fila.cliente;
    }

    function dibujarClientes() {
        const consulta = normalizar(filtro.value.trim());
        listaClientes.replaceChildren();
        listaAtendidos.replaceChildren();
        let pendientes = 0;
        let atendidos = 0;
        for (const fila of clientesActuales) {
            if (consulta && !normalizar(fila.nombre).includes(consulta)) continue;
            const resuelto = fila.estado === 'ATENDIDO';
            const item = crear('li');
            const boton = crear('button');
            boton.type = 'button';
            boton.title = (resuelto ? 'Atendido: ' : 'Chat con ') + nombreVisible(fila.nombre);
            const situacion = fila.estado === 'ESPERA' ? 'Esperando asesor'
                : resuelto ? 'Atendido' + (fila.asesor ? ' por ' + nombreVisible(fila.asesor) : '')
                : 'Con ' + nombreVisible(fila.asesor || 'un asesor');
            const detalle = crear('span', situacion + ' · ' + (fila.ultimoAutor === 'ASESOR' ? 'Asesor: ' : '') + fila.ultimoMensaje);
            detalle.className = 'chat-cliente-estado';
            detalle.dataset.estado = fila.estado.toLowerCase();
            boton.append(avatar(fila.nombre), crear('strong', nombreVisible(fila.nombre)), detalle);
            if (resuelto) {
                const check = crear('i');
                check.className = 'bi bi-check-circle-fill chat-atendido-check';
                check.setAttribute('aria-hidden', 'true');
                boton.classList.add('chat-sin-leer');
                boton.append(check);
                atendidos++;
            } else if (fila.sinLeer) {
                boton.classList.add('chat-sin-leer');
                boton.append(contador(fila.sinLeer, fila.sinLeer === 1 ? '1 mensaje sin leer' : fila.sinLeer + ' mensajes sin leer'));
                pendientes++;
            }
            boton.addEventListener('click', () => abrirCliente(fila));
            item.append(boton);
            (resuelto ? listaAtendidos : listaClientes).append(item);
        }
        const titulo = document.querySelector('#clientes-titulo');
        titulo.replaceChildren('Clientes');
        if (pendientes) titulo.append(contador(pendientes, pendientes === 1 ? '1 chat sin leer' : pendientes + ' chats sin leer'));
        listaClientes.hidden = listaClientes.childElementCount === 0;
        titulo.hidden = listaClientes.hidden && atendidos === 0;
        plegableAtendidos.hidden = atendidos === 0;
        plegableAtendidos.querySelector('summary').textContent = 'Atendidos (' + atendidos + ')';
    }

    // Círculo con la cantidad de mensajes (o de chats) sin leer.
    function contador(cantidad, etiqueta) {
        const nodo = crear('span', cantidad > 99 ? '99+' : String(cantidad));
        nodo.className = 'chat-contador';
        nodo.title = etiqueta;
        nodo.setAttribute('aria-label', etiqueta);
        return nodo;
    }

    // Una persona: con conversación muestra el último mensaje y sus no leídos; si no, su estado o tipo.
    function filaContacto(persona, lugar) {
        const item = crear('li');
        const boton = crear('button');
        boton.type = 'button';
        boton.dataset.contacto = persona.id;
        boton.setAttribute('aria-pressed', String(persona.id === contacto?.id));
        const estadoPersona = presencias?.get(persona.cuenta)?.estado;
        const imagen = avatar(persona.nombre);
        if (estadoPersona) imagen.dataset.presencia = estadoPersona.toLowerCase();
        const conversacion = conversacionesActuales.get(persona.id);
        const detalle = conversacion
            ? (conversacion.recibido ? '' : 'Tú: ') + (conversacion.zumbido ? '¡Zumbido!' : conversacion.ultimoMensaje)
            : estadoPersona ? textoEstado[estadoPersona] || '' : persona.equipo ? 'Equipo RescateVial' : 'Cliente';
        const textoDetalle = crear('span', detalle);
        boton.append(imagen, crear('strong', nombreVisible(persona.nombre)), textoDetalle);
        if (conversacion?.sinLeer) {
            boton.classList.add('chat-sin-leer');
            boton.append(contador(conversacion.sinLeer, conversacion.sinLeer === 1 ? '1 mensaje sin leer' : conversacion.sinLeer + ' mensajes sin leer'));
        }
        boton.addEventListener('click', () => elegir({ id: persona.id, nombre: persona.nombre }));
        item.append(boton);
        lugar.append(item);
    }

    function crearVacio(texto) {
        const item = document.createElement('li');
        item.className = 'chat-seccion-vacia';
        item.textContent = texto;
        return item;
    }

    function dibujarContactos() {
        const consulta = normalizar(filtro.value.trim());
        listaContactos.replaceChildren();
        listaConectados.replaceChildren();
        listaDesconectados.replaceChildren();
        // Personas del directorio y, si alguien con conversación ya no está en él, también se muestra.
        const personas = [...contactos];
        for (const [id, conversacion] of conversacionesActuales) {
            if (!personas.some(persona => persona.id === id)) personas.push({ id, nombre: conversacion.nombre });
        }
        // Primero las conversaciones más recientes; después el resto en orden alfabético.
        const reciente = persona => conversacionesActuales.get(persona.id)?.ultimoId || 0;
        personas.sort((a, b) => reciente(b) - reciente(a));
        const pendientes = new Map([[listaConectados, 0], [listaDesconectados, 0], [listaContactos, 0]]);
        for (const persona of personas) {
            if (consulta && !normalizar(persona.nombre).includes(consulta)) continue;
            // Con presencia (administradores): Conectados y Desconectados (incluye a quien no ha entrado hoy).
            const visto = presencias?.get(persona.cuenta);
            const lugar = !presencias ? listaContactos : visto?.conectado ? listaConectados : listaDesconectados;
            filaContacto(persona, lugar);
            if (conversacionesActuales.get(persona.id)?.sinLeer) pendientes.set(lugar, pendientes.get(lugar) + 1);
        }
        for (const [lista, tituloLista, nombre] of [[listaConectados, '#conectados-titulo', 'Conectados'],
                [listaDesconectados, '#desconectados-titulo', 'Desconectados'], [listaContactos, '#contactos-titulo', 'Contactos']]) {
            const encabezado = document.querySelector(tituloLista);
            // Con presencia, Conectados y Desconectados siempre muestran su título (aunque estén vacíos).
            const fija = presencias && lista !== listaContactos;
            if (fija && lista.childElementCount === 0) {
                lista.append(crearVacio(consulta ? 'Sin coincidencias' : lista === listaConectados
                    ? 'Nadie más conectado' : 'Nadie desconectado'));
            }
            lista.hidden = !fija && lista.childElementCount === 0;
            encabezado.hidden = lista.hidden;
            const cantidad = pendientes.get(lista);
            encabezado.replaceChildren(nombre);
            if (cantidad) encabezado.append(contador(cantidad, cantidad === 1 ? '1 chat sin leer' : cantidad + ' chats sin leer'));
        }
        sinContactos.hidden = presencias || listaContactos.childElementCount > 0;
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
        // Al inicio, el aviso de las 24 horas (como nota del sistema, no ocupa espacio fijo).
        if (notaDuracion && anteriores.hidden) {
            const nota = crear('li');
            nota.className = 'chat-nota';
            nota.append(...[...notaDuracion.childNodes].map(nodo => nodo.cloneNode(true)));
            historial.append(nota);
        }
        let diaAnterior = '';
        for (const mensaje of filas) {
            const instante = new Date(mensaje.enviado);
            const dia = nombreDia(instante);
            if (dia !== diaAnterior) {
                const separador = crear('li', dia);
                separador.className = 'chat-dia';
                historial.append(separador);
                diaAnterior = dia;
            }
            const fila = crear('li');
            const hora = crear('time', soloHora.format(instante));
            hora.dateTime = mensaje.enviado;
            hora.title = fecha.format(instante);
            if (mensaje.zumbido) {
                // El zumbido es un evento, no un mensaje: va centrado y discreto.
                fila.className = 'chat-evento';
                const rayo = crear('i');
                rayo.className = 'bi bi-lightning-charge-fill';
                rayo.setAttribute('aria-hidden', 'true');
                fila.append(rayo, crear('span', mensaje.propio ? 'Enviaste un zumbido' : 'Recibiste un zumbido'), hora);
            } else if (mensaje.audio) {
                // Mensaje de voz: el reproductor descarga la grabación solo al darle play.
                fila.className = mensaje.propio ? 'chat-mensaje chat-propio' : 'chat-mensaje';
                const reproductor = crear('audio');
                reproductor.controls = true;
                reproductor.preload = 'none';
                reproductor.src = api + '/audios/' + mensaje.id;
                reproductor.setAttribute('aria-label', 'Mensaje de voz');
                fila.append(reproductor, hora);
            } else {
                fila.className = mensaje.propio ? 'chat-mensaje chat-propio' : 'chat-mensaje';
                fila.append(crear('p', mensaje.texto), hora);
            }
            historial.append(fila);
        }
        // El mensaje que se está enviando sigue a la vista aunque llegue una actualización mientras tanto.
        if (pendiente) historial.append(pendiente);
        historial.scrollTop = alFondo || (recientes && cercaDelFondo)
            ? historial.scrollHeight : recientes ? posicion : posicion + historial.scrollHeight - altura;
    }

    async function cargarMensajes(destino, version, antes, alFondo = false) {
        // Solo cuenta como leído si la conversación se ve (no en la lista ni con la pestaña oculta).
        const leer = !antes && !lista && aLaVista();
        const ruta = '/mensajes/' + destino.id + (antes ? '?antes=' + antes : leer ? '?leer=true' : '');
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
        // Contacto ya conocido (directorio cargado o conversación abierta): sin consultar al servidor.
        const conocido = contacto?.id === id ? contacto : contactos.find(persona => persona.id === id);
        if (conocido) return abrir({ id, nombre: conocido.nombre });
        try {
            const fila = (await consultar('/bandeja')).find(conversacion => conversacion.contacto === id);
            const persona = fila ? null : (await consultar('/contactos')).find(contactoDirectorio => contactoDirectorio.id === id);
            if (fila || persona) await abrir({ id, nombre: fila ? fila.nombre : persona.nombre });
            else estado.textContent = 'Ese contacto no está disponible.';
        } catch (error) {
            estado.textContent = error.message;
        }
    }

    filtro.addEventListener('input', () => {
        dibujarContactos();
        dibujarClientes();
    });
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
        botonAudio.disabled = envioEnCurso && !grabadora;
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
                estado.textContent = '';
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

    // Emoticones: se insertan donde está el cursor del mensaje.
    const EMOJIS = ['😀', '😃', '😄', '😁', '😆', '😅', '😂', '🤣', '😊', '🙂', '😉', '😍', '😘', '😎', '🤩', '🥳',
        '🤔', '🤨', '😐', '🙄', '😏', '😴', '😌', '😮', '😢', '😭', '😡', '😱', '🤯', '😬', '🤗', '🤝',
        '👍', '👎', '👌', '🙏', '👏', '🙌', '💪', '👋', '✌️', '🤞', '☝️', '👀', '❤️', '💯', '🔥', '⭐',
        '✅', '❌', '⚠️', '❓', '🎉', '☕', '🚗', '🚚', '🛻', '🔧', '🛠️', '⛽', '📍', '📞', '⏰', '💰'];
    for (const emoji of EMOJIS) {
        const opcion = crear('button', emoji);
        opcion.type = 'button';
        opcion.setAttribute('role', 'option');
        opcion.setAttribute('aria-label', emoji);
        panelEmojis.append(opcion);
    }
    function mostrarEmojis(visible) {
        panelEmojis.hidden = !visible;
        botonEmojis.setAttribute('aria-expanded', String(visible));
    }
    botonEmojis.addEventListener('click', () => mostrarEmojis(panelEmojis.hidden));
    panelEmojis.addEventListener('click', evento => {
        const opcion = evento.target.closest('button');
        if (!opcion) return;
        const inicio = texto.selectionStart ?? texto.value.length;
        const fin = texto.selectionEnd ?? inicio;
        const nuevo = texto.value.slice(0, inicio) + opcion.textContent + texto.value.slice(fin);
        if (nuevo.length > texto.maxLength) return;
        texto.value = nuevo;
        texto.focus();
        texto.selectionStart = texto.selectionEnd = inicio + opcion.textContent.length;
        texto.dispatchEvent(new Event('input', { bubbles: true }));
    });
    document.addEventListener('click', evento => {
        if (!panelEmojis.hidden && !evento.target.closest('#chat-panel-emojis, #chat-emojis')) mostrarEmojis(false);
    });
    document.addEventListener('keydown', evento => {
        if (evento.key === 'Escape' && !panelEmojis.hidden) {
            mostrarEmojis(false);
            botonEmojis.focus();
        }
    });

    // Mensaje de voz: un toque empieza a grabar y otro lo envía (máximo 2 minutos).
    let grabadora = null;
    let relojGrabacion;
    const TIPOS_GRABACION = ['audio/webm;codecs=opus', 'audio/ogg;codecs=opus', 'audio/mp4'];
    function marcarGrabando(activo) {
        botonAudio.setAttribute('aria-pressed', String(activo));
        botonAudio.title = activo ? 'Detener y enviar' : 'Grabar mensaje de voz';
        botonAudio.setAttribute('aria-label', botonAudio.title);
    }
    async function grabar() {
        if (grabadora) {
            grabadora.stop();
            return;
        }
        if (!contacto || envioEnCurso) return;
        if (!navigator.mediaDevices?.getUserMedia || !window.MediaRecorder) {
            estado.textContent = 'Este navegador no permite grabar audio.';
            return;
        }
        let microfono;
        try {
            microfono = await navigator.mediaDevices.getUserMedia({ audio: true });
        } catch {
            estado.textContent = 'No se pudo usar el micrófono. Revisa el permiso del navegador.';
            return;
        }
        const tipo = TIPOS_GRABACION.find(opcion => MediaRecorder.isTypeSupported(opcion));
        const destino = contacto;
        const partes = [];
        const inicio = Date.now();
        grabadora = new MediaRecorder(microfono, tipo ? { mimeType: tipo, audioBitsPerSecond: 32000 } : {});
        grabadora.addEventListener('dataavailable', evento => { if (evento.data.size) partes.push(evento.data); });
        grabadora.addEventListener('stop', () => {
            const tipoFinal = (grabadora.mimeType || tipo || 'audio/webm').split(';')[0];
            microfono.getTracks().forEach(pista => pista.stop());
            clearInterval(relojGrabacion);
            grabadora = null;
            marcarGrabando(false);
            estado.textContent = '';
            // Menos de medio segundo: toque accidental, no se envía.
            if (Date.now() - inicio < 500 || !partes.length) return;
            enviarAudio(destino, new Blob(partes, { type: tipoFinal }));
        });
        grabadora.start();
        marcarGrabando(true);
        const mostrarTiempo = () => {
            const segundos = Math.floor((Date.now() - inicio) / 1000);
            estado.textContent = 'Grabando ' + Math.floor(segundos / 60) + ':' + String(segundos % 60).padStart(2, '0')
                + ' · toca el micrófono para enviar';
            if (segundos >= 120) grabadora?.stop();
        };
        mostrarTiempo();
        relojGrabacion = setInterval(mostrarTiempo, 1000);
    }
    async function enviarAudio(destino, grabacion) {
        if (contacto?.id !== destino.id || envioEnCurso) return;
        if (grabacion.size > 2 * 1024 * 1024) {
            estado.textContent = 'El mensaje de voz es muy largo.';
            return;
        }
        envioEnCurso = true;
        actualizarBotones();
        pendiente = crear('li');
        pendiente.className = 'chat-mensaje chat-propio chat-enviando';
        pendiente.append(crear('p', '🎤 Mensaje de voz'), crear('time', 'Enviando…'));
        historial.append(pendiente);
        historial.scrollTop = historial.scrollHeight;
        try {
            await consultar('/audios/' + destino.id + '?solicitud=' + identificador(), {
                method: 'POST',
                headers: { 'Content-Type': grabacion.type, [csrfHeader]: csrfToken },
                body: grabacion
            });
            await Promise.all([cargarBandeja(), cargarMensajes(destino, versionHilo, null, true)]);
        } catch (error) {
            estado.textContent = error.message;
        } finally {
            pendiente?.remove();
            pendiente = null;
            envioEnCurso = false;
            actualizarBotones();
        }
    }
    botonAudio.addEventListener('click', grabar);

    // Llamada de voz: la maneja chat-llamadas.js de la página (en la ventana flotante, la página que la contiene).
    botonLlamar.addEventListener('click', () => {
        if (!contacto) return;
        const llamadas = window.rescatevialLlamadas || (parent !== window ? parent.rescatevialLlamadas : null);
        if (llamadas) llamadas.llamar({ id: contacto.id, nombre: contacto.nombre });
        else estado.textContent = 'Las llamadas no están disponibles en esta página.';
    });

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
            if (lista || !embebido) lecturas.push(cargarPresencia(), cargarClientes());
            // En la lista no se consulta la conversación de fondo (no debe marcarla como leída).
            if (contacto && !lista) lecturas.push(cargarMensajes(contacto, versionHilo));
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
    const destinoRespaldo = document.querySelector('#chat-respaldo-destino');
    const correoTexto = document.querySelector('#chat-respaldo-correo-texto');
    const campoRespaldo = document.querySelector('#chat-respaldo-campo');
    // El correo registrado se muestra como dato; "Cambiar" (o no tener correo) abre el campo para escribirlo.
    function editarCorreo(enfocar = true) {
        destinoRespaldo.hidden = true;
        campoRespaldo.hidden = false;
        if (enfocar) correoRespaldo.focus();
    }
    document.querySelector('#chat-respaldo-cambiar').addEventListener('click', () => editarCorreo());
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
        correoTexto.textContent = 'Buscando tu correo…';
        destinoRespaldo.hidden = false;
        campoRespaldo.hidden = true;
        compartir.hidden = !puedeCompartir;
        dialogo.showModal();
        document.querySelector('#chat-respaldo-si').focus();
        // Se precarga el correo registrado y el texto, para que Compartir abra el menú al instante.
        const id = contacto.id;
        consultar('/conversaciones/' + id + '/respaldo').then(datos => {
            if (contacto?.id !== id || !dialogo.open) return;
            respaldo = datos;
            if (!correoRespaldo.value) correoRespaldo.value = datos.correo || '';
            if (datos.correo) correoTexto.textContent = datos.correo;
            else editarCorreo(false);
        }).catch(() => editarCorreo(false));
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
            if (!correoRespaldo.value) editarCorreo(false);
            correoRespaldo.required = true;
            const valido = correoRespaldo.reportValidity();
            correoRespaldo.required = false;
            if (!valido) return;
        }
        botonesRespaldo.forEach(boton => boton.disabled = true);
        try {
            if (respaldar) {
                estadoRespaldo.textContent = 'Enviando la copia a tu correo…';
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
    // Cancelar: no se borra nada y se sigue en la conversación.
    document.querySelector('#chat-respaldo-cancelar').addEventListener('click', () => {
        alSalir = null;
        dialogo.close();
    });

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
    // Ventana flotante escondida o precargada: la conversación está cargada pero nadie la ve, así que no se
    // marca como leída (el aviso del otro lado se conserva). Al mostrarse la ventana, se marca.
    const ventanaFlotante = (() => { try { return window.frameElement?.closest('.chat-flotante') || null; } catch { return null; } })();
    function aLaVista() {
        if (document.hidden) return false;
        return !ventanaFlotante || !ventanaFlotante.matches('.chat-flotante-escondida, .chat-flotante-precargada');
    }
    if (ventanaFlotante) {
        new MutationObserver(() => {
            if (contacto && !lista && aLaVista()) cargarMensajes(contacto, versionHilo).catch(() => {});
        }).observe(ventanaFlotante, { attributes: true, attributeFilter: ['class'] });
    }
    window.addEventListener('message', evento => {
        if (evento.origin !== location.origin || evento.source !== parent || evento.data?.tipo !== 'rescatevial-enfocar') return;
        quiereFoco = !enfocar();
    });
    // La página avisa al instante cuando alguien entra o sale (eventos de presencia).
    window.addEventListener('message', evento => {
        if (evento.origin === location.origin && evento.source === parent && evento.data?.tipo === 'rescatevial-presencia') cargarPresencia();
    });
    // La ventana pide otra vista: { lista: true }, { contacto: id } o { cuenta: 'usuario' }.
    window.addEventListener('message', evento => {
        if (evento.origin !== location.origin || evento.source !== parent || evento.data?.tipo !== 'rescatevial-chat-ver') return;
        const pedido = evento.data;
        if (pedido.lista) {
            ponerLista(true);
            directorio.hidden = false;
            cargarPresencia();
            cargarClientes();
            if (!contactos.length) cargarContactos();
            cargarBandeja().catch(() => {});
        } else {
            ponerLista(false);
            estado.textContent = '';
            if (pedido.contacto != null) abrirPorId(Number(pedido.contacto));
            else if (pedido.cuenta) buscarContacto(String(pedido.cuenta));
        }
        if (pedido.foco) quiereFoco = !enfocar();
    });
    new MutationObserver(() => { if (quiereFoco && enfocar()) quiereFoco = false; })
        .observe(formulario, { attributes: true, attributeFilter: ['hidden'] });

    // El cuadro crece con el texto (hasta 5 líneas) y vuelve a una línea al enviar.
    // (Oculto mide 0: entonces no se toca y se mide al aparecer.)
    function ajustarAltura() {
        if (!texto.offsetParent) return;
        texto.style.height = 'auto';
        const alto = texto.scrollHeight;
        texto.style.height = Math.min(alto, 132) + 'px';
        texto.style.overflowY = alto > 132 ? 'auto' : 'hidden';
    }
    texto.addEventListener('input', ajustarAltura);
    new MutationObserver(ajustarAltura).observe(historial, { childList: true });
    new MutationObserver(ajustarAltura).observe(formulario, { attributes: true, attributeFilter: ['hidden'] });
    window.addEventListener('resize', ajustarAltura);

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
