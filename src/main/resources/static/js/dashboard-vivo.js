// Dashboard en vivo: renueva contadores, gráfico e incidentes recientes sin recargar la página.
// Se actualiza al instante cuando la app avisa que se guardó un servicio (evento «rescatevial-servicios»
// de observacion-temporal.js) y, como respaldo, cada 30 segundos mientras la pestaña está a la vista.
(function () {
    'use strict';

    const marca = document.querySelector('[data-dashboard-actualizado]');
    const aviso = document.querySelector('[data-dashboard-aviso]');
    const cuerpo = document.querySelector('[data-incidentes-recientes]');
    if (!marca || !cuerpo) return;

    const INTERVALO = 30_000;
    const hora = new Intl.DateTimeFormat('es-CR', {
        hour: 'numeric', minute: '2-digit', second: '2-digit', timeZone: 'America/Costa_Rica'
    });

    // Incidentes ya vistos: los que aparezcan después son servicios nuevos.
    const vistos = new Set();
    cuerpo.querySelectorAll('tr td:first-child strong').forEach(celda => vistos.add(celda.textContent.trim()));
    const nuevos = new Map(); // id → datos del incidente, para la franja de aviso

    let consultando = false;
    let pendiente = false;

    function mostrarMomento(momento) {
        const fecha = momento ? new Date(momento) : new Date();
        marca.querySelector('span').textContent = `Actualizado a las ${hora.format(fecha)}`;
        marca.classList.remove('dashboard-actualizado-error');
    }

    function celda(texto) {
        const td = document.createElement('td');
        td.textContent = texto;
        return td;
    }

    function fila(incidente) {
        const tr = document.createElement('tr');
        const id = document.createElement('td');
        const fuerte = document.createElement('strong');
        fuerte.textContent = incidente.id || '';
        id.append(fuerte);

        const ubicacion = document.createElement('td');
        const icono = document.createElement('i');
        icono.className = 'bi bi-geo-alt';
        const lugar = document.createElement('span');
        lugar.textContent = incidente.ubicacion || '';
        ubicacion.append(icono, ' ', lugar);

        const estado = document.createElement('td');
        const etiqueta = document.createElement('span');
        etiqueta.className = `status-label ${incidente.claseEstado || ''}`.trim();
        etiqueta.textContent = incidente.estado || '';
        estado.append(etiqueta);

        tr.append(id, ubicacion, celda(incidente.tipo || ''), estado,
            celda(incidente.fecha || '—'), celda(incidente.hora || ''));
        if (nuevos.has(incidente.id)) tr.classList.add('dashboard-fila-nueva');
        return tr;
    }

    function pintarIncidentes(lista) {
        const filas = (lista || []).map(fila);
        if (!filas.length) {
            const tr = document.createElement('tr');
            const td = celda('No hay incidentes registrados.');
            td.colSpan = 6;
            tr.append(td);
            filas.push(tr);
        }
        cuerpo.replaceChildren(...filas);
    }

    function pintarAviso() {
        if (!aviso) return;
        if (!nuevos.size) {
            aviso.hidden = true;
            aviso.replaceChildren();
            return;
        }
        const icono = document.createElement('i');
        icono.className = 'bi bi-bell-fill';
        icono.setAttribute('aria-hidden', 'true');
        const texto = document.createElement('span');
        texto.textContent = nuevos.size === 1 ? 'Nuevo servicio:' : `${nuevos.size} servicios nuevos:`;
        const enlaces = document.createElement('span');
        enlaces.className = 'dashboard-aviso-enlaces';
        nuevos.forEach((incidente, id) => {
            const enlace = document.createElement('a');
            enlace.href = `/incidentes/detalle/${encodeURIComponent(id)}`;
            enlace.textContent = `#${id} · ${incidente.tipo || 'Incidente'} · ${incidente.ubicacion || ''}`.replace(/ · $/, '');
            enlaces.append(enlace);
        });
        const cerrar = document.createElement('button');
        cerrar.type = 'button';
        cerrar.className = 'dashboard-aviso-cerrar';
        cerrar.setAttribute('aria-label', 'Cerrar aviso');
        cerrar.innerHTML = '<i class="bi bi-x-lg" aria-hidden="true"></i>';
        cerrar.addEventListener('click', () => {
            nuevos.clear();
            cuerpo.querySelectorAll('.dashboard-fila-nueva').forEach(tr => tr.classList.remove('dashboard-fila-nueva'));
            pintarAviso();
        });
        aviso.replaceChildren(icono, texto, enlaces, cerrar);
        aviso.hidden = false;
    }

    function pintarDatos(datos) {
        document.querySelectorAll('[data-dato]').forEach(elemento => {
            const valor = datos[elemento.dataset.dato];
            if (valor !== undefined && valor !== null) elemento.textContent = valor;
        });

        // Mismos colores y proporciones que calcula IndexController.
        const grafico = document.querySelector('[data-grafico-unidades]');
        const total = Number(datos.totalUnidades) || 0;
        if (grafico) {
            const grados = valor => (total > 0 ? (360 * valor) / total : 0).toFixed(3);
            const a = grados(datos.unidadesDisponibles);
            const b = grados(datos.unidadesDisponibles + datos.unidadesAsignadas);
            const c = grados(datos.unidadesDisponibles + datos.unidadesAsignadas + datos.unidadesEnServicio);
            grafico.style.background = `conic-gradient(#2c9b5f 0deg ${a}deg, #e2a526 ${a}deg ${b}deg, `
                + `#3979c5 ${b}deg ${c}deg, #d9dee3 ${c}deg 360deg)`;
        }

        const lista = datos.incidentesRecientes || [];
        let hubo = false;
        lista.forEach(incidente => {
            if (incidente.id && !vistos.has(incidente.id)) {
                vistos.add(incidente.id);
                nuevos.set(incidente.id, incidente);
                hubo = true;
            }
        });
        pintarIncidentes(lista);
        pintarAviso();
        // Sonido de aviso, distinto del de ingreso de usuarios.
        if (hubo) window.rescatevialChatEfectos?.aviso?.();
    }

    async function consultar() {
        if (consultando) {
            pendiente = true;
            return;
        }
        consultando = true;
        try {
            const respuesta = await fetch('/api/dashboard', {
                cache: 'no-store', headers: { Accept: 'application/json' }
            });
            // Sesión vencida: el servidor redirige al login y la respuesta ya no es JSON.
            if (!respuesta.ok || !respuesta.headers.get('content-type')?.includes('json')) throw new Error();
            const estado = await respuesta.json();
            pintarDatos(estado.datos || {});
            mostrarMomento(estado.actualizado);
        } catch {
            marca.querySelector('span').textContent = 'No se pudo actualizar; se reintentará en 30 s';
            marca.classList.add('dashboard-actualizado-error');
        } finally {
            consultando = false;
            if (pendiente) {
                pendiente = false;
                consultar();
            }
        }
    }

    mostrarMomento(marca.dataset.momento);
    window.addEventListener('rescatevial-servicios', consultar);
    window.setInterval(() => {
        if (!document.hidden) consultar();
    }, INTERVALO);
    document.addEventListener('visibilitychange', () => {
        if (!document.hidden) consultar();
    });
})();
