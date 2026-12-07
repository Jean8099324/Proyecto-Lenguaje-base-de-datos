/*
 * PROYECTO: RESCATE VIAL CR
 * ARCHIVO: pago-tarjeta.js
 * DESCRIPCION: DIBUJA LA TARJETA MIENTRAS EL CLIENTE ESCRIBE Y DETECTA LA MARCA
 * (VISA, MASTERCARD, AMERICAN EXPRESS) POR LOS PRIMEROS DIGITOS.
 * LOS DATOS NO SE ENVIAN: SOLO SE MUESTRAN EN LA TARJETA DIBUJADA.
 */
(() => {
    const vista = document.getElementById('tarjetaVista');
    if (!vista) return;

    const campo = nombre => document.querySelector(`[data-campo="${nombre}"]`);
    const ver = nombre => vista.querySelectorAll(`[data-ver="${nombre}"]`);
    const poner = (nombre, texto) => ver(nombre).forEach(el => { el.textContent = texto; });

    // MARCA SEGUN EL INICIO DEL NUMERO
    function marca(digitos) {
        if (/^3[47]/.test(digitos)) return 'amex';
        if (/^4/.test(digitos)) return 'visa';
        if (/^5[1-5]/.test(digitos)) return 'mastercard';
        const prefijo = Number(digitos.slice(0, 4));
        if (digitos.length >= 4 && prefijo >= 2221 && prefijo <= 2720) return 'mastercard';
        return '';
    }

    // AMEX: 15 DIGITOS EN 4-6-5 Y CVV DE 4; LAS DEMAS: GRUPOS DE 4 Y CVV DE 3
    function agrupar(digitos, tipo) {
        if (tipo === 'amex') {
            return [digitos.slice(0, 4), digitos.slice(4, 10), digitos.slice(10, 15)].filter(Boolean).join(' ');
        }
        return digitos.replace(/(\d{4})(?=\d)/g, '$1 ');
    }

    function mascara(digitos, tipo) {
        const molde = tipo === 'amex' ? '#### ###### #####' : '#### #### #### ####';
        let i = 0;
        return molde.replace(/#/g, () => (i < digitos.length ? digitos[i++] : '•'));
    }

    // DISEÑO FIJO POR MARCA, DETERMINADA POR EL NUMERO INGRESADO.
    const DISENOS = { visa: 'agua', mastercard: 'oceano', amex: 'platino' };

    // ALGUNOS NUMEROS DE PRUEBA COMPLETOS MUESTRAN UN DISEÑO DISTINTO (LOS VERTICALES).
    const DISENOS_POR_NUMERO = {
        '4242424242424242': 'vertical',
        '371449635398431': 'vertical-dorso'
    };

    // DISEÑO ELEGIDO CON LOS CIRCULOS DEL COSTADO: VALE MIENTRAS EL NUMERO SEA DE ESA MARCA
    let disenoElegido = null;

    function escogerDiseno(tipo, digitos) {
        const elegido = disenoElegido && disenoElegido.marca === tipo ? disenoElegido.diseno : '';
        vista.dataset.diseno = DISENOS_POR_NUMERO[digitos] || elegido || DISENOS[tipo] || '';
        // EN ORO: JAGUAR EN AMERICAN EXPRESS Y AGUILA EN VISA (PIEZAS PRECOLOMBINAS)
        vista.dataset.pieza = vista.dataset.diseno === 'oro' ? (tipo === 'amex' ? 'jaguar' : 'aguila') : '';
        marcarSelector(tipo);
    }

    const numero = campo('numero');
    const nombre = campo('nombre');
    const vence = campo('vence');
    const cvv = campo('cvv');

    function actualizarNumero() {
        let digitos = numero.value.replace(/\D/g, '');
        const tipo = marca(digitos);
        digitos = digitos.slice(0, tipo === 'amex' ? 15 : (tipo === 'visa' ? 19 : 16));
        numero.value = agrupar(digitos, tipo);
        escogerDiseno(tipo, digitos);
        vista.dataset.marca = tipo;
        vista.dataset.numeroLargo = String(digitos.length > 16);
        const estado = document.getElementById('tarjetaMarca');
        if (estado) estado.textContent = ({ visa: 'Visa', mastercard: 'Mastercard', amex: 'American Express' })[tipo]
            || (digitos.length >= 4 ? 'Marca no reconocida' : 'Visa · Mastercard · American Express');
        poner('numero', digitos.length > 16 ? agrupar(digitos, tipo) : mascara(digitos, tipo));
        poner('ultimos', digitos.length >= 4 ? digitos.slice(-4) : '••••');

        const largoCvv = tipo === 'amex' ? 4 : 3;
        cvv.maxLength = largoCvv;
        cvv.placeholder = '•'.repeat(largoCvv);
        cvv.value = cvv.value.slice(0, largoCvv);
        actualizarCvv();
    }

    // SELECTOR DE MARCA Y DISEÑO (CIRCULOS AL COSTADO DE LA TARJETA)
    const OPCIONES = [
        {
            marca: 'visa', nombre: 'Visa', inicio: '4', disenos: [
                ['agua', 'Agua'], ['clasico', 'Clásico'], ['ornamento', 'Ornamento'], ['vertical', 'Vertical']]
        },
        {
            marca: 'mastercard', nombre: 'Mastercard', inicio: '55', disenos: [
                ['oceano', 'Océano'], ['negra', 'Negra'], ['vino', 'Vino']]
        },
        {
            marca: 'amex', nombre: 'American Express', inicio: '37', disenos: [
                ['platino', 'Platino'], ['vertical-dorso', 'Vertical']]
        }
    ];
    const selector = document.getElementById('tarjetaSelector');

    function marcarSelector(tipo) {
        if (!selector || !selector.querySelectorAll) return;
        selector.querySelectorAll('button').forEach(b => {
            const activo = b.dataset.marca === tipo && b.dataset.diseno === vista.dataset.diseno;
            b.setAttribute('aria-pressed', String(activo));
        });
    }

    function elegir(opcion, diseno) {
        let digitos = numero.value.replace(/\D/g, '');
        if (marca(digitos) !== opcion.marca) digitos = opcion.inicio; // SE ESCRIBE EL INICIO DE ESA MARCA
        disenoElegido = { marca: opcion.marca, diseno };
        numero.value = digitos;
        actualizarNumero();
        numero.focus();
        const fin = numero.value.length;
        if (numero.setSelectionRange) numero.setSelectionRange(fin, fin);
    }

    if (selector && document.createElement) {
        OPCIONES.forEach(opcion => {
            const grupo = document.createElement('div');
            grupo.className = 'rv-selector-grupo';
            const titulo = document.createElement('span');
            titulo.className = 'rv-selector-marca rv-selector-marca-' + opcion.marca;
            titulo.textContent = opcion.marca === 'amex' ? 'AMEX' : opcion.nombre.toUpperCase();
            grupo.append(titulo);
            opcion.disenos.forEach(([diseno, etiqueta]) => {
                const b = document.createElement('button');
                b.type = 'button';
                b.className = 'rv-selector-circulo';
                b.dataset.marca = opcion.marca;
                b.dataset.diseno = diseno;
                b.title = opcion.nombre + ' · ' + etiqueta;
                b.setAttribute('aria-label', opcion.nombre + ', diseño ' + etiqueta);
                b.setAttribute('aria-pressed', 'false');
                b.addEventListener('mousedown', e => e.preventDefault()); // NO QUITA EL FOCO DEL CAMPO
                b.addEventListener('click', () => elegir(opcion, diseno));
                grupo.append(b);
            });
            selector.append(grupo);
        });
    }

    function actualizarCvv() {
        cvv.value = cvv.value.replace(/\D/g, '');
        const visible = cvv.type === 'text';
        poner('cvv', (visible ? cvv.value : '•'.repeat(cvv.value.length)) || '•'.repeat(cvv.maxLength));
    }

    numero.addEventListener('input', actualizarNumero);
    nombre.addEventListener('input', () => {
        poner('nombre', nombre.value.trim().toUpperCase() || 'NOMBRE DEL TITULAR');
    });
    vence.addEventListener('input', () => {
        const d = vence.value.replace(/\D/g, '').slice(0, 4);
        vence.value = d.length > 2 ? d.slice(0, 2) + '/' + d.slice(2) : d;
        poner('vence', vence.value || 'MM/AA');
    });
    cvv.addEventListener('input', actualizarCvv);

    // OJO DEL CVV: MUESTRA U OCULTA EL CODIGO EN EL CAMPO Y EN LA TARJETA
    const ojo = document.getElementById('cvvOjo');
    if (ojo) {
        ojo.addEventListener('mousedown', e => e.preventDefault()); // NO QUITA EL FOCO DEL CVV
        ojo.addEventListener('click', () => {
            const mostrar = cvv.type === 'password';
            cvv.type = mostrar ? 'text' : 'password';
            ojo.setAttribute('aria-pressed', String(mostrar));
            ojo.setAttribute('aria-label', mostrar ? 'Ocultar CVV' : 'Mostrar CVV');
            ojo.title = mostrar ? 'Ocultar CVV' : 'Mostrar CVV';
            ojo.querySelector('i').className = mostrar ? 'bi bi-eye-slash' : 'bi bi-eye';
            actualizarCvv();
        });
    }

    // INCLINACION 3D CON EL MOUSE: LA TARJETA SE INCLINA HACIA EL PUNTERO Y EL REFLEJO SE MUEVE
    const sinMovimiento = matchMedia('(prefers-reduced-motion: reduce)').matches;
    if (!sinMovimiento && matchMedia('(pointer: fine)').matches) {
        vista.addEventListener('mousemove', e => {
            const caja = vista.getBoundingClientRect();
            const x = (e.clientX - caja.left) / caja.width;
            const y = (e.clientY - caja.top) / caja.height;
            const volteada = vista.classList.contains('rv-tarjeta-volteada');
            vista.classList.add('rv-tarjeta-inclinando');
            vista.style.setProperty('--inclina-x', ((0.5 - y) * 16).toFixed(2) + 'deg');
            vista.style.setProperty('--inclina-y', ((x - 0.5) * 20).toFixed(2) + 'deg');
            // EN EL DORSO LA IMAGEN ESTA ESPEJADA: EL REFLEJO SE CALCULA AL REVES EN X
            vista.style.setProperty('--luz-x', ((volteada ? 1 - x : x) * 100).toFixed(1) + '%');
            vista.style.setProperty('--luz-y', (y * 100).toFixed(1) + '%');
        });
        vista.addEventListener('mouseleave', () => {
            vista.classList.remove('rv-tarjeta-inclinando');
            ['--inclina-x', '--inclina-y', '--luz-x', '--luz-y'].forEach(v => vista.style.removeProperty(v));
        });
    }

    // VUELTA DE LA TARJETA: CADA CLIC LA VOLTEA; AL ENTRAR A UN CAMPO SE MUESTRA
    // EL LADO DONDE ESTA ESE DATO Y AL SALIR VUELVE AL FRENTE.
    const voltear = volteada => {
        const atras = typeof volteada === 'boolean' ? volteada : !vista.classList.contains('rv-tarjeta-volteada');
        vista.classList.toggle('rv-tarjeta-volteada', atras);

    };
    let cvvYaTeniaFoco = false;

    vista.addEventListener('mousedown', e => e.preventDefault()); // NO QUITA EL FOCO DEL CAMPO
    vista.addEventListener('click', () => voltear());

    cvv.addEventListener('mousedown', () => { cvvYaTeniaFoco = document.activeElement === cvv; });
    cvv.addEventListener('click', () => { if (cvvYaTeniaFoco) voltear(); });

    // QUE LADO MUESTRA CADA CAMPO: EN "VERTICAL-DORSO" EL NUMERO, EL VENCIMIENTO Y EL CVV VAN ATRAS;
    // EN LAS DEMAS SOLO EL CVV, SALVO AMERICAN EXPRESS Y EL DISEÑO VERTICAL (CVV AL FRENTE).
    function vaAtras(nombreCampo) {
        if (vista.dataset.diseno === 'vertical-dorso') return nombreCampo !== 'nombre';
        if (nombreCampo !== 'cvv') return false;
        return vista.dataset.marca !== 'amex' && vista.dataset.diseno !== 'vertical';
    }

    [numero, nombre, vence, cvv].forEach(c => {
        c.addEventListener('focus', () => {
            vista.classList.toggle('rv-tarjeta-activa-cvv', c === cvv);
            voltear(vaAtras(c.dataset.campo));
        });
        c.addEventListener('blur', () => {
            vista.classList.remove('rv-tarjeta-activa-cvv');
            voltear(false);
        });
    });

    // SI LA MARCA O EL DISEÑO CAMBIAN MIENTRAS SE ESCRIBE EL NUMERO, SE AJUSTA EL LADO
    numero.addEventListener('input', () => voltear(vaAtras('numero')));
    // Sincronizar también los valores restaurados por el navegador.
    actualizarNumero();
    poner('nombre', nombre.value.trim().toUpperCase() || 'NOMBRE DEL TITULAR');
    poner('vence', vence.value || 'MM/AA');
})();

/* PROCESAMIENTO Y CONFIRMACION DEL PAGO */
(() => {
    const formulario = document.querySelector('.rv-pago-formulario');
    if (!formulario) return;
    const boton = formulario.querySelector('button[type="submit"]');
    const obtener = id => document.getElementById(id);
    const modal = obtener('rvModalPago');
    if (!boton || !modal) return;
    const spinner = obtener('rvSpinnerPago'), exito = obtener('rvPagoExitoso'), error = obtener('rvPagoError');
    const titulo = obtener('rvTituloPago'), mensaje = obtener('rvMensajePago'), correo = obtener('rvResultadoCorreo'), continuar = obtener('rvContinuarPago');
    let enviando = false, destino = null;
    const lista = [];
    const rutaFacturas = new URL('../pagadas', formulario.action).href;
    function mostrarResultado(ok, resultado) {
        spinner.hidden = true; exito.hidden = !ok; error.hidden = ok;
        titulo.className = ok ? 'rv-titulo-exitoso' : 'rv-titulo-error';
        titulo.textContent = ok ? (resultado.yaPagada ? 'FACTURA YA PAGADA' : '¡PAGO CONFIRMADO CON ÉXITO!') : 'PAGO NO CONFIRMADO';
        mensaje.textContent = resultado.mensaje;
        correo.hidden = true;
        if (ok && resultado.estadoCorreo === 'ENVIADO') {
            correo.hidden = false; correo.className = 'rv-resultado-correo';
            correo.textContent = 'Factura PDF enviada al correo: ' + resultado.correoDestino;
        } else if (ok && resultado.estadoCorreo === 'NO_CONFIRMADO') {
            correo.hidden = false; correo.className = 'rv-resultado-correo rv-correo-advertencia';
            correo.textContent = 'Pago confirmado. No se pudo confirmar el envío del correo. Puedes consultar el PDF.';
        }
        destino = resultado.destino || rutaFacturas;
        continuar.textContent = ok ? 'Continuar' : 'Consultar facturas';
        continuar.hidden = false; continuar.focus();
    }
    formulario.addEventListener('submit', async evento => {
        evento.preventDefault();
        if (enviando || boton.disabled || !formulario.reportValidity()) return;
        enviando = true;
        const datos = new FormData(formulario);
        boton.disabled = true; boton.setAttribute('aria-busy', 'true');
        modal.hidden = false; spinner.hidden = false; exito.hidden = true; error.hidden = true; continuar.hidden = true; correo.hidden = true;
        titulo.textContent = 'PROCESANDO PAGO'; mensaje.textContent = 'Validando la transacción bancaria. Por favor, espera.';
        for (const elemento of document.body.children) {
            if (elemento !== modal && !elemento.matches('script,style,link')) { lista.push([elemento, elemento.inert]); elemento.inert = true; }
        }
        document.body.classList.add('rv-pago-bloqueado'); modal.focus();
        const minimo = new Promise(resolve => setTimeout(resolve, 3000));
        try {
            const respuesta = await fetch(formulario.action, { method: 'POST', body: new URLSearchParams(datos), credentials: 'same-origin', redirect: 'error', headers: { 'Accept': 'application/json', 'X-Requested-With': 'XMLHttpRequest' } });
            if (!(respuesta.headers.get('content-type') || '').includes('application/json')) throw new Error('Respuesta no reconocida');
            const resultado = await respuesta.json(); await minimo;
            mostrarResultado(respuesta.ok && resultado.pagoConfirmado === true, resultado);
        } catch (e) {
            await minimo; mostrarResultado(false, { mensaje: 'No se pudo verificar el resultado. Consulta tus facturas antes de volver a pagar.', destino: rutaFacturas });
        } finally { boton.removeAttribute('aria-busy'); }
    });
    continuar.addEventListener('click', () => {
        const url = new URL(destino || rutaFacturas, window.location.origin);
        if (url.origin === window.location.origin) window.location.assign(url.href);
    });
    window.addEventListener('pageshow', evento => { if (evento.persisted && enviando) window.location.reload(); });
})();
