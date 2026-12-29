<#
.SYNOPSIS
Instala, actualiza y desinstala CodeBench en una carpeta vacía, sin ventanas, y comprueba qué queda en cada paso.

.DESCRIPTION
No crea accesos directos. Al terminar no deja nada instalado. Si CodeBench ya está instalado en el equipo, no hace nada.

.PARAMETER Setup
El instalador. Por defecto, el de target\release\bundle\nsis.
#>
param([string]$Setup = '')

$ErrorActionPreference = 'Stop'
$app = Split-Path -Parent $PSScriptRoot
$exe = Join-Path $app 'target\release\CodeBench.exe'
$version = (Get-Content (Join-Path $app 'src-tauri\tauri.conf.json') -Raw | ConvertFrom-Json).version
if (-not $Setup) { $Setup = Join-Path $app "target\release\bundle\nsis\CodeBench_${version}_x64-setup.exe" }
$Setup = (Resolve-Path $Setup).Path
$entry = 'HKCU:\Software\Microsoft\Windows\CurrentVersion\Uninstall\CodeBench'
if (Test-Path $entry) { throw 'CodeBench ya está instalado en este equipo: desinstálalo antes de probar.' }
$folder = Join-Path $app "target\installer-test\$(Get-Date -Format 'yyyyMMdd-HHmmss')\Code Bench"
$session = Join-Path $folder 'workspace\sessions\prueba.json'

$script:failed = 0
function Check([string]$Name, [bool]$Ok) {
    if ($Ok) { Write-Host "OK    $Name" } else { Write-Host "FALLA $Name"; $script:failed++ }
}
function Install {
    # /D va el último y sin comillas, aunque la ruta tenga espacios.
    $code = (Start-Process $Setup "/S /NS /D=$folder" -Wait -PassThru).ExitCode
    if ($code) { throw "El instalador terminó con el código $code." }
}
function Uninstall([string]$Options) {
    $program = Join-Path $folder 'uninstall.exe'
    Start-Process $program "/S $Options" -Wait
    # El desinstalador sigue desde una copia temporal.
    $wait = [Diagnostics.Stopwatch]::StartNew()
    while ((Test-Path $program) -and $wait.ElapsedMilliseconds -lt 15000) { Start-Sleep -Milliseconds 200 }
    Start-Sleep -Milliseconds 500
}

Install
$installed = Join-Path $folder 'CodeBench.exe'
Check 'instala el mismo .exe que pasó la aceptación' ((Get-FileHash $installed).Hash -eq (Get-FileHash $exe).Hash)
Check 'instala las licencias' ((Test-Path "$folder\LICENSE") -and (Test-Path "$folder\licencias\dependencias.txt"))
Check "aparece en Aplicaciones como $version" ((Get-ItemProperty $entry).DisplayVersion -eq $version)

New-Item -ItemType Directory -Force (Split-Path -Parent $session), "$folder\logs" | Out-Null
Set-Content $session 'datos'
Install
Check 'actualizar conserva los datos' (Test-Path $session)

Uninstall ''
Check 'desinstalar quita la aplicación' (-not (Test-Path $installed) -and -not (Test-Path "$folder\licencias") -and -not (Test-Path $entry))
Check 'desinstalar conserva los datos' (Test-Path $session)

Install
Uninstall '/DELETEAPPDATA'
Check 'con la casilla de eliminar los datos no queda nada' (-not (Test-Path $folder))
if ($script:failed) { Write-Host "$($script:failed) comprobaciones con fallos en $folder"; exit 1 }
