/* Finalizar inspección: muestra el taller (C y D) y el aviso de grúa (D) según el resultado elegido. */
document.addEventListener("DOMContentLoaded", () => {
    const formulario = document.querySelector(".inspeccion-finalizar");
    if (!formulario) return;
    const bloques = [...formulario.querySelectorAll("[data-para]")];

    const actualizar = () => {
        const resultado = formulario.querySelector('input[name="resultado"]:checked')?.value;
        bloques.forEach(bloque => {
            const visible = !!resultado && bloque.dataset.para.split(" ").includes(resultado);
            bloque.hidden = !visible;
            bloque.querySelectorAll("select").forEach(campo => {
                campo.required = visible;
                if (!visible) campo.value = "";
            });
        });
    };

    formulario.addEventListener("change", evento => {
        if (evento.target.name === "resultado") actualizar();
    });
    actualizar();
});
