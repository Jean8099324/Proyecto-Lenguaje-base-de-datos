param([switch]$IDE)
$ErrorActionPreference = 'Stop'
$running = Get-NetTCPConnection -LocalPort 3083 -State Listen -ErrorAction SilentlyContinue
if (-not $running) {
    $arguments = @('-u', ('"' + (Join-Path $PSScriptRoot 'entorno.py') + '"'))
    if ($IDE) { $arguments += '--ide' }
    Start-Process -FilePath (Get-Command python.exe).Source -ArgumentList $arguments -WindowStyle Hidden -WorkingDirectory 'C:\GitHub\Proyecto-Lenguaje-base-de-datos' -RedirectStandardOutput (Join-Path $PSScriptRoot 'entorno.log') -RedirectStandardError (Join-Path $PSScriptRoot 'entorno-error.log')
}
Write-Host 'Entorno local: http://localhost:3000'
