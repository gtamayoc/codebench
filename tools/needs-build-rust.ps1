<#
  Decide si CodeBench.bat debe compilar la version Rust. Codigo de salida:
    0  app\target\release\CodeBench.exe existe y nada de lo que entra en el es mas reciente.
    1  hay que compilar: falta el .exe, algo cambio, o no se pudo comprobar.
  Sin argumentos mira la carpeta del proyecto (la que contiene tools\).
#>
param([string]$AppDir = (Split-Path -Parent $PSScriptRoot))

$ErrorActionPreference = 'Stop'
try {
    $exe = Join-Path $AppDir 'app\target\release\CodeBench.exe'
    if (-not (Test-Path -LiteralPath $exe -PathType Leaf)) { exit 1 }
    $built = (Get-Item -LiteralPath $exe).LastWriteTimeUtc

    # Fuentes propias de app\, mas lo que el .exe embebe de la app Java.
    $inputs = 'app\crates', 'app\src-tauri', 'app\ui', 'app\i18n', 'ayuda', 'assets',
        'src\codebench\engine\TypedRuntime.java', 'src\codebench\engine\JudgeRuntime.java', 'src\codebench\engine\ProblemSignature.java',
        'src\codebench\storage\Json.java' |
        ForEach-Object { Join-Path $AppDir $_ } | Where-Object { Test-Path -LiteralPath $_ }
    $files = @($inputs | ForEach-Object { Get-ChildItem -LiteralPath $_ -Recurse -File })
    $app = Join-Path $AppDir 'app'
    if (Test-Path -LiteralPath $app) { $files += @(Get-ChildItem -LiteralPath $app -File -Filter '*.*') }
    $changed = $files | Where-Object {
        $_.LastWriteTimeUtc -gt $built -and
        $_.FullName -notmatch '\\(gen|tests|mock|node_modules)\\|\.test\.ts$|\.md$'
    } | Select-Object -First 1
    if ($changed) { exit 1 }
    exit 0
} catch {
    exit 1
}
