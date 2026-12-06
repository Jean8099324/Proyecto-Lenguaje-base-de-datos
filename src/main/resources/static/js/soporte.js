// Chat de soporte dentro de la ventana flotante. Cliente: conversa con el bot (botones de opciones) y, si lo
// pide, con un asesor. Asesor (administración o despacho): responde y puede marcar el caso como atendido.
(() => {
    const { modo, api, csrfHeader, csrfToken } = document.currentScript.dataset;
    const cliente = modo === 'cliente';
    const lista = document.querySelector('#soporte-mensajes');
    const formulario = document.querySelector('#soporte-enviar');
    const texto = document.querySelector('#soporte-texto');
    const aviso = document.querySelector('#soporte-aviso');
    const estado = document.querySelector('#soporte-estado');
    const atendido = document.querySelector('#soporte-atendido');
    const hora = new Intl.DateTimeFormat('es-CR', { hour: 'numeric', minute: '2-digit' });
    const fechaCompleta = new Intl.DateTimeFormat('es-CR', { dateStyle: 'short', timeStyle: 'short' });
    const diaMes = new Intl.DateTimeFormat('es-CR', { day: 'numeric', month: 'long' });
    const notaDuracion = document.querySelector('.soporte-duracion');
    // Separador de día: Hoy, Ayer o la fecha (igual que el chat del equipo).
    function nombreDia(instante) {
        const dia = new Date(instante.getFullYear(), instante.getMonth(), instante.getDate());
        const hoy = new Date();
        const diferencia = Math.round((new Date(hoy.getFullYear(), hoy.getMonth(), hoy.getDate()) - dia) / 86400000);
        return diferencia === 0 ? 'Hoy' : diferencia === 1 ? 'Ayer' : diaMes.format(instante);
    }
    const nombresEstado = { BOT: 'Con el asistente', ESPERA: 'Esperando asesor', ASESOR: 'En atención', ATENDIDO: 'Atendido' };
    let firma = '';
    let enviando = false;
    let ultimoVisto = 0;

    // Nombres como se escriben (Oracle los guarda en mayúsculas): "JUAN PEREZ" → "Juan Perez".
    const particulas = new Set(['de', 'del', 'la', 'las', 'los', 'y', 'e']);
    function nombreVisible(nombre) {
        return String(nombre || '').trim().toLocaleLowerCase('es').replace(/[\p{L}\p{M}]+/gu, (palabra, posicion) => {
            if (posicion > 0 && particulas.has(palabra)) return palabra;
            const [inicial, ...resto] = palabra;
            return inicial.toLocaleUpperCase('es') + resto.join('');
        });
    }

    // Respuestas rápidas del bot: ícono y texto corto para una cuadrícula pareja.
    const OPCIONES = {
        'Estado de mi incidente': ['bi-geo-alt', 'Estado de mi incidente'],
        'Reportar un incidente nuevo': ['bi-exclamation-triangle', 'Reportar incidente'],
        'Mis facturas y pagos': ['bi-receipt', 'Facturas y pagos'],
        'Mis vehículos': ['bi-car-front', 'Mis vehículos'],
        'Horario y contacto': ['bi-clock', 'Horario y contacto'],
        'Hablar con un asesor': ['bi-headset', 'Hablar con un asesor'],
        'Ver tarifas': ['bi-tag', 'Ver tarifas'],
        'Sí, que un asesor me contacte': ['bi-person-check', 'Sí, que un asesor me contacte'],
        'Volver al menú': ['bi-grid', 'Volver al menú']
    };
    // Opciones que pasan la conversación a una persona: botón principal, siempre al final.
    const PRINCIPALES = new Set(['Hablar con un asesor', 'Sí, que un asesor me contacte']);
    const BOT_IA = 'Asistente RescateVial · IA';
    let proveedorIA = '';
    // Nota discreta bajo el cuadro de texto cuando el bot puede responder con IA.
    const notaIA = crear('p', 'soporte-ia-nota');
    const notaIATexto = crear('span');
    notaIA.append(icono('bi-stars'), ' ', notaIATexto);
    notaIA.hidden = true;
    if (cliente) formulario.append(notaIA);
    function icono(clase) {
        const nodo = document.createElement('i');
        nodo.className = 'bi ' + clase;
        nodo.setAttribute('aria-hidden', 'true');
        return nodo;
    }

    function crear(etiqueta, clase, contenido) {
        const nodo = document.createElement(etiqueta);
        if (clase) nodo.className = clase;
        if (contenido) nodo.textContent = contenido;
        return nodo;
    }

    async function pedir(ruta, cuerpo) {
        const opciones = cuerpo === undefined ? { cache: 'no-store' } : {
            method: 'POST', headers: { 'Content-Type': 'application/json', [csrfHeader]: csrfToken },
            body: JSON.stringify(cuerpo)
        };
        const respuesta = await fetch(api + ruta, opciones);
        if (respuesta.redirected || respuesta.status === 401 || respuesta.status === 403) {
            throw new Error('La sesión terminó. Vuelve a iniciar sesión.');
        }
        if (respuesta.status === 429) throw new Error('Espera un momento antes de escribir otra vez.');
        if (!respuesta.ok) throw new Error('No se pudo completar. Inténtalo de nuevo.');
        return respuesta.json();
    }

    function dibujar(vista) {
        proveedorIA = vista.ia || proveedorIA;
        const nueva = JSON.stringify(vista);
        if (nueva === firma) return;
        firma = nueva;
        const abajo = lista.scrollHeight - lista.scrollTop - lista.clientHeight < 40;
        lista.replaceChildren();
        // Al inicio, el aviso de las 24 horas como nota discreta.
        if (notaDuracion) {
            const nota = crear('li', 'soporte-nota');
            nota.append(...[...notaDuracion.childNodes].map(nodo => nodo.cloneNode(true)));
            lista.append(nota);
        }
        const ultimoBot = vista.mensajes.findLast(m => m.autor === 'BOT');
        let diaAnterior = '';
        let autorAnterior = '';
        for (const mensaje of vista.mensajes) {
            const instante = new Date(mensaje.enviado);
            const dia = nombreDia(instante);
            if (dia !== diaAnterior) {
                lista.append(crear('li', 'soporte-dia', dia));
                diaAnterior = dia;
                autorAnterior = '';
            }
            // Mensajes seguidos del mismo autor se agrupan: el nombre solo va en el primero.
            const seguido = autorAnterior === mensaje.autor + '|' + mensaje.nombre;
            autorAnterior = mensaje.autor + '|' + mensaje.nombre;
            // Del lado de quien mira: el cliente ve los suyos a la derecha; el asesor, los del equipo.
            const propio = cliente ? mensaje.autor === 'CLIENTE' : mensaje.autor === 'ASESOR';
            const item = crear('li', 'soporte-mensaje soporte-' + mensaje.autor.toLowerCase()
                + (propio ? ' soporte-propio' : '') + (seguido ? ' soporte-seguido' : ''));
            if ((!propio || !cliente) && !seguido) {
                const autor = crear('strong', 'soporte-autor');
                if (mensaje.autor === 'BOT' && mensaje.nombre === BOT_IA) {
                    const marca = crear('span', 'soporte-marca-ia', 'IA');
                    marca.title = 'Respuesta generada con IA' + (proveedorIA ? ' de ' + proveedorIA : '');
                    autor.append(icono('bi-robot'), ' Asistente RescateVial ', marca);
                } else if (mensaje.autor === 'BOT') autor.append(icono('bi-robot'), ' ' + mensaje.nombre);
                else if (mensaje.autor === 'ASESOR' && cliente) autor.append(icono('bi-headset'), ' Asesor · ' + nombreVisible(mensaje.nombre));
                else autor.textContent = nombreVisible(mensaje.nombre);
                item.append(autor);
            }
            item.append(crear('p', '', mensaje.texto));
            if (mensaje.enlace) {
                const enlace = crear('a', 'soporte-enlace', mensaje.enlace.texto + ' →');
                enlace.href = mensaje.enlace.url;
                enlace.target = '_top';
                item.append(enlace);
            }
            const cuando = crear('time', '', hora.format(instante));
            cuando.dateTime = mensaje.enviado;
            cuando.title = fechaCompleta.format(instante);
            item.append(cuando);
            lista.append(item);
            // Solo el último mensaje del bot ofrece respuestas rápidas, y solo al cliente mientras atiende el bot.
            if (cliente && mensaje === ultimoBot && mensaje.opciones.length
                    && (vista.estado === 'BOT' || vista.estado === 'ATENDIDO')) {
                const opciones = crear('li', 'soporte-opciones');
                const botones = mensaje.opciones.map((opcion, i) => {
                    const boton = crear('button', PRINCIPALES.has(opcion) ? 'soporte-opcion-asesor' : '');
                    boton.type = 'button';
                    const datos = OPCIONES[opcion] || ['bi-chat-dots', opcion];
                    boton.append(icono(datos[0]), crear('span', '', datos[1]));
                    boton.title = opcion;
                    boton.addEventListener('click', () => elegir(i + 1));
                    return boton;
                });
                // El número enviado es el de la opción original; solo cambia el orden visual.
                opciones.append(...botones.filter(b => !b.classList.contains('soporte-opcion-asesor')),
                    ...botones.filter(b => b.classList.contains('soporte-opcion-asesor')));
                lista.append(opciones);
            }
        }
        // Mientras la IA prepara la respuesta: burbuja con puntos animados.
        if (vista.escribiendo) {
            const escribiendo = crear('li', 'soporte-mensaje soporte-bot soporte-escribiendo');
            escribiendo.setAttribute('aria-label', 'El asistente está escribiendo');
            escribiendo.append(crear('span'), crear('span'), crear('span'));
            lista.append(escribiendo);
            window.clearTimeout(dibujar.seguir);
            dibujar.seguir = window.setTimeout(() => actualizar(), 1200);
        }
        notaIA.hidden = !vista.ia;
        if (vista.ia) notaIATexto.textContent = 'Respuestas con IA de ' + vista.ia;
        if (estado) {
            estado.textContent = nombresEstado[vista.estado] + (vista.asesor && vista.estado !== 'ESPERA' ? ' · ' + nombreVisible(vista.asesor) : '');
            estado.dataset.estado = vista.estado.toLowerCase();
        }
        if (atendido) atendido.hidden = vista.estado === 'ATENDIDO' || vista.estado === 'BOT';
        if (cliente) texto.placeholder = vista.estado === 'ESPERA' || vista.estado === 'ASESOR'
            ? 'Escribe al asesor…' : 'Escribe tu mensaje o elige una opción…';
        const ultimo = vista.mensajes.at(-1)?.id || 0;
        if (ultimoVisto && ultimo > ultimoVisto && vista.mensajes.at(-1).autor !== (cliente ? 'CLIENTE' : 'ASESOR')) {
            window.rescatevialChatEfectos?.aviso?.();
        }
        ultimoVisto = ultimo;
        if (abajo || enviando) lista.scrollTop = lista.scrollHeight;
    }

    async function actualizar(leer = !document.hidden) {
        try {
            dibujar(await pedir(leer ? '?leer=true' : ''));
            if (!enviando) aviso.textContent = '';
        } catch (error) {
            aviso.textContent = error.message;
        }
    }

    async function elegir(numero) {
        if (enviando) return;
        enviando = true;
        try {
            dibujar(await pedir('/opcion', { numero, solicitud: crypto.randomUUID() }));
        } catch (error) {
            aviso.textContent = error.message;
        } finally {
            enviando = false;
            texto.focus({ preventScroll: true });
        }
    }

    formulario.addEventListener('submit', async evento => {
        evento.preventDefault();
        const valor = texto.value.trim();
        if (!valor || enviando) return;
        enviando = true;
        texto.value = '';
        aviso.textContent = 'Enviando…';
        try {
            dibujar(await pedir('/mensajes', { texto: valor, solicitud: crypto.randomUUID() }));
            aviso.textContent = '';
        } catch (error) {
            texto.value = valor;
            aviso.textContent = error.message;
        } finally {
            enviando = false;
        }
    });
    // El cuadro crece con el texto (hasta 5 líneas) y vuelve a una línea al enviar.
    function ajustarAltura() {
        if (!texto.offsetParent) return;
        texto.style.height = 'auto';
        const alto = texto.scrollHeight;
        texto.style.height = Math.min(alto, 132) + 'px';
        texto.style.overflowY = alto > 132 ? 'auto' : 'hidden';
    }
    texto.addEventListener('input', ajustarAltura);
    new MutationObserver(ajustarAltura).observe(lista, { childList: true });
    window.addEventListener('resize', ajustarAltura);

    // Enter envía; Shift+Enter hace salto de línea.
    texto.addEventListener('keydown', evento => {
        if (evento.key !== 'Enter' || evento.shiftKey || evento.isComposing) return;
        evento.preventDefault();
        formulario.requestSubmit();
    });
    atendido?.addEventListener('click', async () => {
        atendido.disabled = true;
        try {
            dibujar(await pedir('/atendido', {}));
        } catch (error) {
            aviso.textContent = error.message;
        } finally {
            atendido.disabled = false;
        }
    });

    // La ventana flotante pide el foco al abrirla el usuario.
    window.addEventListener('message', evento => {
        if (evento.origin === location.origin && evento.source === parent && evento.data?.tipo === 'rescatevial-enfocar') {
            texto.focus({ preventScroll: true });
        }
    });

    actualizar();
    window.setInterval(() => { if (!document.hidden) actualizar(); }, 3000);
    document.addEventListener('visibilitychange', () => { if (!document.hidden) actualizar(); });
})();
