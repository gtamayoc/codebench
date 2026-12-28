# Genera export\java\CodeBench.exe: el portable Java, un unico ejecutable.
#   1. javac --release 11 + jar de codebench.jar (igual que la app)
#   2. jdeps + jlink: runtime de Java recortado (sin java.exe, ver paso 4)
#   3. jpackage --type app-image: imagen con app\ (jars, lib\, ayuda\) y runtime\
#   4. Zip de la imagen, que se anexa al lanzador tools\launcher\Launcher.cs
# Uso:  CodeBench.bat export java
#       powershell -ExecutionPolicy Bypass -File tools\build-export.ps1 [-Jdk <carpeta>] [-KeepBuild]
# Requiere un JDK 17+ con jpackage. Se usa JAVA_HOME si es valido; si no, el mas nuevo
# de Program Files. El Java 11 del PATH no sirve: jpackage necesita 14 o superior.

param(
    [string]$Jdk = '',
    [switch]$KeepBuild
)

$ErrorActionPreference = 'Stop'
$Root   = Split-Path -Parent $PSScriptRoot
$Build  = Join-Path $Root 'build\export'
$Export = Join-Path $Root 'export\java'
$Icon   = Join-Path $Root 'assets\codebench.ico'
$Launch = Join-Path $Root 'tools\launcher'
$MainJava = Join-Path $Root 'src\codebench\Main.java'
$DependenciesPom = Join-Path $PSScriptRoot 'dependencies\pom.xml'

function Get-JdkMajor([string]$JdkHome) {
    $text = (& (Join-Path $JdkHome 'bin\javac.exe') -version 2>&1) | Out-String
    if ($text -match 'javac\s+(\d+)') { return [int]$Matches[1] }
    return 0
}

# Devuelve la version mayor si la carpeta es un JDK 17+ con las herramientas necesarias; si no, 0.
function Test-Jdk([string]$JdkHome) {
    if (-not $JdkHome -or -not (Test-Path $JdkHome)) { return 0 }
    foreach ($tool in 'javac.exe', 'jar.exe', 'jdeps.exe', 'jlink.exe', 'jpackage.exe') {
        if (-not (Test-Path (Join-Path $JdkHome "bin\$tool"))) { return 0 }
    }
    $major = Get-JdkMajor $JdkHome
    if ($major -ge 17) { return $major }
    return 0
}

function Find-Jdk {
    if ($Jdk) { return $Jdk }
    if (Test-Jdk $env:JAVA_HOME) { return $env:JAVA_HOME }
    $found = @()
    foreach ($base in 'C:\Program Files\Java', 'C:\Program Files\Eclipse Adoptium', 'C:\Program Files\Microsoft', 'C:\Program Files\Zulu') {
        if (-not (Test-Path $base)) { continue }
        foreach ($dir in Get-ChildItem $base -Directory) {
            $major = Test-Jdk $dir.FullName
            if ($major -gt 0) { $found += [pscustomobject]@{ Path = $dir.FullName; Major = $major } }
        }
    }
    if ($found.Count -eq 0) { throw 'No se encontro un JDK 17 o superior con jpackage. Instale uno o use -Jdk <carpeta>.' }
    return ($found | Sort-Object Major -Descending | Select-Object -First 1).Path
}

function Invoke-Tool([string]$Exe, [string[]]$ArgList) {
    & $Exe @ArgList
    if ($LASTEXITCODE -ne 0) { throw "Fallo al ejecutar $(Split-Path $Exe -Leaf) (codigo $LASTEXITCODE)." }
}

# --- Entrada ---
$Version = [regex]::Match((Get-Content $MainJava -Raw), 'VERSION = "([0-9.]+)"').Groups[1].Value
if (-not $Version) { throw 'No se pudo leer Main.VERSION en src\codebench\Main.java.' }
$BuildId = '{0}-{1}' -f $Version, (Get-Date -Format 'yyyyMMddHHmmss')

$JdkHome = Find-Jdk
$JdkMajor = Test-Jdk $JdkHome
if ($JdkMajor -eq 0) { throw "La carpeta no es un JDK 17+ valido: $JdkHome" }
$Bin     = Join-Path $JdkHome 'bin'
$Javac   = Join-Path $Bin 'javac.exe'
$JarTool = Join-Path $Bin 'jar.exe'
$Jdeps   = Join-Path $Bin 'jdeps.exe'
$Jlink   = Join-Path $Bin 'jlink.exe'
$Jpackage = Join-Path $Bin 'jpackage.exe'
Write-Host "Version $Version (build $BuildId)"
Write-Host "JDK ${JdkMajor}: $JdkHome"

if (-not (Test-Path $Icon)) { & (Join-Path $PSScriptRoot 'make-icon.ps1') }

if (Test-Path $Build) { Remove-Item $Build -Recurse -Force }
foreach ($dir in 'classes', 'input\lib', 'input\ayuda', 'launcher') {
    New-Item -ItemType Directory -Force (Join-Path $Build $dir) | Out-Null
}
$Input = Join-Path $Build 'input'

# --- 1. Compilar ---
Write-Host '[1/6] Compilando fuentes (--release 11)...'
$argFile = Join-Path $Build 'sources.txt'
# javac lee el argfile con "\" como escape: se usan barras normales.
$sources = Get-ChildItem (Join-Path $Root 'src') -Recurse -Filter *.java |
    ForEach-Object { '"' + ($_.FullName -replace '\\', '/') + '"' }
# UTF-8 sin BOM conserva tambien las rutas con caracteres fuera de ASCII.
[IO.File]::WriteAllLines($argFile, [string[]]$sources, [Text.UTF8Encoding]::new($false))
Invoke-Tool $Javac @('-J-Dfile.encoding=UTF-8', '--release', '11', '-encoding', 'UTF-8', '-cp', (Join-Path $Root 'lib\*'), '-d', (Join-Path $Build 'classes'), "@$argFile")

# --- 2. Jar y recursos ---
Write-Host '[2/6] Empaquetando codebench.jar, lib y ayuda...'
Invoke-Tool $JarTool @('--create', '--file', (Join-Path $Input 'codebench.jar'), '--main-class', 'codebench.Main', '-C', (Join-Path $Build 'classes'), '.', '-C', (Join-Path $Root 'assets'), 'fonts')
Copy-Item (Join-Path $Root 'lib\*.jar') (Join-Path $Input 'lib')
Copy-Item (Join-Path $Root 'ayuda\*') (Join-Path $Input 'ayuda') -Recurse

# --- 3. Modulos y runtime ---
Write-Host '[3/6] Creando runtime reducido (jdeps + jlink)...'
$deps = & $Jdeps --multi-release 11 --print-module-deps --ignore-missing-deps (Join-Path $Input 'codebench.jar')
if ($LASTEXITCODE -ne 0) { throw 'jdeps fallo al analizar codebench.jar.' }
$depLine = $deps | Where-Object { $_ -match '^java\.' } | Select-Object -Last 1
# java.sql y java.logging se anaden a mano: los usa el driver SQLite (jdeps no analiza el jar del driver).
$mods = (@($depLine -split ',') + @('java.sql', 'java.logging') | Where-Object { $_ } | Sort-Object -Unique) -join ','
$runtime = Join-Path $Build 'runtime'
Invoke-Tool $Jlink @('--add-modules', $mods, '--strip-debug', '--no-header-files', '--no-man-pages', '--compress=2', '--output', $runtime)
# OnliCode busca java.home\bin\java.exe antes que el JDK del sistema. Sin ese ejecutable
# usa JAVA_HOME o el PATH, igual que javac: el codigo del usuario se compila y ejecuta con el mismo JDK.
Remove-Item (Join-Path $runtime 'bin\java.exe'), (Join-Path $runtime 'bin\javaw.exe') -Force

# --- 4. Imagen de aplicacion ---
Write-Host '[4/6] Generando imagen de aplicacion (jpackage)...'
$image = Join-Path $Build 'image'
Invoke-Tool $Jpackage @(
    '--type', 'app-image', '--dest', $image, '--name', 'CodeBench', '--app-version', $Version,
    '--vendor', 'CodeBench Desktop', '--description', 'CodeBench Desktop', '--copyright', 'Copyright (c) 2026 gtamayoc',
    '--icon', $Icon, '--input', $Input, '--main-jar', 'codebench.jar', '--main-class', 'codebench.Main',
    '--runtime-image', $runtime, '--java-options', '-Dcodebench.app=$APPDIR')

$AppImage = Join-Path $image 'CodeBench'
[xml]$dependencies = Get-Content -LiteralPath $DependenciesPom -Raw
$kotlinVersion = $dependencies.project.properties.'kotlin.version'
$sqliteVersion = $dependencies.project.properties.'sqlite.version'
$required = @(
    (Join-Path $AppImage 'CodeBench.exe'),
    (Join-Path $AppImage 'app\codebench.jar'),
    (Join-Path $AppImage "app\lib\kotlin-compiler-$kotlinVersion.jar"),
    (Join-Path $AppImage "app\lib\kotlin-stdlib-$kotlinVersion.jar"),
    (Join-Path $AppImage "app\lib\sqlite-jdbc-$sqliteVersion.jar"),
    (Join-Path $AppImage 'app\ayuda\inicio.html'),
    (Join-Path $AppImage 'runtime\bin\server\jvm.dll')
)
foreach ($path in $required) {
    if (-not (Test-Path $path)) { throw "Falta en la imagen: $path" }
}
$cfg = Get-Content (Join-Path $AppImage 'app\CodeBench.cfg') -Raw
if ($cfg -notmatch [regex]::Escape('-Dcodebench.app=$APPDIR')) { throw 'CodeBench.cfg no define codebench.app.' }

# --- 5. Paquete ---
Write-Host '[5/6] Comprimiendo paquete...'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$payload = Join-Path $Build 'payload.zip'
[System.IO.Compression.ZipFile]::CreateFromDirectory($AppImage, $payload, [System.IO.Compression.CompressionLevel]::Optimal, $false)

# --- 6. Lanzador y ensamblado ---
Write-Host '[6/6] Compilando lanzador y ensamblando export\java\CodeBench.exe...'
$buildInfo = Join-Path $Build 'launcher\BuildInfo.cs'
$info = @"
using System.Reflection;

[assembly: AssemblyTitle("CodeBench")]
[assembly: AssemblyDescription("CodeBench Desktop")]
[assembly: AssemblyProduct("CodeBench")]
[assembly: AssemblyCompany("CodeBench Desktop")]
[assembly: AssemblyCopyright("Copyright (c) 2026 gtamayoc")]
[assembly: AssemblyVersion("$Version.0")]
[assembly: AssemblyFileVersion("$Version.0")]

internal static class BuildInfo
{
    public const string BuildId = "$BuildId";
}
"@
Set-Content -Path $buildInfo -Value $info -Encoding ASCII

$Csc = Join-Path $env:WINDIR 'Microsoft.NET\Framework64\v4.0.30319\csc.exe'
$wrapper = Join-Path $Build 'launcher\CodeBench.exe'
Invoke-Tool $Csc @('/nologo', '/target:winexe', '/platform:anycpu', '/optimize+', '/codepage:65001',
    "/out:$wrapper", "/win32icon:$Icon", "/win32manifest:$(Join-Path $Launch 'app.manifest')",
    '/r:System.dll', '/r:System.Drawing.dll', '/r:System.Windows.Forms.dll',
    '/r:System.IO.Compression.dll', '/r:System.IO.Compression.FileSystem.dll',
    (Join-Path $Launch 'Launcher.cs'), $buildInfo)

# Formato: [lanzador][paquete zip][longitud del paquete int64 LE][marca "CBPAYLD1"]
New-Item -ItemType Directory -Force $Export | Out-Null
$target = Join-Path $Export 'CodeBench.exe'
$partial = "$target.partial"
$lengthBytes = [BitConverter]::GetBytes([int64](Get-Item $payload).Length)
$markerBytes = [Text.Encoding]::ASCII.GetBytes('CBPAYLD1')
$out = [System.IO.File]::Open($partial, [System.IO.FileMode]::Create, [System.IO.FileAccess]::Write)
try {
    foreach ($part in $wrapper, $payload) {
        $in = [System.IO.File]::OpenRead($part)
        try { $in.CopyTo($out) } finally { $in.Dispose() }
    }
    $out.Write($lengthBytes, 0, 8)
    $out.Write($markerBytes, 0, 8)
}
finally {
    $out.Dispose()
}
Move-Item $partial $target -Force

if (-not $KeepBuild) { Remove-Item $Build -Recurse -Force }

$size = (Get-Item $target).Length
Write-Host ''
Write-Host "Listo: $target"
Write-Host ('Tamano: {0:N1} MB' -f ($size / 1MB))
Write-Host "SHA256: $((Get-FileHash $target -Algorithm SHA256).Hash)"
