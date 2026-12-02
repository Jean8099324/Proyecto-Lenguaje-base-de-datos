document.addEventListener("DOMContentLoaded", () => {
    // Algunas vistas antiguas declaran la barra con clase, pero sin id.
    const sidebar = document.getElementById("sidebar") || document.querySelector(".sidebar");
    const overlay = document.getElementById("sidebarOverlay");
    const cerrar = () => {
        sidebar?.classList.remove("open");
        overlay?.classList.remove("show");
    };
    document.getElementById("menuButton")?.addEventListener("click", () => {
        sidebar?.classList.add("open");
        overlay?.classList.add("show");
    });
    document.getElementById("closeSidebar")?.addEventListener("click", cerrar);
    overlay?.addEventListener("click", cerrar);
    const ruta = window.location.pathname;
    const menuFacturacion = sidebar?.querySelector(".facturacion-menu");
    const navegacion = sidebar?.querySelector(".sidebar-nav");
    const claveEstado = "rescatevial.sidebar";
    let estadoGuardado = null;
    try {
        estadoGuardado = JSON.parse(sessionStorage.getItem(claveEstado));
    } catch (_) {
        // La navegación también funciona si el almacenamiento no está disponible.
    }
    if (menuFacturacion) {
        menuFacturacion.open = ruta.startsWith("/facturas")
            || estadoGuardado?.facturacionAbierta === true;
    }
    // Restaurar después de abrir el submenú para recuperar la altura correcta.
    if (navegacion && Number.isFinite(estadoGuardado?.posicion)) {
        navegacion.scrollTop = estadoGuardado.posicion;
    }
    const guardarEstado = () => {
        if (!navegacion) return;
        try {
            sessionStorage.setItem(claveEstado, JSON.stringify({
                posicion: navegacion.scrollTop,
                facturacionAbierta: menuFacturacion?.open === true
            }));
        } catch (_) {
            // No impedir la navegación cuando el navegador bloquea sessionStorage.
        }
    };
    sidebar?.addEventListener("click", evento => {
        if (evento.target.closest("a[href]")) guardarEstado();
    });
    menuFacturacion?.addEventListener("toggle", guardarEstado);
    window.addEventListener("pagehide", guardarEstado);
    sidebar?.querySelectorAll(".nav-link[href]").forEach(enlace => {
        const destino = enlace.getAttribute("href");
        const esFactura = enlace.closest(".facturacion-submenu");
        const urlDestino = new URL(destino, window.location.origin);
        const activo = esFactura
            ? ruta === urlDestino.pathname && new URLSearchParams(window.location.search).get("estado") === urlDestino.searchParams.get("estado")
            : destino === "/dashboard" ? ruta === destino
            : destino !== "#" && ruta.startsWith(destino.replace(/\/listado$/, ""));
        enlace.classList.toggle("active", activo);
        if (activo) enlace.setAttribute("aria-current", "page");
        else enlace.removeAttribute("aria-current");
    });
});
