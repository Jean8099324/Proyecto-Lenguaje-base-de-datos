# Instrucciones del proyecto

## Trabajo en localhost e instancia 1

Desde el 7 de diciembre de 2026, el usuario solicita aplicar los cambios pedidos
tanto en este proyecto local como en la instancia 1, `159.54.145.117`
(SSH: `cserv-mobile-oci`). El proyecto remoto está en
`/home/ubuntu/Documents/Codex/2026-12-03-ahorita-en-la-instancia-1-tengo/rescatevial-dev`.
Conservar los archivos privados de cada entorno: `.env`, `application.properties`,
archivos de credenciales y `.rescatevial-runtime/*.env`, incluida la clave de Gemini.
No copiarlos entre entornos, mostrarlos ni incluirlos en Git. Respaldar antes de
reemplazar archivos remotos y verificar compilación y respuesta de la aplicación.
Esta instrucción no implica hacer commit/push ni cambiar la instancia 2.

## Recarga automática al iniciar sesión

El usuario solicita que, al comenzar cada sesión de trabajo en este proyecto,
se compruebe y se inicie BrowserSync automáticamente, sin pedir confirmación.
Informar brevemente cuando esté disponible en http://localhost:3000.

- La aplicación Spring Boot debe estar disponible en localhost:8080.
- Comprobar primero si algo escucha en el puerto 3000 (por ejemplo con
  `Get-NetTCPConnection -LocalPort 3000 -State Listen`). Si escucha, reutilizarlo
  sin iniciar otro proceso. No usar /login para decidirlo: si Spring Boot no
  responde, el proxy devuelve error aunque BrowserSync esté funcionando.
- Orden de inicio (el mismo que usan `.vscode/iniciar-browsersync.ps1` y
  `BrowserSyncLauncher`):
  1. Si existe `%USERPROFILE%\.rescate-vial\desarrollo-local\Iniciar.ps1`, ejecutar
     solo ese script. Inicia el entorno local (compilación, DevTools e indicador
     «En vivo») y su propio BrowserSync en el puerto 3000. No lanzar `npx` además,
     porque ocuparía el puerto 3000 sin el indicador.

     ```powershell
     powershell.exe -NoProfile -ExecutionPolicy Bypass -File "$env:USERPROFILE\.rescate-vial\desarrollo-local\Iniciar.ps1"
     ```
  2. Solo si ese script no existe, ejecutar desde la raíz del proyecto, en segundo
     plano y con ventana oculta:

     ```powershell
     npx.cmd --yes browser-sync@3.0.4 start --proxy "localhost:8080" --port 3000 --no-open --no-notify --no-ui --reload-delay 300 --files "target/classes/static/**/*.css" "target/classes/static/**/*.js" "target/classes/templates/**/*.html"
     ```
- Para verificarlo: con el entorno local, `http://localhost:3000/_rv-preview/status`
  devuelve `phase: ready`. Con `npx`, `/login` (cabecera `Accept: text/html`)
  contiene `__bs_script__`.

- Iniciarlo siempre, aunque la aplicación no responda en 8080: funcionará en
  cuanto Spring Boot arranque. En ese caso informar que falta iniciar Spring Boot.
- Al lanzar Spring Boot desde VS Code, `.vscode/tasks.json` (preLaunchTask)
  también lo inicia si no está corriendo.
- El IDE debe copiar los recursos modificados a `target/classes`, que es la
  carpeta vigilada por BrowserSync.

Esta instrucción fue solicitada explícitamente por el usuario el 1 de diciembre de 2026.
