New-Item -ItemType File -Force (Join-Path $PSScriptRoot 'detener.flag') | Out-Null
Write-Host 'Se solicitó detener los procesos iniciados por el entorno local.'
