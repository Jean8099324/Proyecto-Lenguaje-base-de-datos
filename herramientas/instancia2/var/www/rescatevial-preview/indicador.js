// Indicador de estado de la instancia 2. nginx lo inserta en cada página y sirve /_rv-preview/status,
// que escribe el supervisor (rescatevial-dev-watch). Sin BrowserSync: la recarga se decide por revisión
// y, si solo cambió CSS (campo "css"), se cambian las hojas de estilo sin recargar la página.
(() => {
    // Solo en la ventana principal: no dentro de marcos como el chat flotante.
    if (window.top !== window) return;
    const banner = document.createElement("div");
    banner.className = "rv-preview-status";
    banner.setAttribute("role", "status");
    const dot = document.createElement("span");
    dot.setAttribute("aria-hidden", "true");
    const label = document.createElement("span");
    banner.append(dot, label);
    document.body.append(banner);

    const labels = {
        offline: "Sin conexión", compiling: "Compilando…", restarting: "Reiniciando…",
        reloading: "Recargando…", error: "Error de compilación",
        unavailable: "Aplicación no disponible", updated: "Actualizado", live: "En vivo"
    };
    let phase = "offline";
    let updatedUntil = 0;
    let firstResponse = true;
    let pageRevision;
    let pageCss;
    let reloading = false;

    // Ventana emergente: se abre sola al compilar o reiniciar, va mostrando lo que se ejecuta y se cierra
    // sola cuando la aplicación queda lista (la página se recarga con la versión nueva).
    const BUSY = ["compiling", "restarting", "error", "unavailable"];
    const titles = {
        compiling: "Compilando los cambios…", restarting: "Iniciando la aplicación…",
        error: "Error de compilación: se mantiene la versión anterior", unavailable: "La aplicación no responde",
        ready: "Aplicación lista"
    };
    let popup = null;
    let lines, cursor, title, clock, more, commitLine;
    let seenEvents = new Set();
    let seenLog = [];
    let since = Date.now() / 1000;
    let busyPolls = 0;
    let currentStart = null;
    const time = t => new Date(t * 1000).toLocaleTimeString("es-CR", { hour: "2-digit", minute: "2-digit", second: "2-digit" });
    const elapsed = s => s < 60 ? `${Math.round(s)} s` : `${Math.floor(s / 60)} min ${Math.round(s % 60)} s`;

    function el(tag, cls, text) {
        const e = document.createElement(tag);
        if (cls) e.className = cls;
        if (text) e.textContent = text;
        return e;
    }
    function atBottom() { return lines.scrollHeight - lines.scrollTop - lines.clientHeight < 40; }
    function addLine(text, cls, t) {
        const stay = atBottom();
        const row = el("div", cls);
        if (t) row.append(el("time", "", time(t)));
        row.append(document.createTextNode(text));
        lines.insertBefore(row, cursor);
        while (lines.childElementCount > 400) lines.firstElementChild.remove();
        if (stay) lines.scrollTop = lines.scrollHeight;
        else more.hidden = false;
    }
    function openPopup(status) {
        if (popup) return;
        // Eventos anteriores a esta actualización no se repiten.
        const start = (status.fase_desde || Date.now() / 1000) - 120;
        seenEvents = new Set((status.eventos || []).filter(e => e.t < start).map(e => e.t + e.texto));
        seenLog = [];
        popup = el("section", "rv-popup");
        popup.setAttribute("role", "dialog");
        popup.setAttribute("aria-label", "Actualización en curso");
        const bar = el("div", "rv-popup-bar");
        title = el("b", "", "Actualizando…");
        clock = el("span", "rv-popup-clock");
        const close = el("button", "rv-popup-x", "×");
        close.type = "button";
        close.title = "Ocultar";
        // Cerrada a mano, no se vuelve a abrir en otras páginas durante esta misma etapa.
        close.addEventListener("click", () => {
            try { sessionStorage.setItem("rv-popup-cerrado", String(currentStart)); } catch {}
            closePopup();
        });
        bar.append(el("i"), title, clock, close);
        lines = el("div", "rv-popup-lines");
        lines.setAttribute("role", "log");
        cursor = el("span", "rv-popup-cursor");
        lines.append(cursor);
        lines.addEventListener("scroll", () => { if (atBottom()) more.hidden = true; });
        more = el("button", "rv-popup-more", "↓ Líneas nuevas");
        more.type = "button";
        more.hidden = true;
        more.addEventListener("click", () => { lines.scrollTop = lines.scrollHeight; more.hidden = true; });
        commitLine = el("div", "rv-popup-foot");
        popup.append(bar, lines, more, commitLine);
        document.body.append(popup);
        requestAnimationFrame(() => popup.classList.add("rv-popup-open"));
    }
    function closePopup(delay = 0) {
        const p = popup;
        if (!p) return;
        popup = null;
        setTimeout(() => {
            p.classList.remove("rv-popup-open");
            setTimeout(() => p.remove(), 300);
        }, delay);
    }
    function newLogLines(window_) {
        let k = Math.min(seenLog.length, window_.length);
        for (; k > 0; k--) {
            let same = true;
            for (let i = 0; i < k && same; i++) same = seenLog[seenLog.length - k + i] === window_[i];
            if (same) break;
        }
        seenLog = window_.slice();
        return window_.slice(k);
    }
    function updatePopup(status) {
        if (!popup) return;
        popup.dataset.state = status.phase;
        title.textContent = titles[status.phase] || "Actualizando…";
        for (const ev of status.eventos || []) {
            const key = ev.t + ev.texto;
            if (seenEvents.has(key)) continue;
            seenEvents.add(key);
            addLine("▸ " + ev.texto, "rv-step", ev.t);
        }
        for (const l of newLogLines(status.log || [])) {
            const level = l.match(/^(WARN|ERROR)\b/);
            addLine(l, level ? "rv-" + level[1].toLowerCase() : /^\[ERROR]|Exception|error:/i.test(l) ? "rv-error" : "");
        }
        if (status.fase_desde && status.phase !== "ready") since = status.fase_desde + (Date.now() / 1000 - (status.ahora || Date.now() / 1000));
        commitLine.textContent = (status.commit ? `Versión ${status.commit.hash} · ${status.commit.mensaje}` : "")
            + (status.total_cambios ? ` · ${status.total_cambios} archivo(s)` : "");
    }
    setInterval(() => { if (popup && clock) clock.textContent = elapsed(Math.max(0, Date.now() / 1000 - since)); }, 1000);

    function render() {
        const state = reloading ? "reloading"
            : phase === "ready" ? (Date.now() < updatedUntil ? "updated" : "live") : phase;
        banner.dataset.state = state;
        if (label.textContent !== labels[state]) label.textContent = labels[state];
    }
    function showUpdated() {
        updatedUntil = Date.now() + 3000;
        render();
        setTimeout(render, 3000);
    }
    // Cambia cada hoja de estilo del mismo sitio por la versión nueva; la vieja se quita cuando carga la nueva
    // (sin parpadeo). El indicador no se toca.
    function refreshCss(token) {
        for (const link of document.querySelectorAll('link[rel="stylesheet"][href]')) {
            const url = new URL(link.href, location.href);
            if (url.origin !== location.origin || url.pathname.startsWith("/_rv-preview/")) continue;
            url.searchParams.set("rv-css", token);
            const nuevo = link.cloneNode();
            nuevo.href = url.href;
            nuevo.addEventListener("load", () => link.remove(), { once: true });
            nuevo.addEventListener("error", () => nuevo.remove(), { once: true });
            link.after(nuevo);
        }
        showUpdated();
    }
    async function poll() {
        try {
            const response = await fetch("/_rv-preview/status", { cache: "no-store", signal: AbortSignal.timeout(3500) });
            if (!response.ok) throw new Error();
            const status = await response.json();
            phase = (status.phase === "ready" || status.phase in labels) ? status.phase : "offline";
            // Se abre si la actualización dura más de un sondeo (no por un parpadeo) y no se cerró a mano.
            busyPolls = BUSY.includes(phase) ? busyPolls + 1 : 0;
            if (BUSY.includes(phase)) currentStart = status.fase_desde;
            let closedByUser = false;
            try { closedByUser = sessionStorage.getItem("rv-popup-cerrado") === String(status.fase_desde); } catch {}
            if (busyPolls >= 2 && !closedByUser) openPopup(status);
            updatePopup(status);
            if (phase === "ready" && !reloading) {
                // La página se cargó con una revisión; si la app vuelve con otra (o la página se abrió
                // sin conexión), recargar para mostrar la versión nueva.
                if (pageRevision === undefined) pageRevision = firstResponse ? status.revision : null;
                if (pageRevision !== status.revision) {
                    reloading = true;
                    render();
                    try { sessionStorage.setItem("rv-preview-revision", status.revision); } catch {}
                    if (popup) {
                        // Se deja ver el final un momento y la ventana se cierra con la recarga.
                        addLine("✔ Aplicación lista. Recargando la página…", "rv-ok");
                        popup.dataset.state = "ready";
                        title.textContent = titles.ready;
                        setTimeout(() => location.reload(), 1500);
                    } else {
                        location.reload();
                    }
                    return;
                }
                if (popup) {
                    // Lista sin cambio de versión (p. ej. error de compilación ya resuelto): se cierra sola.
                    addLine("✔ Aplicación lista.", "rv-ok");
                    popup.dataset.state = "ready";
                    title.textContent = titles.ready;
                    closePopup(2000);
                }
                if (pageCss === undefined) pageCss = status.css;
                else if (status.css && status.css !== pageCss) {
                    pageCss = status.css;
                    refreshCss(status.css);
                }
                if (firstResponse) {
                    try {
                        const previous = sessionStorage.getItem("rv-preview-revision");
                        if (previous && previous !== status.revision) showUpdated();
                        sessionStorage.setItem("rv-preview-revision", status.revision);
                    } catch {}
                }
            }
        } catch {
            phase = "offline";
            if (pageRevision === undefined) pageRevision = null;
        }
        firstResponse = false;
        render();
        setTimeout(poll, document.hidden ? 3000 : 1000);
    }
    render();
    poll();
})();
