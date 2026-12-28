<#
.SYNOPSIS
Mide tamaño, tiempo hasta ventana y memoria del portable Java y del .exe de Rust.

.DESCRIPTION
Cada ejecución se lanza en un escritorio de Windows aparte (no se ve, no quita el foco y no recibe el teclado ni el
ratón) y dentro de un Job Object: así se cuentan todos sus procesos (el lanzador Java arranca otro y termina;
WebView2 abre varios) y al acabar se cierran solo esos.

Se miden dos situaciones, con la mediana de -Runs ejecuciones:
  primer arranque : sin nada preparado (el portable Java extrae su runtime; WebView2 crea su perfil).
  siguientes      : con todo ya preparado. La memoria sale de estas, en reposo tras -SettleSeconds segundos.

La ventana que se abre en Java es el lanzador. Se mide además su memoria con la ventana de Leet abierta, que es la
situación real de uso: en el runtime extraído por la propia medición, OpenLeet.java pulsa la tarjeta Leet.

No toca datos del usuario: el portable Java se copia a la carpeta de salida (sus datos quedan allí), el perfil de
el .exe de Rust se copia también, así su perfil de WebView2 queda en la salida y los runtimes Java ya extraídos en
%LOCALAPPDATA%\CodeBench\runtime se apartan mientras se mide y se devuelven al terminar (el lanzador borra las
versiones antiguas al extraer una nueva).

.PARAMETER Java
El portable Java (export\java\CodeBench.exe o una copia). Si se omite, solo se mide Rust.

.PARAMETER Rust
El .exe de Rust. Por defecto app\target\release\CodeBench.exe.

.PARAMETER BrowserArgs
Opciones de Chromium para probar su efecto en la memoria de Rust (por ejemplo --disable-gpu).
#>
param(
    [string]$Java = '',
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
if ($Java) { $Java = (Resolve-Path $Java).Path }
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

function Invoke-Run([string]$Exe, [bool]$FromChild, [bool]$Memory, [bool]$OpenLeet = $false) {
    $launch = New-Object Launch $Exe
    try {
        $windowMs = $launch.WaitForWindow($FromChild, 300, 120000)
        $result = [ordered]@{ WindowMs = $windowMs }
        if ($OpenLeet) {
            [void]$launch.WaitForWindow($FromChild, 800, 60000)
        }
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

# Una sesión sin cerrar: al elegir Leet en el lanzador Java se abre su ventana sin pasar por la lista de sesiones.
function New-JavaSession([string]$Workspace) {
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

function Add-OpenLeet([string]$Runtime) {
    $classes = Join-Path $OutDir 'open-leet'
    & javac --release 11 -encoding UTF-8 -cp (Join-Path $Runtime 'app\codebench.jar') -d $classes (Join-Path $PSScriptRoot 'OpenLeet.java')
    if ($LASTEXITCODE -ne 0) { throw 'No se pudo compilar OpenLeet.java' }
    $cfg = Join-Path $Runtime 'app\CodeBench.cfg'
    $text = Get-Content -LiteralPath $cfg -Raw
    $changed = $text.Replace('app.mainclass=codebench.Main', "app.mainclass=OpenLeet`r`napp.classpath=$classes")
    if ($changed -eq $text) { throw 'CodeBench.cfg no tiene la forma esperada.' }
    [IO.File]::WriteAllText($cfg, $changed, [Text.UTF8Encoding]::new($false))
}

New-Item -ItemType Directory -Force $OutDir | Out-Null
$OutDir = (Resolve-Path $OutDir).Path
$javaDir = Join-Path $OutDir 'java'
# El .exe de Rust se mide copiado: sus datos y el perfil de WebView2 quedan junto a la copia.
$rustDir = Join-Path $OutDir 'rust'
$profileDir = Join-Path $rustDir 'workspace\webview'
New-Item -ItemType Directory -Force $rustDir | Out-Null
$rustCopy = Join-Path $rustDir 'CodeBench.exe'
Copy-Item -LiteralPath $Rust -Destination $rustCopy -Force
if (Test-Path (Join-Path $rustDir 'workspace')) { Remove-Folder (Join-Path $rustDir 'workspace') }
New-Item -ItemType Directory -Force $javaDir | Out-Null
$javaCopy = Join-Path $javaDir 'CodeBench.exe'
if ($Java -and $Java -ne $javaCopy) { Copy-Item -LiteralPath $Java -Destination $javaCopy -Force }
$javaWorkspace = Join-Path $javaDir 'workspace'
if (Test-Path $javaWorkspace) { Remove-Folder $javaWorkspace }

$os = Get-CimInstance Win32_OperatingSystem
$freeAtStartMB = [math]::Round($os.FreePhysicalMemory / 1KB)

# --- Java: apartar los runtimes ya extraídos ---
$runtimeRoot = Join-Path ([Environment]::GetFolderPath('LocalApplicationData')) 'CodeBench\runtime'
$aside = Join-Path (Split-Path $runtimeRoot) ('runtime-apartado-' + [guid]::NewGuid().ToString('N'))
$moved = @()
$ownRuntime = $null
$javaFirst = @()
$javaNext = @()
$javaLeet = @()
$extractedMB = 0
if ($Java) {
    try {
        if (Test-Path $runtimeRoot) {
            New-Item -ItemType Directory $aside | Out-Null
            foreach ($dir in Get-ChildItem -LiteralPath $runtimeRoot -Directory) {
                Move-Item -LiteralPath $dir.FullName -Destination $aside
                $moved += $dir.Name
            }
        }
        for ($i = 1; $i -le $Runs; $i++) {
            if ($ownRuntime) { Remove-Folder (Join-Path $runtimeRoot $ownRuntime) }
            $run = Invoke-Run $javaCopy $true $false
            if (-not $ownRuntime) {
                $new = @(Get-ChildItem -LiteralPath $runtimeRoot -Directory)
                if ($new.Count -ne 1) { throw "Se esperaba un runtime extraído y hay $($new.Count)." }
                $ownRuntime = $new[0].Name
            }
            $javaFirst += $run
            Write-Host ('Java, primer arranque {0}/{1}: ventana en {2:N0} ms' -f $i, $Runs, $run.WindowMs)
        }
        $extractedMB = (Get-FolderBytes (Join-Path $runtimeRoot $ownRuntime)) / 1MB
        for ($i = 1; $i -le $Runs; $i++) {
            $run = Invoke-Run $javaCopy $true $true
            $javaNext += $run
            Write-Host ('Java, siguiente {0}/{1}: ventana en {2:N0} ms, privada {3:N0} MB, {4} procesos' -f `
                $i, $Runs, $run.WindowMs, $run.Memory.PrivateWsMB, $run.Memory.Count)
        }
        New-JavaSession $javaWorkspace
        Add-OpenLeet (Join-Path $runtimeRoot $ownRuntime)
        for ($i = 1; $i -le $Runs; $i++) {
            $run = Invoke-Run $javaCopy $true $true $true
            $javaLeet += $run
            Write-Host ('Java con Leet abierto {0}/{1}: privada {2:N0} MB {3}' -f $i, $Runs, $run.Memory.PrivateWsMB, $run.Windows)
        }
    } finally {
        if ($ownRuntime) { Remove-Folder (Join-Path $runtimeRoot $ownRuntime) }
        foreach ($name in $moved) {
            Move-Item -LiteralPath (Join-Path $aside $name) -Destination $runtimeRoot
        }
        if ((Test-Path $aside) -and -not (Get-ChildItem -LiteralPath $aside -Force)) { Remove-Item -LiteralPath $aside }
    }
}

# --- Rust ---
$rustFirst = @()
$rustNext = @()
$loads = @()
$firstLoads = @()
try {
    if ($BrowserArgs) { $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = $BrowserArgs }
    for ($i = 1; $i -le $Runs; $i++) {
        if (Test-Path $profileDir) { Remove-Folder $profileDir }
        $run = Invoke-Run $rustCopy $false $false
        $rustFirst += $run
        Write-Host ('Rust, primer arranque {0}/{1}: ventana en {2:N0} ms' -f $i, $Runs, $run.WindowMs)
    }
    for ($i = 1; $i -le $Runs; $i++) {
        $run = Invoke-Run $rustCopy $false $true
        $rustNext += $run
        Write-Host ('Rust, siguiente {0}/{1}: ventana en {2:N0} ms, privada {3:N0} MB, {4} procesos' -f `
            $i, $Runs, $run.WindowMs, $run.Memory.PrivateWsMB, $run.Memory.Count)
    }
    # La ventana aparece antes de que WebView2 pinte: la carga de la página se mide aparte, con depuración remota.
    $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=9333 $BrowserArgs"
    for ($i = 1; $i -le $Runs; $i++) {
        if (Test-Path $profileDir) { Remove-Folder $profileDir }
        $ms = Invoke-LoadRun $rustCopy
        $firstLoads += $ms
        Write-Host ('Rust, página cargada en el primer arranque {0}/{1}: {2:N0} ms' -f $i, $Runs, $ms)
    }
    for ($i = 1; $i -le $Runs; $i++) {
        $ms = Invoke-LoadRun $rustCopy
        $loads += $ms
        Write-Host ('Rust, página cargada {0}/{1}: {2:N0} ms' -f $i, $Runs, $ms)
    }
    New-JavaSession (Join-Path $rustDir 'workspace')
    $env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS = "--remote-debugging-port=9333 $BrowserArgs"
    $rustLeet = @()
    for ($i = 1; $i -le $Runs; $i++) {
        $launch = New-Object Launch $rustCopy
        try {
            & $node (Join-Path $PSScriptRoot 'open-leet.mjs') 9333
            if ($LASTEXITCODE -ne 0) { throw 'No se pudo abrir Leet en el .exe de Rust.' }
            Start-Sleep -Seconds $SettleSeconds
            $run = [pscustomobject]@{ Memory = Get-Memory $launch.Pids(); Windows = $launch.Describe() }
        } finally {
            $launch.Dispose()
        }
        $rustLeet += $run
        Write-Host ('Rust con Leet abierto {0}/{1}: privada {2:N0} MB {3}' -f $i, $Runs, $run.Memory.PrivateWsMB, $run.Windows)
    }
} finally {
    Remove-Item Env:WEBVIEW2_ADDITIONAL_BROWSER_ARGUMENTS -ErrorAction SilentlyContinue
}

$javaSummary = $null
if ($Java) {
    $javaSummary = Get-Summary $javaFirst $javaNext
    $javaSummary.exeBytes = (Get-Item -LiteralPath $Java).Length
    $javaSummary.extraidoMB = $extractedMB
    $leetMemory = @($javaLeet | ForEach-Object { $_.Memory })
    $javaSummary.leetPrivadaWsMB = Get-Median @($leetMemory | ForEach-Object { $_.PrivateWsMB })
    $javaSummary.leetComprometidaMB = Get-Median @($leetMemory | ForEach-Object { $_.PrivateMB })
    $javaSummary.leetConjuntoTrabajoMB = Get-Median @($leetMemory | ForEach-Object { $_.WorkingSetMB })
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
    java            = $javaSummary
    rust            = $rustSummary
    ejecuciones     = [ordered]@{
        javaPrimer = $javaFirst; javaSiguiente = $javaNext; javaLeet = $javaLeet
        rustPrimer = $rustFirst; rustSiguiente = $rustNext; rustPaginaCargadaMs = $loads; rustPaginaCargadaPrimerMs = $firstLoads
    }
}
$json = Join-Path $OutDir $(if ($Java) { 'resultados.json' } else { 'resultados-rust.json' })
$report | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath $json -Encoding UTF8

Write-Host ''
Write-Host 'Medianas (Java | Rust)'
foreach ($key in 'exeBytes', 'primerArranqueMs', 'siguienteMs', 'procesos', 'privadaWsMB', 'comprometidaMB', 'conjuntoTrabajoMB') {
    Write-Host ('{0,-20} {1,14:N0} | {2,14:N0}' -f $key, $(if ($Java) { $javaSummary[$key] }), $rustSummary[$key])
}
if ($Java) {
    Write-Host ('Java: runtime extraído {0:N0} MB' -f $javaSummary.extraidoMB)
    Write-Host ('Java con Leet abierto: privada {0:N0} MB, comprometida {1:N0} MB' -f $javaSummary.leetPrivadaWsMB, $javaSummary.leetComprometidaMB)
}
Write-Host ('Rust: página cargada en {0:N0} ms ({1:N0} ms en el primer arranque)' -f `
    $rustSummary.paginaCargadaMs, $rustSummary.paginaCargadaPrimerArranqueMs)
Write-Host "Detalle: $json"
Write-Host ('Rust con Leet abierto: privada {0:N0} MB, comprometida {1:N0} MB' -f $rustSummary.leetPrivadaWsMB, $rustSummary.leetComprometidaMB)
