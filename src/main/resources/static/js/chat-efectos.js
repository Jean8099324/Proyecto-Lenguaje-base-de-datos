// Sonido, vibración y sacudida del chat. Lo usan la página de Mensajes y la ventana flotante.
(() => {
    let audio;

    function contexto() {
        const Contexto = window.AudioContext || window.webkitAudioContext;
        if (!Contexto) return null;
        audio ||= new Contexto();
        if (audio.state === 'suspended') audio.resume().catch(() => {});
        return audio;
    }

    // Los navegadores solo permiten sonido después de que la persona interactúa con la página.
    for (const evento of ['pointerdown', 'keydown']) {
        document.addEventListener(evento, () => contexto(), { once: true, passive: true });
    }

    function tono(ctx, inicio, duracion, frecuencia, tipo, volumen) {
        const oscilador = ctx.createOscillator();
        const ganancia = ctx.createGain();
        oscilador.type = tipo;
        oscilador.frequency.setValueAtTime(frecuencia, inicio);
        ganancia.gain.setValueAtTime(0.0001, inicio);
        ganancia.gain.exponentialRampToValueAtTime(volumen, inicio + 0.02);
        ganancia.gain.exponentialRampToValueAtTime(0.0001, inicio + duracion);
        oscilador.connect(ganancia).connect(ctx.destination);
        oscilador.start(inicio);
        oscilador.stop(inicio + duracion + 0.03);
    }

    // Zumbido: vibración grave y continua con traqueteo metálico, como un aparato que se sacude.
    function sonidoZumbido(ctx) {
        const t = ctx.currentTime;
        const fin = t + 1.0;

        const salida = ctx.createGain();
        salida.gain.setValueAtTime(0.0001, t);
        salida.gain.exponentialRampToValueAtTime(0.5, t + 0.03);
        salida.gain.setValueAtTime(0.5, t + 0.6);
        salida.gain.exponentialRampToValueAtTime(0.0001, fin);
        salida.connect(ctx.destination);

        // El traqueteo: el volumen sube y baja unas 30 veces por segundo.
        const traqueteo = ctx.createGain();
        traqueteo.gain.setValueAtTime(0.5, t);
        const pulso = ctx.createOscillator();
        pulso.type = 'square';
        pulso.frequency.setValueAtTime(32, t);
        pulso.frequency.linearRampToValueAtTime(24, fin);
        const profundidad = ctx.createGain();
        profundidad.gain.setValueAtTime(0.5, t);
        pulso.connect(profundidad).connect(traqueteo.gain);
        traqueteo.connect(salida);

        // Cuerpo grave del motor, con un leve temblor de tono.
        const cuerpo = ctx.createOscillator();
        cuerpo.type = 'sawtooth';
        cuerpo.frequency.setValueAtTime(150, t);
        cuerpo.frequency.linearRampToValueAtTime(135, fin);
        const temblor = ctx.createOscillator();
        temblor.frequency.setValueAtTime(9, t);
        const temblorProfundidad = ctx.createGain();
        temblorProfundidad.gain.setValueAtTime(6, t);
        temblor.connect(temblorProfundidad).connect(cuerpo.frequency);
        const filtroCuerpo = ctx.createBiquadFilter();
        filtroCuerpo.type = 'lowpass';
        filtroCuerpo.frequency.setValueAtTime(1400, t);
        const volumenCuerpo = ctx.createGain();
        volumenCuerpo.gain.setValueAtTime(0.35, t);
        cuerpo.connect(filtroCuerpo).connect(volumenCuerpo).connect(traqueteo);

        // Armónico medio que le da el tono de "brrr".
        const medio = ctx.createOscillator();
        medio.type = 'square';
        medio.frequency.setValueAtTime(300, t);
        medio.frequency.linearRampToValueAtTime(270, fin);
        const volumenMedio = ctx.createGain();
        volumenMedio.gain.setValueAtTime(0.08, t);
        medio.connect(volumenMedio).connect(traqueteo);

        // Timbre de casa: "din" agudo y "don" más grave, con sonido de campana que se apaga despacio.
        for (const [inicio, nota] of [[t, 659], [t + 0.38, 523]]) {
            for (const [multiplo, volumen] of [[1, 0.22], [2, 0.06], [3, 0.025]]) {
                const campana = ctx.createOscillator();
                campana.type = 'sine';
                campana.frequency.setValueAtTime(nota * multiplo, inicio);
                const volumenCampana = ctx.createGain();
                volumenCampana.gain.setValueAtTime(0.0001, inicio);
                volumenCampana.gain.exponentialRampToValueAtTime(volumen, inicio + 0.01);
                volumenCampana.gain.exponentialRampToValueAtTime(0.0001, inicio + 1.1 / multiplo);
                campana.connect(volumenCampana).connect(ctx.destination);
                campana.start(inicio);
                campana.stop(inicio + 1.1 / multiplo + 0.02);
            }
        }

        for (const fuente of [pulso, cuerpo, temblor, medio]) {
            fuente.start(t);
            fuente.stop(fin + 0.05);
        }
    }

    function aviso() {
        const ctx = contexto();
        if (!ctx) return;
        const t = ctx.currentTime;
        tono(ctx, t, 0.16, 880, 'sine', 0.14);
        tono(ctx, t + 0.15, 0.22, 1320, 'sine', 0.11);
    }

    function sacudir(elemento) {
        if (!elemento?.animate) return;
        const desplazamientos = [[0, 0], [-14, -3], [12, 3], [-10, -2], [8, 2], [-6, -1], [4, 1], [0, 0]];
        elemento.animate(desplazamientos.map(([x, y]) => ({ transform: `translate(${x}px, ${y}px)` })),
            { duration: 650, easing: 'ease-out' });
    }

    function zumbido(elemento) {
        const ctx = contexto();
        if (ctx) sonidoZumbido(ctx);
        navigator.vibrate?.([120, 60, 120, 60, 200]);
        sacudir(elemento);
    }

    // Sensor de puerta: dos campanadas cortas. Al abrir suben de tono y al cerrar bajan.
    function puerta(notas) {
        const ctx = contexto();
        if (!ctx) return;
        const t = ctx.currentTime;
        notas.forEach((nota, posicion) => {
            const inicio = t + posicion * 0.22;
            for (const [multiplo, volumen] of [[1, 0.16], [2, 0.03]]) {
                const campana = ctx.createOscillator();
                campana.type = 'sine';
                campana.frequency.setValueAtTime(nota * multiplo, inicio);
                const volumenCampana = ctx.createGain();
                volumenCampana.gain.setValueAtTime(0.0001, inicio);
                volumenCampana.gain.exponentialRampToValueAtTime(volumen, inicio + 0.008);
                volumenCampana.gain.exponentialRampToValueAtTime(0.0001, inicio + 0.7 / multiplo);
                campana.connect(volumenCampana).connect(ctx.destination);
                campana.start(inicio);
                campana.stop(inicio + 0.7 / multiplo + 0.02);
            }
        });
    }

    // Alguien inicia sesión por SSH: la puerta se abre.
    const entrada = () => puerta([1047, 1319]);
    // Alguien cierra sesión o se corta su conexión: la puerta se cierra.
    const salida = () => puerta([1319, 1047]);

    window.rescatevialChatEfectos = { aviso, zumbido, sacudir, entrada, salida };
})();
