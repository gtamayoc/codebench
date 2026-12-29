<#
.SYNOPSIS
Descarga a lib\ los JAR de Kotlin que usan las pruebas de app\ y e2e.ps1. El repositorio no guarda binarios y el .exe no
los necesita.

.DESCRIPTION
Las versiones salen de tools\dependencies\pom.xml. Necesita Maven en el PATH y acceso a Maven Central.
Primero descarga en build\dependencies-<guid>. Solo si Maven termina bien reemplaza los JAR de lib\:
así lib\ nunca mezcla dos versiones de Kotlin (por ejemplo, kotlin-stdlib 2.4.21 con 2.5.0).
Los anteriores se apartan en build\lib-anterior-<guid> hasta que están todos los nuevos. Si algo falla (Maven, o un JAR
en uso), vuelven a su sitio y lib\ queda como estaba.
#>
$ErrorActionPreference = 'Stop'
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) { throw 'No se encontró mvn. Instala Maven y añádelo al PATH.' }
$root = Split-Path -Parent $PSScriptRoot
$lib = Join-Path $root 'lib'
$id = [guid]::NewGuid()
$staging = Join-Path $root "build\dependencies-$id"
$previous = Join-Path $root "build\lib-anterior-$id"
$added = @()
$done = $false
try {
    & mvn -B -C -f (Join-Path $PSScriptRoot 'dependencies\pom.xml') "-DoutputDirectory=$staging" '-DincludeScope=runtime' org.apache.maven.plugins:maven-dependency-plugin:3.9.0:copy-dependencies
    if ($LASTEXITCODE -ne 0) { throw 'Maven no pudo descargar las dependencias.' }
    $jars = @(Get-ChildItem $staging -Filter *.jar)
    if ($jars.Count -eq 0) { throw 'Maven no dejó ningún JAR.' }
    New-Item -ItemType Directory -Force $lib, $previous | Out-Null
    Get-ChildItem $lib -Filter *.jar | Move-Item -Destination $previous
    foreach ($jar in $jars) {
        Move-Item -LiteralPath $jar.FullName -Destination $lib
        $added += Join-Path $lib $jar.Name
    }
    $done = $true
    Get-ChildItem $lib -Filter *.jar | ForEach-Object { Write-Host $_.Name }
} finally {
    if (-not $done) {
        $added | Remove-Item -ErrorAction Continue
        Get-ChildItem $previous -Filter *.jar -ErrorAction SilentlyContinue |
            Move-Item -Destination $lib -Force -ErrorAction Continue
        if (Get-ChildItem $previous -Filter *.jar -ErrorAction SilentlyContinue) {
            Write-Warning "No se pudieron devolver todos los JAR a lib\. Los que faltan están en $previous"
            $previous = $null
        }
    }
    if ($previous) { Remove-Item $previous -Recurse -Force -ErrorAction SilentlyContinue }
    Remove-Item $staging -Recurse -Force -ErrorAction SilentlyContinue
}
