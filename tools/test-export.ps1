# Pruebas automaticas de export\java\CodeBench.exe (ejecutar tras CodeBench.bat export java).
# Copia el .exe a una carpeta de prueba con espacios y n-tilde, lo abre como un usuario
# normal y comprueba: metadatos, paquete, extraccion y cache, directorio de datos junto
# al .exe, doble arranque simultaneo y cierre limpio.
# No cubre el caso de carpeta de solo lectura (muestra un aviso modal): ver la lista manual.
$ErrorActionPreference = 'Stop'
$Root  = Split-Path -Parent $PSScriptRoot
$Exe   = Join-Path $Root 'export\java\CodeBench.exe'
[xml]$Dependencies = Get-Content -LiteralPath (Join-Path $PSScriptRoot 'dependencies\pom.xml') -Raw
$SqliteJar = "sqlite-jdbc-$($Dependencies.project.properties.'sqlite.version').jar"
$Cache = Join-Path $env:LOCALAPPDATA 'CodeBench\runtime'
$Work  = Join-Path $env:TEMP ('CodeBench prueba ' + [char]0x00F1 + ' y espacios')
$Fails = 0

function Report([string]$Name, [bool]$Ok, [string]$Detail = '') {
    if (-not $Ok) { $script:Fails++ }
    $tag = if ($Ok) { 'OK   ' } else { 'FALLO' }
    Write-Host ('[{0}] {1}  {2}' -f $tag, $Name, $Detail)
}

function Convert-JavaProp([string]$Value) {
    # Las propiedades de la JVM llegan escapadas (C\:\\Users, ñ).
    return [regex]::Unescape(($Value -replace '\\:', ':')).Trim()
}

function Get-JavaProp([string]$Jcmd, [int]$ProcessId, [string]$Name) {
    $text = (& $Jcmd $ProcessId VM.system_properties 2>&1) | Out-String
    $m = [regex]::Match($text, '(?m)^' + [regex]::Escape($Name) + '=(.*)$')
    if (-not $m.Success) { return $null }
    return Convert-JavaProp $m.Groups[1].Value
}

# Ventana de la aplicacion (proceso hijo de la JVM) que vive en la cache de este .exe.
function Wait-Window([int]$TimeoutSec) {
    $deadline = (Get-Date).AddSeconds($TimeoutSec)
    while ((Get-Date) -lt $deadline) {
        foreach ($p in Get-Process -Name CodeBench -ErrorAction SilentlyContinue) {
            if ($p.MainWindowHandle -ne 0 -and $p.Path -and $p.Path.StartsWith($Cache, [StringComparison]::OrdinalIgnoreCase)) {
                return $p
            }
        }
        Start-Sleep -Milliseconds 500
    }
    return $null
}

function Count-Windows {
    return @(Get-Process -Name CodeBench -ErrorAction SilentlyContinue | Where-Object {
        $_.MainWindowHandle -ne 0 -and $_.Path -and $_.Path.StartsWith($Cache, [StringComparison]::OrdinalIgnoreCase)
    }).Count
}

function Stop-CodeBench {
    foreach ($p in Get-Process -Name CodeBench -ErrorAction SilentlyContinue) {
        if ($p.Path -and $p.Path.StartsWith($Cache, [StringComparison]::OrdinalIgnoreCase)) {
            [void]$p.CloseMainWindow()
        }
    }
    $deadline = (Get-Date).AddSeconds(20)
    while ((Get-Date) -lt $deadline) {
        $left = @(Get-Process -Name CodeBench -ErrorAction SilentlyContinue | Where-Object {
            $_.Path -and $_.Path.StartsWith($Cache, [StringComparison]::OrdinalIgnoreCase)
        })
        if ($left.Count -eq 0) { return $true }
        Start-Sleep -Milliseconds 500
    }
    Get-Process -Name CodeBench -ErrorAction SilentlyContinue | Where-Object {
        $_.Path -and $_.Path.StartsWith($Cache, [StringComparison]::OrdinalIgnoreCase)
    } | Stop-Process -Force
    return $false
}

$jcmdCmd = Get-Command jcmd.exe -ErrorAction SilentlyContinue
$Jcmd = if ($jcmdCmd) { $jcmdCmd.Source } else { $null }

Write-Host '== 1. Estatico'
if (-not (Test-Path $Exe)) { throw 'Falta export\java\CodeBench.exe: ejecute CodeBench.bat export java.' }
$vi = (Get-Item $Exe).VersionInfo
Report 'Producto' ($vi.ProductName -eq 'CodeBench') "ProductName=$($vi.ProductName)"
Report 'Empresa' ($vi.CompanyName -eq 'CodeBench Desktop') "CompanyName=$($vi.CompanyName)"
Report 'Version' ($vi.FileVersion -like '1.0.0*') "FileVersion=$($vi.FileVersion)"
$size = (Get-Item $Exe).Length
Report 'Tamano del paquete' ($size -gt 50MB) ('{0:N1} MB' -f ($size / 1MB))
$fs = [IO.File]::OpenRead($Exe)
try {
    $fs.Seek(-16, [IO.SeekOrigin]::End) | Out-Null
    $trailer = New-Object byte[] 16
    [void]$fs.Read($trailer, 0, 16)
}
finally { $fs.Dispose() }
Report 'Marca del paquete' ([Text.Encoding]::ASCII.GetString($trailer, 8, 8) -eq 'CBPAYLD1') ''

Write-Host '== 2. Primer arranque desde una carpeta con espacios y n-tilde'
Stop-CodeBench | Out-Null
if (Test-Path $Work) { Remove-Item $Work -Recurse -Force }
New-Item -ItemType Directory -Force $Work | Out-Null
$exeCopy = Join-Path $Work 'CodeBench.exe'
Copy-Item $Exe $exeCopy
$versionDirs = @()
if (Test-Path $Cache) { Remove-Item $Cache -Recurse -Force -ErrorAction SilentlyContinue }

# Arranque sin WorkingDirectory: el lanzador debe fijar la carpeta de datos por su cuenta.
$sw = [Diagnostics.Stopwatch]::StartNew()
$wrapper = Start-Process -FilePath $exeCopy -PassThru
$win = Wait-Window 240
$sw.Stop()
Report 'Primer arranque abre ventana' ($null -ne $win) ('{0:N1} s (incluye extraccion)' -f $sw.Elapsed.TotalSeconds)
if ($win) {
    $versionDir = (Get-ChildItem $Cache -Directory | Sort-Object LastWriteTime -Descending | Select-Object -First 1).FullName
    Report 'Cache creada con marca .ok' (Test-Path (Join-Path $versionDir '.ok')) $versionDir
    $okTime = (Get-Item (Join-Path $versionDir '.ok')).LastWriteTime
    if ($Jcmd) {
        $userDir = Get-JavaProp $Jcmd $win.Id 'user.dir'
        Report 'Directorio de trabajo = carpeta del .exe' ($userDir -and [string]::Equals($userDir, $Work, [StringComparison]::OrdinalIgnoreCase)) "user.dir=$userDir"
        $appDir = Get-JavaProp $Jcmd $win.Id 'codebench.app'
        Report 'codebench.app apunta a la cache' ($appDir -and $appDir.StartsWith($versionDir, [StringComparison]::OrdinalIgnoreCase)) "codebench.app=$appDir"
        Report 'lib y ayuda se leen de la cache' ($appDir -and (Test-Path (Join-Path $appDir "lib\$SqliteJar")) -and (Test-Path (Join-Path $appDir 'ayuda\inicio.html'))) ''
        Report 'Datos fuera de app\' ($appDir -and -not (Test-Path (Join-Path $appDir 'workspace'))) ''
    }
    else {
        Report 'jcmd disponible' $false 'se omiten comprobaciones de user.dir y codebench.app'
    }
    Report 'Cerrar ventana cierra la aplicacion' (Stop-CodeBench) ''
}

Write-Host '== 3. Segundo arranque (cache caliente)'
$sw.Restart()
Start-Process -FilePath $exeCopy | Out-Null
$win2 = Wait-Window 120
$sw.Stop()
Report 'Segundo arranque abre ventana' ($null -ne $win2) ('{0:N1} s' -f $sw.Elapsed.TotalSeconds)
if ($win2 -and $versionDir) {
    Report 'No re-extrae (marca .ok intacta)' ((Get-Item (Join-Path $versionDir '.ok')).LastWriteTime -eq $okTime) ''
}
Report 'Cerrar ventana cierra la aplicacion (2)' (Stop-CodeBench) ''

Write-Host '== 4. Doble arranque simultaneo sobre cache vacia'
if ($versionDir -and (Test-Path $versionDir)) { Remove-Item $versionDir -Recurse -Force }
Start-Process -FilePath $exeCopy | Out-Null
Start-Process -FilePath $exeCopy | Out-Null
$deadline = (Get-Date).AddSeconds(240)
while ((Get-Date) -lt $deadline -and (Count-Windows) -lt 2) { Start-Sleep -Milliseconds 500 }
Report 'Dos instancias abren ventana' ((Count-Windows) -ge 2) "ventanas=$(Count-Windows)"
$tmpLeft = @(Get-ChildItem $Cache -Directory -Filter '*.tmp-*' -ErrorAction SilentlyContinue).Count
Report 'Sin carpetas temporales de extraccion' ($tmpLeft -eq 0) "temporales=$tmpLeft"
Report 'Cerrar ventanas cierra la aplicacion (4)' (Stop-CodeBench) ''

Write-Host '== 5. Limpieza'
Stop-CodeBench | Out-Null
if (Test-Path $Work) { Remove-Item $Work -Recurse -Force -ErrorAction SilentlyContinue }
Write-Host ''
if ($Fails -eq 0) { Write-Host 'Todas las comprobaciones automaticas pasaron.' }
else { Write-Host "$Fails comprobacion(es) fallaron." }
Write-Host 'Manual pendiente: carpeta de solo lectura (aviso de datos), OnliCode y Leet con y sin JDK en el PATH.'
exit $Fails
