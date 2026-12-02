# Instrucciones del proyecto

## Recarga automática al iniciar sesión

El usuario solicita que, al comenzar cada sesión de trabajo en este proyecto,
se compruebe y se inicie BrowserSync automáticamente, sin pedir confirmación.
Informar brevemente cuando esté disponible en http://localhost:3000.

- La aplicación Spring Boot debe estar disponible en localhost:8080.
- Si BrowserSync ya funciona en el puerto 3000, reutilizarlo sin iniciar otro proceso.
- Verificar http://localhost:3000/login con la cabecera `Accept: text/html` y
  comprobar que el HTML contiene `__bs_script__` o `browser-sync-client`.
- Si hace falta iniciarlo, ejecutar desde la raíz del proyecto en segundo plano
  (en Windows, con ventana oculta):

```powershell
npx.cmd --yes browser-sync@3.0.4 start --proxy "localhost:8080" --port 3000 --no-open --no-notify --no-ui --reload-delay 300 --files "target/classes/static/**/*.css" "target/classes/static/**/*.js" "target/classes/templates/**/*.html"
```

- Si la aplicación no responde en 8080, informar que falta iniciar Spring Boot;
  no afirmar que la recarga está lista.
- El IDE debe copiar los recursos modificados a `target/classes`, que es la
  carpeta vigilada por BrowserSync.

Esta instrucción fue solicitada explícitamente por el usuario el 1 de diciembre de 2026.
