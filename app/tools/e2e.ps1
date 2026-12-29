<#
.SYNOPSIS
Recorre la aceptación sobre CodeBench.exe copiado solo a una carpeta vacía, en un escritorio de Windows aparte.

.DESCRIPTION
La página se maneja por el puerto de depuración de WebView2 (e2e.mjs): no usa el ratón ni el teclado del usuario.
Los datos se crean en la carpeta de salida. -Workspace añade una etapa sobre una copia de un workspace real (el
original no se toca): comprueba que se abre y que se conserva todo lo que tenía.

.PARAMETER Workspace
Carpeta workspace con datos anteriores.

.PARAMETER SameDesktop
Abre la aplicación en el escritorio actual, a la vista. Es para GitHub: allí todo corre como administrador, y con esos
permisos WebView2 no funciona en un escritorio aparte (0x80070578, «Invalid window handle»; WebView2Feedback 2005).
#>
param(
    [string]$Rust = '',
    [string]$Workspace = '',
    [string]$OutDir = '',
    [switch]$SameDesktop
)

$ErrorActionPreference = 'Stop'
$app = Split-Path -Parent $PSScriptRoot
$root = Split-Path -Parent $app
if (-not $Rust) { $Rust = Join-Path $app 'target\release\CodeBench.exe' }
if (-not $OutDir) { $OutDir = Join-Path $app 'target\e2e' }
$Rust = (Resolve-Path $Rust).Path
if (Get-Process CodeBench -ErrorAction SilentlyContinue) { throw 'Cierra CodeBench antes de probar.' }
Add-Type -Path (Join-Path $PSScriptRoot 'Launch.cs')
$utf8 = [Text.UTF8Encoding]::new($false)

# Carpeta nueva en cada ejecución: no se borra nada anterior.
$run = Join-Path $OutDir (Get-Date -Format 'yyyyMMdd-HHmmss')
function New-AppFolder([string]$Name) {
    $folder = Join-Path $run $Name
    New-Item -ItemType Directory -Force $folder | Out-Null
    Copy-Item -LiteralPath $Rust -Destination $folder
    return $folder
}

$failed = 0
function Invoke-Stage([string]$Stage, [string]$Folder, [string]$From = $Folder) {
    Write-Host "--- $Stage"
    $launch = New-Object Launch (Join-Path $Folder (Split-Path -Leaf $Rust)), $From, (-not $SameDesktop)
    try {
        & node (Join-Path $PSScriptRoot 'e2e.mjs') 9334 $Stage $Folder
        if ($LASTEXITCODE -ne 0) {
            $script:failed++
            Write-Host "FALLA la etapa $Stage. Ventanas: $($launch.Describe())"
            Get-Content (Join-Path $Folder 'logs\codebench.log') -Tail 5 -Encoding UTF8 -ErrorAction SilentlyContinue |
                ForEach-Object { Write-Host "Registro: $_" }
        }
        $wait = [Diagnostics.Stopwatch]::StartNew()
        while ($launch.Pids().Length -gt 0 -and $wait.ElapsedMilliseconds -lt 15000) { Start-Sleep -Milliseconds 100 }
        if ($launch.Pids().Length -gt 0) { Write-Host 'FALLA la aplicación no se cerró'; $script:failed++ }
        else { Write-Host 'OK    la aplicación se cierra sin dejar procesos' }
    } finally {
        $launch.Dispose()
    }
}

# Sin Kotlin instalado se arma un KOTLIN_HOME con los JAR de lib\, como en las pruebas de Rust.
$ownKotlin = -not $env:KOTLIN_HOME -and -not (Get-Command kotlinc -ErrorAction SilentlyContinue)
if ($ownKotlin) {
    if (-not (Test-Path (Join-Path $root 'lib\*.jar'))) { throw 'Faltan los JAR de lib\: ejecuta tools\restore-lib.ps1' }
    $jars = New-Item -ItemType Directory -Force (Join-Path $run 'kotlin-home\lib')
    Get-ChildItem (Join-Path $root 'lib') -Filter *.jar |
        ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination (Join-Path $jars ($_.Name -replace '-\d[\d.]*\.jar$', '.jar')) }
    $env:KOTLIN_HOME = Split-Path -Parent $jars.FullName
}

$runtime = 'Microsoft\EdgeUpdate\Clients\{F3017226-FE2A-4295-8BDF-00C3A9A7E4C5}'
$version = "HKLM:\SOFTWARE\WOW6432Node\$runtime", "HKCU:\Software\$runtime" |
    ForEach-Object { (Get-ItemProperty $_ -ErrorAction SilentlyContinue).pv } | Select-Object -First 1
Write-Host "WebView2: $version"
$env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = '--remote-debugging-port=9334'
try {
    $leet = New-AppFolder 'leet'
    Invoke-Stage 'leet' $leet
    Invoke-Stage 'reopen' $leet

    $onli = New-AppFolder 'onli'
    $project = Join-Path $onli 'proyecto'
    New-Item -ItemType Directory -Force $project, (Join-Path $onli 'workspace') | Out-Null
    [IO.File]::WriteAllText((Join-Path $project 'Main.java'), "public class Main {`n    public static void main(String[] args) {`n        System.out.println(`"salida-java-`" + 6 * 7);`n    }`n}`n", $utf8)
    [IO.File]::WriteAllText((Join-Path $project 'script.py'), "print(`"salida-python-%d`" % (6 * 7))`n", $utf8)
    $state = [ordered]@{ lastMode = 'onlicode'; explorerVisible = $true; consoleVisible = $true; notesVisible = $false
        recentProjects = @([ordered]@{ name = 'proyecto'; path = 'proyecto' }) }
    [IO.File]::WriteAllText((Join-Path $onli 'workspace\onlicode-state.json'), (ConvertTo-Json $state -Depth 4), $utf8)
    # Ruta relativa, como las de datos antiguos, y arranque desde otra carpeta.
    Invoke-Stage 'onli' $onli $run

    if ($Workspace) {
        $compat = New-AppFolder 'compat'
        Copy-Item -LiteralPath $Workspace -Destination (Join-Path $compat 'workspace') -Recurse
        Invoke-Stage 'compat' $compat
    }

    Write-Host '--- sin WebView2'
    $env:WEBVIEW2_BROWSER_EXECUTABLE_FOLDER = New-Item -ItemType Directory -Force (Join-Path $run 'sin-runtime')
    $folder = New-AppFolder 'sin-webview2'
    $launch = New-Object Launch (Join-Path $folder (Split-Path -Leaf $Rust)), $folder, (-not $SameDesktop)
    try {
        $wait = [Diagnostics.Stopwatch]::StartNew()
        do { Start-Sleep -Milliseconds 200; $windows = $launch.Describe() } while (-not $windows -and $wait.ElapsedMilliseconds -lt 10000)
        Write-Host "Ventanas: $windows"
        if ($windows -match "'CodeBench'") { Write-Host 'OK    avisa de que falta WebView2' }
        else { Write-Host 'FALLA no apareció el aviso'; $failed++ }
    } finally {
        $launch.Dispose()
    }
} finally {
    Remove-Item Env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS, Env:WEBVIEW2_BROWSER_EXECUTABLE_FOLDER -ErrorAction SilentlyContinue
    if ($ownKotlin) { Remove-Item Env:KOTLIN_HOME -ErrorAction SilentlyContinue }
}
Write-Host "Salida: $run"
if ($failed) { Write-Host "$failed etapas con fallos."; exit 1 }
