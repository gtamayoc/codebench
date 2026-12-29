@echo off
rem ============================================================
rem  CodeBench Desktop - lanzador
rem  Sin argumentos: abre la aplicacion. La copia junto a este
rem  archivo, asi usa la misma carpeta workspace\ de siempre.
rem
rem  "CodeBench.bat export": genera export\CodeBench.exe, el
rem  portable: un solo .exe que se copia y se abre.
rem
rem  Los dos compilan con npm y cargo solo si falta el .exe o cambio
rem  alguna fuente. Requisitos para compilar: app\README.md.
rem ============================================================
setlocal EnableExtensions

set "APP_DIR=%~dp0"
cd /d "%APP_DIR%"
set "BUILT=%APP_DIR%app\target\release\CodeBench.exe"

if /i "%~1"=="export" goto :export

rem --- Abrir la aplicacion ---
call :build
if errorlevel 1 goto :fail
set "EXE=%APP_DIR%CodeBench.exe"
rem Si CodeBench ya esta abierto el .exe no se puede reemplazar y se abre el que hay.
copy /y "%BUILT%" "%EXE%" >nul 2>nul
if not exist "%EXE%" goto :copyfail
start "" "%EXE%"
exit /b 0

rem --- Portable ---
:export
call :build export
if errorlevel 1 goto :fail
set "EXE=%APP_DIR%export\CodeBench.exe"
if not exist "%APP_DIR%export" mkdir "%APP_DIR%export"
copy /y "%BUILT%" "%EXE%" >nul
if errorlevel 1 goto :copyfail
echo Listo: "%EXE%"
exit /b 0

:copyfail
echo [ERROR] No se pudo escribir "%EXE%". Si esta abierto, cierrelo y repita.
goto :fail

rem --- Compila app\ solo si hace falta. Con "export" no vale una compilacion antigua ---
:build
powershell -NoProfile -ExecutionPolicy Bypass -File "%APP_DIR%tools\needs-build-rust.ps1"
if not errorlevel 1 exit /b 0

if exist "%USERPROFILE%\.cargo\bin\cargo.exe" set "PATH=%USERPROFILE%\.cargo\bin;%PATH%"
where cargo >nul 2>nul
if errorlevel 1 goto :notools
where npm >nul 2>nul
if errorlevel 1 goto :notools

echo Compilando CodeBench. La primera vez tarda varios minutos...
cd /d "%APP_DIR%app"
if not exist node_modules call npm ci
if errorlevel 1 goto :buildfail
call npm run build:exe
if errorlevel 1 goto :buildfail
cd /d "%APP_DIR%"
exit /b 0

:notools
if "%~1"=="export" goto :notoolsfail
if not exist "%BUILT%" goto :notoolsfail
echo [AVISO] Hay cambios sin compilar, pero faltan Rust o Node.js. Se abre la ultima compilacion.
exit /b 0

:notoolsfail
echo [ERROR] Para compilar CodeBench hacen falta Rust, Node.js y las C++ Build Tools.
echo         Consulte app\README.md.
exit /b 1

:buildfail
cd /d "%APP_DIR%"
echo [ERROR] La compilacion fallo. Revise los mensajes anteriores.
exit /b 1

:fail
echo.
pause
exit /b 1
