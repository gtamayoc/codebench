<#
  Comprueba tools\needs-build.ps1 con carpetas temporales, sin abrir ventanas.
  Uso (desde la raiz del proyecto):  powershell -NoProfile -ExecutionPolicy Bypass -File tools\test-needs-build.ps1
  Sale con 0 si todo pasa; con 1 si algo falla.
#>
$ErrorActionPreference = 'Stop'
$script = Join-Path $PSScriptRoot 'needs-build.ps1'
$root = Join-Path ([IO.Path]::GetTempPath()) ('needs-build-' + [guid]::NewGuid().ToString('N'))
$failures = 0

function New-App {
    # Proyecto minimo: src\codebench\Main.java, src\codebench\ui\Panel.java, lib\driver.jar y out\codebench\Main.class,
    # con la compilacion mas reciente que todo lo demas.
    $app = Join-Path $root ([guid]::NewGuid().ToString('N'))
    foreach ($d in 'src\codebench\ui', 'lib', 'out\codebench') { New-Item -ItemType Directory -Force -Path (Join-Path $app $d) | Out-Null }
    $old = [DateTime]::UtcNow.AddHours(-2)
    foreach ($f in 'src\codebench\Main.java', 'src\codebench\ui\Panel.java', 'lib\driver.jar') {
        $path = Join-Path $app $f
        Set-Content -LiteralPath $path -Value 'x'
        (Get-Item -LiteralPath $path).LastWriteTimeUtc = $old
    }
    $class = Join-Path $app 'out\codebench\Main.class'
    Set-Content -LiteralPath $class -Value 'x'
    (Get-Item -LiteralPath $class).LastWriteTimeUtc = [DateTime]::UtcNow.AddHours(-1)
    return $app
}

function Expect([string]$name, [string]$app, [int]$expected) {
    & powershell -NoProfile -ExecutionPolicy Bypass -File $script -AppDir $app
    $got = $LASTEXITCODE
    if ($got -eq $expected) {
        Write-Host "OK   $name (codigo $got)"
    } else {
        Write-Host "FALLA ${name}: esperado $expected, obtenido $got"
        $script:failures++
    }
}

try {
    $app = New-App
    Expect 'sin cambios omite la compilacion' $app 0

    $app = New-App
    Remove-Item -Recurse -Force (Join-Path $app 'out')
    Expect 'sin out compila' $app 1

    $app = New-App
    Remove-Item -Force (Join-Path $app 'out\codebench\Main.class')
    Expect 'sin Main.class compila' $app 1

    $app = New-App
    (Get-Item (Join-Path $app 'src\codebench\Main.java')).LastWriteTimeUtc = [DateTime]::UtcNow
    Expect 'tocar un .java compila' $app 1

    $app = New-App
    (Get-Item (Join-Path $app 'src\codebench\ui\Panel.java')).LastWriteTimeUtc = [DateTime]::UtcNow
    Expect 'tocar un .java de una subcarpeta compila' $app 1

    $app = New-App
    Set-Content -LiteralPath (Join-Path $app 'src\codebench\ui\Nuevo.java') -Value 'x'
    Expect 'un .java nuevo compila' $app 1

    $app = New-App
    (Get-Item (Join-Path $app 'lib\driver.jar')).LastWriteTimeUtc = [DateTime]::UtcNow
    Expect 'tocar un .jar de lib compila' $app 1

    $app = New-App
    Set-Content -LiteralPath (Join-Path $app 'src\codebench\notas.txt') -Value 'x'
    Expect 'un archivo que no es .java no compila' $app 0

    $app = New-App
    Remove-Item -Recurse -Force (Join-Path $app 'lib')
    Expect 'sin lib omite si lo demas esta al dia' $app 0

    $app = New-App
    Remove-Item -Recurse -Force (Join-Path $app 'src')
    Expect 'sin src compila (no se puede comprobar)' $app 1
} finally {
    if (Test-Path -LiteralPath $root) { Remove-Item -Recurse -Force -LiteralPath $root }
}

if ($failures -gt 0) {
    Write-Host "FALLA test-needs-build: $failures caso(s)"
    exit 1
}
Write-Host 'OK test-needs-build'
exit 0
