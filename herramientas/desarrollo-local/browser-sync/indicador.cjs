const fs = require("node:fs");
const path = require("node:path");

const routes = {
    "/_rv-preview/status": ["estado.json", "application/json"],
    "/_rv-preview/indicador.js": ["indicador.js", "text/javascript"],
    "/_rv-preview/indicador.css": ["indicador.css", "text/css"]
};

const archivoEstado = path.join(__dirname, "estado.json");

function leerEstado() {
    try {
        return JSON.parse(fs.readFileSync(archivoEstado, "utf8"));
    } catch {
        return null;
    }
}

module.exports = {
    snippetOptions: {
        rule: {
            match: /<\/body>/i,
            fn: (snippet, closingTag) => snippet +
                '<link rel="stylesheet" href="/_rv-preview/indicador.css">' +
                '<script defer src="/_rv-preview/indicador.js"></script>' + closingTag
        }
    },
    // El estado viaja por el WebSocket de BrowserSync: así las pestañas no consultan por HTTP cada segundo
    // (esas consultas competían por las 6 conexiones por servidor de Chrome y dejaban "Sin conexión").
    callbacks: {
        ready: (error, bs) => {
            if (error || !bs.io) return;
            const sockets = bs.io.sockets;
            let ultimo = JSON.stringify(leerEstado());
            sockets.on("connection", socket => socket.emit("rv:estado", leerEstado()));
            fs.watchFile(archivoEstado, { interval: 300 }, () => {
                const estado = leerEstado();
                const texto = JSON.stringify(estado);
                if (estado && texto !== ultimo) {
                    ultimo = texto;
                    sockets.emit("rv:estado", estado);
                }
            });
        }
    },
    middleware: [(request, response, next) => {
        const route = request.url.split("?")[0];
        if (!Object.hasOwn(routes, route)) return next();
        const [filename, type] = routes[route];
        fs.readFile(path.join(__dirname, filename), (error, content) => {
            response.setHeader("Cache-Control", "no-store");
            response.setHeader("Content-Type", type + "; charset=utf-8");
            response.statusCode = error ? 503 : 200;
            response.end(error ? "" : content);
        });
    }]
};
