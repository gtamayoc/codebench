<#
.SYNOPSIS
Recorre la aceptación sobre CodeBench.exe copiado solo a una carpeta vacía, en un escritorio de Windows aparte.

.DESCRIPTION
La página se maneja por el puerto de depuración de WebView2 (e2e.mjs): no usa el ratón ni el teclado del usuario.
Los datos se crean en la carpeta de salida. -Workspace añade una etapa sobre una copia de un workspace hecho por la
app Java (el original no se toca) y comprueba que Java vuelve a leerlo.

.PARAMETER Workspace
Carpeta workspace de la app Java.
#>
param(
    [string]$Rust = '',
    [string]$Workspace = '',
    [string]$OutDir = ''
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
    $launch = New-Object Launch (Join-Path $Folder (Split-Path -Leaf $Rust)), $From
    try {
        & node (Join-Path $PSScriptRoot 'e2e.mjs') 9334 $Stage $Folder
        if ($LASTEXITCODE -ne 0) { $script:failed++ }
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
    # Ruta relativa, como las que guarda Java, y arranque desde otra carpeta.
    Invoke-Stage 'onli' $onli $run

    if ($Workspace) {
        $compat = New-AppFolder 'compat'
        Copy-Item -LiteralPath $Workspace -Destination (Join-Path $compat 'workspace') -Recurse
        Invoke-Stage 'compat' $compat
        $classes = Join-Path $run 'java-check'
        $sources = @(Get-ChildItem (Join-Path $root 'src') -Recurse -Filter *.java).FullName
        & javac --release 11 -nowarn -encoding UTF-8 -cp "$root\lib\*" -d $classes $sources (Join-Path $PSScriptRoot 'ReadWorkspace.java')
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar ReadWorkspace.java' }
        & java "-Dcodebench.app=$compat" -cp "$classes;$root\lib\*" ReadWorkspace (Join-Path $compat 'workspace')
        if ($LASTEXITCODE -ne 0) { Write-Host 'FALLA Java no lee los datos reescritos'; $failed++ }
        else { Write-Host 'OK    Java vuelve a leer los datos' }
    }

    Write-Host '--- sin WebView2'
    $env:WEBVIEW2_BROWSER_EXECUTABLE_FOLDER = New-Item -ItemType Directory -Force (Join-Path $run 'sin-runtime')
    $folder = New-AppFolder 'sin-webview2'
    $launch = New-Object Launch (Join-Path $folder (Split-Path -Leaf $Rust))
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
