const net = require('node:net');

// localhost en Windows se resuelve primero como ::1 (IPv6). Si solo se escucha en 127.0.0.1, cada conexión
// nueva de Chrome pierde ~300 ms antes de caer a IPv4 (medido: 210 ms con curl, 2 ms con 127.0.0.1).
// Este reenvío escucha en [::1]:3000 y pasa los bytes a 127.0.0.1:3000 (también sirve para el WebSocket).
// Solo en la máquina local: ::1 no es accesible desde la red.
net.createServer(cliente => {
    const destino = net.connect(3000, '127.0.0.1');
    const cerrar = () => { cliente.destroy(); destino.destroy(); };
    cliente.on('error', cerrar);
    destino.on('error', cerrar);
    cliente.pipe(destino).pipe(cliente);
}).on('error', error => console.log('Reenvío [::1]:3000 no disponible: ' + error.message))
  .listen(3000, '::1');

module.exports = {
    ...require('./indicador.cjs'),
    listen: '127.0.0.1',
    port: 3000,
    // Conexiones reutilizables: el proxy respondía "Connection: close" en cada archivo y Chrome tenía que abrir una
    // conexión nueva por cada JS, CSS o consulta (con varias pestañas, colas de varios segundos).
    proxy: {
        target: 'http://127.0.0.1:8080',
        // Sin agent en las opciones: BrowserSync las envía por el socket y un objeto Agent no se puede serializar.
        proxyOptions: { changeOrigin: false },
        proxyRes: [respuesta => { delete respuesta.headers.connection; }]
    },
    // Solo CSS (se inyecta sin recargar). La recarga de páginas la hace el indicador al ver una revisión nueva:
    // primero la pestaña a la vista y las ocultas al mostrarse. Si BrowserSync recargaba todas a la vez, con
    // varias pestañas competían por las 6 conexiones de Chrome y cada una tardaba 15-20 s (prueba-recarga.cjs).
    files: ['target/classes/static/**/*.css'],
    injectChanges: true,
    // Sin esperas extra: el supervisor ya espera a que el archivo termine de guardarse antes de copiarlo.
    reloadDelay: 0,
    reloadDebounce: 0,
    open: false,
    ui: false,
    notify: false,
    ghostMode: false,
    online: false,
    // Solo WebSocket: el sondeo HTTP inicial de socket.io ocupaba una de las 6 conexiones por servidor de Chrome
    // en cada pestaña, y con varias pestañas las páginas se quedaban cargando y el indicador en "Sin conexión".
    // Reconexión sin límite: con el valor por defecto (50 intentos) una pestaña se rendía tras un reinicio largo.
    socket: {
        socketIoClientConfig: { transports: ['websocket'], reconnectionAttempts: 1000000000 }
    }
};
