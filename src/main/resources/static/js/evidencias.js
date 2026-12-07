document.addEventListener("DOMContentLoaded", () => {
    document.querySelectorAll("[data-evidence-camera-form]").forEach((form) => {
        const video = form.querySelector("[data-camera-preview]");
        const startButton = form.querySelector("[data-camera-start]");
        const captureButton = form.querySelector("[data-camera-capture]");
        const status = form.querySelector("[data-camera-status]");
        let stream = null;

        const detenerCamara = () => {
            if (stream) stream.getTracks().forEach((track) => track.stop());
            stream = null;
            video.srcObject = null;
            captureButton.disabled = true;
        };

        startButton.addEventListener("click", async () => {
            status.textContent = "Solicitando acceso a la cámara…";
            try {
                detenerCamara();
                stream = await navigator.mediaDevices.getUserMedia({
                    audio: false,
                    video: { facingMode: { ideal: "environment" } }
                });
                video.srcObject = stream;
                video.hidden = false;
                await video.play();
                captureButton.disabled = false;
                status.textContent = "Cámara lista. Encuadrá la escena y tomá la foto.";
            } catch (error) {
                detenerCamara();
                status.textContent = "No se pudo abrir la cámara. Revisá el permiso del navegador y que la página use HTTPS.";
            }
        });

        captureButton.addEventListener("click", async () => {
            if (!stream || !video.videoWidth || !video.videoHeight) {
                status.textContent = "Esperá a que la cámara esté lista.";
                return;
            }
            const terminarGuardado = window.rescatevialGuardando.iniciar(captureButton);
            startButton.disabled = true;
            status.textContent = "Procesando y guardando la foto…";
            const canvas = document.createElement("canvas");
            canvas.width = video.videoWidth;
            canvas.height = video.videoHeight;
            canvas.getContext("2d").drawImage(video, 0, 0, canvas.width, canvas.height);
            detenerCamara();

            canvas.toBlob(async (foto) => {
                if (!foto) {
                    terminarGuardado();
                    captureButton.disabled = true;
                    status.textContent = "No se pudo procesar la foto. Volvé a activar la cámara.";
                    startButton.disabled = false;
                    return;
                }
                const formulario = new FormData(form);
                formulario.set("archivo", foto, "evidencia.jpg");
                try {
                    const response = await fetch(form.action, {
                        method: "POST",
                        body: formulario,
                        credentials: "same-origin",
                        redirect: "follow"
                    });
                    if (!response.ok) throw new Error("La aplicación no pudo guardar la foto.");
                    window.location.assign(response.url);
                } catch (error) {
                    terminarGuardado();
                    captureButton.disabled = true;
                    status.textContent = error.message || "No se pudo guardar la foto. Intentá de nuevo.";
                    startButton.disabled = false;
                }
            }, "image/jpeg", 0.9);
        });

        window.addEventListener("pagehide", detenerCamara, { once: true });
    });
});
