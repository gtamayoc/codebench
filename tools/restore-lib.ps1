<#
.SYNOPSIS
Descarga a lib\ los JAR que usan la app Java y las pruebas de Kotlin. El repositorio no guarda binarios.

.DESCRIPTION
Las versiones salen de tools\dependencies\pom.xml. Necesita Maven en el PATH y acceso a Maven Central.
#>
$ErrorActionPreference = 'Stop'
if (-not (Get-Command mvn -ErrorAction SilentlyContinue)) { throw 'No se encontró mvn. Instala Maven y añádelo al PATH.' }
$lib = Join-Path (Split-Path -Parent $PSScriptRoot) 'lib'
New-Item -ItemType Directory -Force $lib | Out-Null
& mvn -B -C -f (Join-Path $PSScriptRoot 'dependencies\pom.xml') "-DoutputDirectory=$lib" '-DincludeScope=runtime' org.apache.maven.plugins:maven-dependency-plugin:3.9.0:copy-dependencies
if ($LASTEXITCODE -ne 0) { throw 'Maven no pudo descargar las dependencias.' }
Get-ChildItem $lib -Filter *.jar | ForEach-Object { Write-Host $_.Name }
