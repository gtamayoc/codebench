<#
.SYNOPSIS
Mide tamaño, tiempo hasta ventana y memoria de CodeBench.exe.

.DESCRIPTION
Cada ejecución se lanza en un escritorio de Windows aparte (no se ve, no quita el foco y no recibe el teclado ni el
ratón) y dentro de un Job Object: así se cuentan todos sus procesos (WebView2 abre varios) y al acabar se cierran
solo esos.

Se miden dos situaciones, con la mediana de -Runs ejecuciones:
  primer arranque : sin nada preparado: WebView2 crea su perfil.
  siguientes      : con todo ya preparado. La memoria sale de estas, en reposo tras -SettleSeconds segundos.

La ventana que se abre es la de inicio. Se mide además la memoria con Leet abierto, que es la situación real de uso.

No toca datos del usuario: el .exe se copia a la carpeta de salida, y sus datos y su perfil de WebView2 quedan allí.

.PARAMETER Rust
El .exe que se mide. Por defecto app\target\release\CodeBench.exe.

.PARAMETER BrowserArgs
Opciones de Chromium para probar su efecto en la memoria (por ejemplo --disable-gpu).
#>
param(
    [string]$Rust = '',
    [string]$BrowserArgs = '',
    [int]$Runs = 5,
    [int]$SettleSeconds = 10,
    [string]$OutDir = ''
)

$ErrorActionPreference = 'Stop'
$app = Split-Path -Parent $PSScriptRoot
if (-not $Rust) { $Rust = Join-Path $app 'target\release\CodeBench.exe' }
if (-not $OutDir) { $OutDir = Join-Path $app 'target\measure' }
$Rust = (Resolve-Path $Rust).Path
$node = (Get-Command node).Source
if (Get-Process CodeBench -ErrorAction SilentlyContinue) { throw 'Cierra CodeBench antes de medir.' }

Add-Type -Path (Join-Path $PSScriptRoot 'Launch.cs')

function Get-Median([double[]]$Values) {
    $sorted = @($Values | Sort-Object)
    $n = $sorted.Count
    if ($n % 2) { return $sorted[($n - 1) / 2] }
    return ($sorted[$n / 2 - 1] + $sorted[$n / 2]) / 2
}

function Get-FolderBytes([string]$Path) {
    return (Get-ChildItem -LiteralPath $Path -Recurse -File -Force | Measure-Object Length -Sum).Sum
}

function Remove-Folder([string]$Path) {
    # Windows puede tardar en soltar los archivos de un proceso recién terminado.
    for ($i = 0; $i -lt 20 -and (Test-Path -LiteralPath $Path); $i++) {
        try { Remove-Item -LiteralPath $Path -Recurse -Force } catch { Start-Sleep -Milliseconds 500 }
    }
    if (Test-Path -LiteralPath $Path) { throw "No se pudo borrar $Path" }
}

function Get-Memory([int[]]$ProcessIds) {
    $rows = Get-CimInstance Win32_PerfRawData_PerfProc_Process | Where-Object { $ProcessIds -contains [int]$_.IDProcess }
    $types = @{}
    foreach ($p in Get-CimInstance Win32_Process | Where-Object { $ProcessIds -contains [int]$_.ProcessId }) {
        # WebView2 marca el papel de cada proceso en su línea de órdenes; sin marca, es el proceso principal.
        $type = if ($p.CommandLine -match '--utility-sub-type=(\S+)') { $Matches[1] }
                elseif ($p.CommandLine -match '--type=(\S+)') { $Matches[1] }
                else { 'principal' }
        $types[[int]$p.ProcessId] = $type
    }
    $processes = @($rows | ForEach-Object {
        [pscustomobject]@{
            Type         = $types[[int]$_.IDProcess]
            Name         = ($_.Name -replace '#\d+$', '')
            Id           = [int]$_.IDProcess
            PrivateWsMB  = $_.WorkingSetPrivate / 1MB
            PrivateMB    = $_.PrivateBytes / 1MB
            WorkingSetMB = $_.WorkingSet / 1MB
        }
    })
    return [pscustomobject]@{
        Processes    = $processes
        Count        = $processes.Count
        PrivateWsMB  = ($processes | Measure-Object PrivateWsMB -Sum).Sum
        PrivateMB    = ($processes | Measure-Object PrivateMB -Sum).Sum
        WorkingSetMB = ($processes | Measure-Object WorkingSetMB -Sum).Sum
    }
}

function Invoke-Run([string]$Exe, [bool]$Memory) {
    $launch = New-Object Launch $Exe
    try {
        $windowMs = $launch.WaitForWindow(300, 120000)
        $result = [ordered]@{ WindowMs = $windowMs }
        if ($Memory) {
            Start-Sleep -Seconds $SettleSeconds
            $pids = $launch.Pids()
            # Si algún proceso de WebView2 quedara fuera del job, la memoria saldría por debajo de la real.
            $outside = @(Get-CimInstance Win32_Process -Filter "Name='msedgewebview2.exe'" |
                Where-Object { $_.CommandLine -like "*$profileDir*" -and $pids -notcontains [int]$_.ProcessId })
            if ($outside.Count) { throw "Hay $($outside.Count) procesos de WebView2 fuera del job." }
            $result.Memory = Get-Memory $pids
            $result.Windows = $launch.Describe()
        }
        return [pscustomobject]$result
    } finally {
        $launch.Dispose()
    }
}

function Invoke-LoadRun([string]$Exe) {
    $launch = New-Object Launch $Exe
    try {
        $loaded = & $node (Join-Path $PSScriptRoot 'load-time.mjs') 9333
        if ($LASTEXITCODE -ne 0) { throw 'No se pudo leer el tiempo de carga de la página.' }
        return [double]$loaded - $launch.StartedEpochMs
    } finally {
        $launch.Dispose()
    }
}

function Get-Summary($First, $Next) {
    $memory = @($Next | ForEach-Object { $_.Memory })
    return [ordered]@{
        primerArranqueMs  = Get-Median @($First | ForEach-Object { $_.WindowMs })
        siguienteMs       = Get-Median @($Next | ForEach-Object { $_.WindowMs })
        procesos          = Get-Median @($memory | ForEach-Object { $_.Count })
        privadaWsMB       = Get-Median @($memory | ForEach-Object { $_.PrivateWsMB })
        comprometidaMB    = Get-Median @($memory | ForEach-Object { $_.PrivateMB })
        conjuntoTrabajoMB = Get-Median @($memory | ForEach-Object { $_.WorkingSetMB })
    }
}

# Una sesión sin cerrar: al elegir Leet se abre el editor sin pasar por la lista de sesiones.
function New-Session([string]$Workspace) {
    if (Test-Path $Workspace) { Remove-Folder $Workspace }
    $id = [guid]::NewGuid().ToString()
    $sessions = Join-Path $Workspace 'sessions'
    New-Item -ItemType Directory -Force $sessions | Out-Null
    $code = "class Solution {`n    public static void main(String[] args) {`n        System.out.println(42);`n    }`n}`n"
    $session = [ordered]@{ id = $id; name = 'medicion'; method = 'main'; code = $code
        createdAt = 1798000000000; updatedAt = 1798000000000; language = 'java'; cases = @(); versions = @() }
    $utf8 = [Text.UTF8Encoding]::new($false)
    [IO.File]::WriteAllText((Join-Path $sessions "$id.json"), (ConvertTo-Json $session -Depth 4), $utf8)
    [IO.File]::WriteAllText((Join-Path $Workspace 'state.json'), (ConvertTo-Json @{ cleanExit = $false; lastSessionId = $id }), $utf8)
}

New-Item -ItemType Directory -Force $OutDir | Out-Null
$OutDir = (Resolve-Path $OutDir).Path
# El .exe se mide copiado: sus datos y el perfil de WebView2 quedan junto a la copia.
$rustDir = Join-Path $OutDir 'rust'
$profileDir = Join-Path $rustDir 'workspace\webview'
New-Item -ItemType Directory -Force $rustDir | Out-Null
$rustCopy = Join-Path $rustDir 'CodeBench.exe'
Copy-Item -LiteralPath $Rust -Destination $rustCopy -Force
if (Test-Path (Join-Path $rustDir 'workspace')) { Remove-Folder (Join-Path $rustDir 'workspace') }

$os = Get-CimInstance Win32_OperatingSystem
$freeAtStartMB = [math]::Round($os.FreePhysicalMemory / 1KB)

$rustFirst = @()
$rustNext = @()
$loads = @()
$firstLoads = @()
try {
    if ($BrowserArgs) { $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = $BrowserArgs }
    for ($i = 1; $i -le $Runs; $i++) {
        if (Test-Path $profileDir) { Remove-Folder $profileDir }
        $run = Invoke-Run $rustCopy $false
        $rustFirst += $run
        Write-Host ('Primer arranque {0}/{1}: ventana en {2:N0} ms' -f $i, $Runs, $run.WindowMs)
    }
    for ($i = 1; $i -le $Runs; $i++) {
        $run = Invoke-Run $rustCopy $true
        $rustNext += $run
        Write-Host ('Siguiente {0}/{1}: ventana en {2:N0} ms, privada {3:N0} MB, {4} procesos' -f `
            $i, $Runs, $run.WindowMs, $run.Memory.PrivateWsMB, $run.Memory.Count)
    }
    # La ventana aparece antes de que WebView2 pinte: la carga de la página se mide aparte, con depuración remota.
    $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=9333 $BrowserArgs"
    for ($i = 1; $i -le $Runs; $i++) {
        if (Test-Path $profileDir) { Remove-Folder $profileDir }
        $ms = Invoke-LoadRun $rustCopy
        $firstLoads += $ms
        Write-Host ('Página cargada en el primer arranque {0}/{1}: {2:N0} ms' -f $i, $Runs, $ms)
    }
    for ($i = 1; $i -le $Runs; $i++) {
        $ms = Invoke-LoadRun $rustCopy
        $loads += $ms
        Write-Host ('Página cargada {0}/{1}: {2:N0} ms' -f $i, $Runs, $ms)
    }
    New-Session (Join-Path $rustDir 'workspace')
    $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=9333 $BrowserArgs"
    $rustLeet = @()
    for ($i = 1; $i -le $Runs; $i++) {
        $launch = New-Object Launch $rustCopy
        try {
            & $node (Join-Path $PSScriptRoot 'open-leet.mjs') 9333
            if ($LASTEXITCODE -ne 0) { throw 'No se pudo abrir Leet.' }
            Start-Sleep -Seconds $SettleSeconds
            $run = [pscustomobject]@{ Memory = Get-Memory $launch.Pids(); Windows = $launch.Describe() }
        } finally {
            $launch.Dispose()
        }
        $rustLeet += $run
        Write-Host ('Con Leet abierto {0}/{1}: privada {2:N0} MB {3}' -f $i, $Runs, $run.Memory.PrivateWsMB, $run.Windows)
    }
} finally {
    Remove-Item Env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS -ErrorAction SilentlyContinue
}

$rustSummary = Get-Summary $rustFirst $rustNext
$rustSummary.exeBytes = (Get-Item -LiteralPath $Rust).Length
$rustSummary.paginaCargadaPrimerArranqueMs = Get-Median $firstLoads
$rustSummary.paginaCargadaMs = Get-Median $loads
$rustLeetMemory = @($rustLeet | ForEach-Object { $_.Memory })
$rustSummary.leetPrivadaWsMB = Get-Median @($rustLeetMemory | ForEach-Object { $_.PrivateWsMB })
$rustSummary.leetComprometidaMB = Get-Median @($rustLeetMemory | ForEach-Object { $_.PrivateMB })
$rustSummary.leetConjuntoTrabajoMB = Get-Median @($rustLeetMemory | ForEach-Object { $_.WorkingSetMB })

$report = [ordered]@{
    fecha           = (Get-Date -Format 's')
    equipo          = [ordered]@{
        sistema        = "$($os.Caption) $($os.Version)"
        procesador     = (Get-CimInstance Win32_Processor | Select-Object -First 1).Name
        memoriaMB      = [math]::Round($os.TotalVisibleMemorySize / 1KB)
        libreAlEmpezarMB = $freeAtStartMB
    }
    repeticiones    = $Runs
    opcionesWebView = $BrowserArgs
    reposoSegundos  = $SettleSeconds
    rust            = $rustSummary
    ejecuciones     = [ordered]@{
        rustPrimer = $rustFirst; rustSiguiente = $rustNext; rustPaginaCargadaMs = $loads; rustPaginaCargadaPrimerMs = $firstLoads
    }
}
$json = Join-Path $OutDir 'resultados-rust.json'
$report | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $json -Encoding UTF8

Write-Host ''
Write-Host 'Medianas'
foreach ($key in 'exeBytes', 'primerArranqueMs', 'siguienteMs', 'procesos', 'privadaWsMB', 'comprometidaMB', 'conjuntoTrabajoMB') {
    Write-Host ('{0,-20} {1,14:N0}' -f $key, $rustSummary[$key])
}
Write-Host ('Página cargada en {0:N0} ms ({1:N0} ms en el primer arranque)' -f `
    $rustSummary.paginaCargadaMs, $rustSummary.paginaCargadaPrimerArranqueMs)
Write-Host "Detalle: $json"
Write-Host ('Con Leet abierto: privada {0:N0} MB, comprometida {1:N0} MB' -f $rustSummary.leetPrivadaWsMB, $rustSummary.leetComprometidaMB)
