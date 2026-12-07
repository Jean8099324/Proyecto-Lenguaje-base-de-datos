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

    let phase = "offline";
    let updatedUntil = 0;
    let firstResponse = true;
    let connected = false;
    let pageRevision;
    let reloading = false;
    let everConnected = false;
    let stuck = false;
    // Vigilante de la recarga: si a los 8 s la página sigue aquí (la carga quedó esperando), se corta y se
    // vuelve a pedir, hasta 3 veces; después se avisa para recargar a mano. Una página nueva lo reinicia solo.
    let reloadTimer = null;
    function reloadNow(attempt = 1) {
        reloading = true;
        stuck = false;
        render();
        clearTimeout(reloadTimer);
        reloadTimer = setTimeout(() => {
            if (attempt < 3) {
                try { window.stop(); } catch {}
                location.reload();
                reloadNow(attempt + 1);
            } else {
                reloading = false;
                stuck = true;
                render();
            }
        }, 8000);
    }
    // Pestaña oculta: no se recarga ahora (competiría con la visible por las conexiones); se recarga al mostrarse.
    let waitingVisible = false;
    function reloadWhenVisible() {
        if (!document.hidden) {
            location.reload();
            reloadNow();
        } else if (!waitingVisible) {
            waitingVisible = true;
            document.addEventListener("visibilitychange", function alMostrar() {
                if (document.hidden) return;
                document.removeEventListener("visibilitychange", alMostrar);
                location.reload();
                reloadNow();
            });
        }
    }
    banner.addEventListener("click", () => { if (stuck) { try { window.stop(); } catch {} location.reload(); } });
    function render() {
        // phase "ready" sin socket: la app responde por HTTP pero falta el WebSocket de BrowserSync.
        const state = stuck ? "stuck" : reloading ? "reloading"
            : connected && phase === "ready" ? (Date.now() < updatedUntil ? "updated" : "live")
            : phase === "ready" ? (everConnected ? "reconnecting" : "connecting")
            : phase;
        const labels = {
            offline: "Sin conexión", connecting: "Conectando…", reconnecting: "Reconectando…",
            compiling: "Compilando…", restarting: "Reiniciando…", reloading: "Recargando…",
            error: "Error de compilación", unavailable: "Aplicación no disponible",
            updated: "Actualizado", live: "En vivo", stuck: "No responde · clic para recargar"
        };
        banner.dataset.state = state;
        if (label.textContent !== labels[state]) label.textContent = labels[state];
    }
    function showUpdated() {
        updatedUntil = Date.now() + 3000;
        render();
        setTimeout(render, 3000);
    }
    // El estado llega por el WebSocket de BrowserSync (evento rv:estado). Solo se consulta por HTTP una vez
    // al conectar (por si el aviso inicial llegó antes que este script) y, cada 3 s, mientras no haya socket.
    function connect() {
        const socket = window.___browserSync___?.socket;
        if (!socket || typeof socket.on !== "function") {
            setTimeout(connect, 500);
            return;
        }
        const sync = () => {
            connected = socket.connected;
            if (connected) everConnected = true;
            render();
            if (connected) poll();
        };
        socket.on("connect", sync);
        socket.on("disconnect", sync);
        socket.on("rv:estado", status => { if (status) apply(status); });
        // BrowserSync recarga por su cuenta; si la página no se fue en 8 s, la recarga el vigilante.
        const recargando = () => reloadNow();
        socket.on("browser:reload", recargando);
        // file:reload también llega cuando solo se inyecta un CSS (sin recargar la página): ese no cuenta.
        socket.on("file:reload", datos => {
            if (datos?.type !== "inject" && datos?.ext !== "css") recargando();
        });
        sync();
    }
    async function poll() {
        try {
            const response = await fetch("/_rv-preview/status", { signal: AbortSignal.timeout(3500) });
            if (!response.ok) throw new Error();
            apply(await response.json());
        } catch {
            phase = "offline";
            if (firstResponse) pageRevision = null;
            firstResponse = false;
            render();
        }
    }
    function pollWhileDisconnected() {
        if (!connected && !reloading) poll();
        setTimeout(pollWhileDisconnected, 3000);
    }
    function apply(status) {
        {
            phase = status.phase;
            // Autorrecuperación: si la app volvió con otra revisión (o la página se cargó sin conexión),
            // recargar aunque el aviso de BrowserSync se haya perdido.
            if (phase === "ready" && !reloading) {
                if (pageRevision === undefined) {
                    pageRevision = firstResponse ? status.revision : null;
                }
                if (pageRevision !== status.revision) {
                    try { sessionStorage.setItem("rv-preview-revision", status.revision); } catch {}
                    reloadWhenVisible();
                    return;
                }
            }
            if (phase === "ready" && firstResponse) {
                try {
                    const previous = sessionStorage.getItem("rv-preview-revision");
                    if (previous && previous !== status.revision) showUpdated();
                    if (status.revision) sessionStorage.setItem("rv-preview-revision", status.revision);
                } catch {}
            }
            firstResponse = false;
        }
        render();
    }
    render();
    connect();
    pollWhileDisconnected();
})();
