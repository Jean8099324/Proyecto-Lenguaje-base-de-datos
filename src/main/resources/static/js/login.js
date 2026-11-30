document.addEventListener("DOMContentLoaded", function () {
    // Elementos del formulario
    const passwordInput = document.getElementById("password");
    const togglePassword = document.getElementById("togglePassword");
    const loginForm = document.getElementById("loginForm");

    // ==========================================
    // MOSTRAR / OCULTAR CONTRASEÑA
    // ==========================================

    if (passwordInput && togglePassword) {
        togglePassword.addEventListener("click", function () {
            const isPassword = passwordInput.type === "password";

            passwordInput.type = isPassword ? "text" : "password";

            const icon = togglePassword.querySelector("i");

            if (icon) {
                icon.classList.toggle("bi-eye", !isPassword);
                icon.classList.toggle("bi-eye-slash", isPassword);
            }
        });
    }

    // Evita que un doble toque o Enter repetido envíe dos autenticaciones
    // concurrentes con el mismo identificador de sesión.
    if (loginForm) {
        loginForm.addEventListener("submit", function (event) {
            if (loginForm.dataset.submitting === "true") {
                event.preventDefault();
                return;
            }

            loginForm.dataset.submitting = "true";
            const submitButton = loginForm.querySelector('button[type="submit"]');
            if (submitButton) {
                submitButton.disabled = true;
                submitButton.setAttribute("aria-busy", "true");
                const label = submitButton.querySelector("span");
                if (label) label.textContent = "Ingresando...";
            }
        });
    }

    // El botón de GitHub muestra la misma rueda mientras redirige a GitHub
    // y evita que un segundo clic inicie otra autorización.
    const githubLogin = document.getElementById("githubLogin");
    if (githubLogin) {
        const githubLabel = githubLogin.querySelector("span:not(.login-spinner)");
        const githubText = githubLabel ? githubLabel.textContent : "";
        githubLogin.addEventListener("click", function (event) {
            if (githubLogin.getAttribute("aria-busy") === "true") {
                event.preventDefault();
                return;
            }
            githubLogin.setAttribute("aria-busy", "true");
            githubLogin.setAttribute("aria-disabled", "true");
            if (githubLabel) githubLabel.textContent = "Conectando con GitHub...";
        });
        // Al volver con el botón Atrás, el navegador puede restaurar la página
        // tal como quedó: se quita la rueda para que se pueda intentar de nuevo.
        window.addEventListener("pageshow", function (event) {
            if (!event.persisted) return;
            githubLogin.removeAttribute("aria-busy");
            githubLogin.removeAttribute("aria-disabled");
            if (githubLabel) githubLabel.textContent = githubText;
        });
    }

    // ==========================================
    // AUTENTICACIÓN
    // ==========================================

    // El formulario se envía directamente a Spring Security.
    // Spring Security verifica el usuario y la contraseña
    // utilizando los registros almacenados en Oracle.
    //
    // No se utiliza preventDefault().
    // No se redirige manualmente al Dashboard.
});
