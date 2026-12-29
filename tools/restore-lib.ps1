<#
.SYNOPSIS
Descarga a lib\ los JAR de Kotlin que usan las pruebas de app\ y e2e.ps1. El repositorio no guarda binarios y el .exe no
los necesita.

.DESCRIPTION
Las versiones salen de tools\dependencies\pom.xml. Necesita Maven en el PATH y acceso a Maven Central.
Primero descarga en build\dependencies-<guid>. Solo si Maven termina bien reemplaza los JAR de lib\:
así lib\ nunca mezcla dos versiones de Kotlin (por ejemplo, kotlin-stdlib 2.4.21 con 2.5.0) y, si Maven falla,
lib\ queda como estaba.
#>
$ErrorActionPreference = 'Stop'
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) { throw 'No se encontró mvn. Instala Maven y añádelo al PATH.' }
$root = Split-Path -Parent $PSScriptRoot
$lib = Join-Path $root 'lib'
$staging = Join-Path $root ('build\dependencies-' + [guid]::NewGuid())
try {
    & mvn -B -C -f (Join-Path $PSScriptRoot 'dependencies\pom.xml') "-DoutputDirectory=$staging" '-DincludeScope=runtime' org.apache.maven.plugins:maven-dependency-plugin:3.9.0:copy-dependencies
    if ($LASTEXITCODE -ne 0) { throw 'Maven no pudo descargar las dependencias.' }
    $jars = @(Get-ChildItem $staging -Filter *.jar)
    if ($jars.Count -eq 0) { throw 'Maven no dejó ningún JAR.' }
    New-Item -ItemType Directory -Force $lib | Out-Null
    Get-ChildItem $lib -Filter *.jar | Remove-Item
    $jars | Move-Item -Destination $lib
    Get-ChildItem $lib -Filter *.jar | ForEach-Object { Write-Host $_.Name }
} finally {
    Remove-Item $staging -Recurse -Force -ErrorAction SilentlyContinue
}
