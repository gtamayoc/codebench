<#
  Decide si CodeBench.bat debe compilar. Codigo de salida:
    0  la compilacion esta al dia: out\codebench\Main.class existe y ningun .java de src\ ni .jar de lib\ es mas reciente.
    1  hay que compilar: falta out\codebench\Main.class, algo cambio, o no se pudo comprobar.
  Sin argumentos mira la carpeta del proyecto (la que contiene tools\). Las comprobaciones pasan -AppDir y -OutDir.
  Prueba: tools\test-needs-build.ps1
#>
param(
    [string]$AppDir = (Split-Path -Parent $PSScriptRoot),
    [string]$OutDir
)

$ErrorActionPreference = 'Stop'
try {
    if (-not $OutDir) { $OutDir = Join-Path $AppDir 'out' }
    $marker = Join-Path $OutDir 'codebench\Main.class'
    if (-not (Test-Path -LiteralPath $marker -PathType Leaf)) { exit 1 }
    $built = (Get-Item -LiteralPath $marker).LastWriteTimeUtc

    $sources = Get-ChildItem -LiteralPath (Join-Path $AppDir 'src') -Recurse -Filter '*.java' -File
    $libraries = @()
    $lib = Join-Path $AppDir 'lib'
    if (Test-Path -LiteralPath $lib -PathType Container) {
        $libraries = Get-ChildItem -LiteralPath $lib -Filter '*.jar' -File
    }
    $changed = @($sources) + @($libraries) | Where-Object { $_.LastWriteTimeUtc -gt $built } | Select-Object -First 1
    if ($changed) { exit 1 }
    exit 0
} catch {
    exit 1
}
