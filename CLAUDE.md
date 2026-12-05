# Trabajo local en Windows

Leer y seguir `AGENTS.md` al iniciar la sesión.

El supervisor local de `%USERPROFILE%/.rescate-vial/desarrollo-local/entorno.py`
escucha en el puerto 3083 y compila automáticamente los cambios de `src/main`
y `pom.xml`. Antes de lanzar otra compilación, comprobar si está activo y revisar
`compilacion.log` y `browser-sync/estado.json` en esa misma carpeta. Esperar el
resultado y verificar que corresponde al cambio actual; no asumir éxito por
el mero hecho de que el supervisor esté activo. Ejecutar las pruebas necesarias
por separado: la compilación automática usa `-DskipTests`.

Usar comandos simples y argumentos separados. Para scripts PowerShell, preferir
`powershell.exe -NoProfile -File <ruta>` sin shells anidados ni
`-ExecutionPolicy Bypass`. No generar comandos codificados ni concatenar
operaciones de archivos a través de varios shells.

Si Avast bloquea una ejecución, registrar el comando y solicitar los detalles
de la detección antes de reintentarlo por otra vía. No desactivar Avast ni
agregar exclusiones generales para `cmd.exe`, PowerShell, Java o el proyecto.
La alerta por sí sola no confirma un falso positivo.
