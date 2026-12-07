/*
 * Finalizar inspección en tres pantallas: revisión → resultado → confirmar.
 * Solo se ve una pantalla a la vez; nada se guarda hasta "Confirmar y finalizar".
 */
document.addEventListener("DOMContentLoaded", () => {
    const formulario = document.querySelector(".inspeccion-finalizar");
    if (!formulario) return;

    const pantallas = [...formulario.querySelectorAll("[data-pantalla]")];
    const bloques = [...formulario.querySelectorAll("[data-para]")];
    const tarjeta = formulario.closest(".tecnico-cierre") || formulario;

    const resultado = () => formulario.querySelector('input[name="resultado"]:checked')?.value;

    /* Campos de la pantalla que se ven ahora y que deben estar completos para seguir. */
    const pantallaValida = pantalla => {
        const campos = [...pantalla.querySelectorAll("input, select, textarea")]
            .filter(campo => !campo.closest("[hidden]") && campo.type !== "radio");
        for (const campo of campos) {
            if (campo.required && !campo.value.trim()) {
                campo.reportValidity?.();
                campo.focus();
                return false;
            }
            if (!campo.checkValidity()) {
                campo.reportValidity();
                return false;
            }
        }
        return true;
    };

    const mostrarBloques = () => {
        const valor = resultado();
        bloques.forEach(bloque => {
            const visible = !!valor && bloque.dataset.para.split(" ").includes(valor);
            bloque.hidden = !visible;
            bloque.querySelectorAll("select:not([data-dinamico])").forEach(campo => {
                campo.required = visible;
                if (!visible) campo.value = "";
            });
        });
        const eco = formulario.querySelector('[data-eco="hallazgos"]');
        if (eco) eco.textContent = formulario.querySelector("#hallazgos")?.value.trim() || "";
    };

    const ir = (nombre, desplazar = true) => {
        pantallas.forEach(p => { p.hidden = p.dataset.pantalla !== nombre; });
        mostrarBloques();
        if (!desplazar) return;
        tarjeta.scrollIntoView({ behavior: "smooth", block: "start" });
        const primero = formulario.querySelector(`[data-pantalla="${nombre}"] :is(textarea, select, input:not([type=radio]))`);
        if (primero && !primero.closest("[hidden]")) primero.focus({ preventScroll: true });
    };

    formulario.addEventListener("click", evento => {
        const boton = evento.target.closest("[data-ir]");
        if (!boton) return;
        const actual = boton.closest("[data-pantalla]");
        const destino = boton.dataset.ir;
        const avanza = pantallas.indexOf(formulario.querySelector(`[data-pantalla="${destino}"]`)) > pantallas.indexOf(actual);
        if (avanza && !pantallaValida(actual)) return;
        ir(destino);
    });

    /* Caso D: al escoger el taller se cargan sus grúas y operadores disponibles. */
    const cajaGruas = formulario.querySelector(".cierre-gruas");
    const taller = formulario.querySelector("#idTaller");
    let consulta = 0;

    const llenar = (select, opciones, vacio) => {
        select.replaceChildren(new Option(vacio, ""),
            ...opciones.map(o => new Option(o.texto, o.valor)));
        if (opciones.length === 1) select.value = opciones[0].valor;
    };

    const cargarGruas = async () => {
        if (!cajaGruas || !taller) return;
        const estado = cajaGruas.querySelector(".cierre-gruas-estado");
        const campos = cajaGruas.querySelector(".cierre-gruas-campos");
        const grua = cajaGruas.querySelector("#idGrua");
        const operador = cajaGruas.querySelector("#idOperadorGrua");
        campos.hidden = true;
        grua.required = operador.required = false;
        grua.value = operador.value = "";
        if (resultado() !== "D" || !taller.value) {
            estado.textContent = "Escoge el taller para ver las grúas disponibles.";
            return;
        }
        const numero = ++consulta;
        estado.innerHTML = '<span class="guardar-spinner" aria-hidden="true"></span> Buscando grúas disponibles…';
        try {
            const url = new URL(cajaGruas.dataset.url, location.origin);
            url.searchParams.set("taller", taller.value);
            const respuesta = await fetch(url, { headers: { Accept: "application/json" } });
            if (!respuesta.ok) throw new Error(respuesta.status);
            const datos = await respuesta.json();
            if (numero !== consulta) return;
            const vacia = !datos.operadores.length || (!datos.conTurnos && !datos.gruas.length);
            if (vacia) {
                estado.innerHTML = '<i class="bi bi-exclamation-triangle" aria-hidden="true"></i> No hay grúas disponibles en este taller. Al confirmar, la solicitud pasa a <strong>servicio al cliente</strong>.';
                return;
            }
            estado.textContent = "Asigna la grúa que atenderá el traslado.";
            cajaGruas.querySelector(".cierre-gruas-grua").hidden = datos.conTurnos;
            if (!datos.conTurnos) {
                llenar(grua, datos.gruas.map(g => ({ valor: g.id, texto: g.etiqueta })), "Selecciona una grúa");
                grua.required = true;
            }
            llenar(operador, datos.operadores.map(o => ({
                valor: o.id,
                texto: datos.conTurnos && o.gruaEtiqueta ? `${o.nombre} · ${o.gruaEtiqueta}` : o.nombre
            })), "Selecciona el operador");
            operador.required = true;
            campos.hidden = false;
        } catch (error) {
            if (numero !== consulta) return;
            estado.textContent = "No se pudieron consultar las grúas. Cambia el taller para intentar de nuevo.";
        }
    };

    taller?.addEventListener("change", cargarGruas);

    /* Un toque en el resultado lo escoge y pasa a confirmar. */
    formulario.addEventListener("change", evento => {
        if (evento.target.name === "resultado") {
            ir("confirmar");
            cargarGruas();
        }
    });

    formulario.addEventListener("submit", evento => {
        const confirmar = formulario.querySelector('[data-pantalla="confirmar"]');
        if (!resultado()) {
            evento.preventDefault();
            evento.stopImmediatePropagation();
            ir("resultado");
            return;
        }
        if (!pantallaValida(confirmar)) {
            evento.preventDefault();
            evento.stopImmediatePropagation();
        }
    }, true);

    ir("revision", false);
});

/* Repuestos usados: el buscador filtra la lista de repuestos mientras se escribe. */
document.addEventListener("input", evento => {
    const buscador = evento.target.closest("[data-filtra]");
    if (!buscador) return;
    const lista = document.querySelector(buscador.dataset.filtra);
    if (!lista) return;
    const texto = buscador.value.trim().toLowerCase().normalize("NFD").replace(/[̀-ͯ]/g, "");
    const palabras = texto.split(/\s+/).filter(Boolean);
    let primera = null;
    [...lista.options].forEach(opcion => {
        if (!opcion.value) return;
        const nombre = opcion.text.toLowerCase().normalize("NFD").replace(/[̀-ͯ]/g, "");
        const visible = palabras.every(p => nombre.includes(p));
        opcion.hidden = !visible;
        if (visible && !primera) primera = opcion;
    });
    if (lista.selectedOptions[0]?.hidden) lista.value = "";
    if (primera && palabras.length && !lista.value) lista.value = primera.value;
});
