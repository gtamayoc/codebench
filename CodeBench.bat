@echo off
rem ============================================================
rem  CodeBench Desktop - lanzador
rem  Sin argumentos: abre la version Rust. La copia junto a este
rem  archivo, asi usa la misma carpeta workspace\ de siempre.
rem
rem  "CodeBench.bat export": genera export\CodeBench.exe, el portable
rem  Rust: un solo .exe que se copia y se abre.
rem
rem  Los dos compilan con npm y cargo solo si falta el .exe o cambio
rem  alguna fuente. Requisitos para compilar: app\README.md.
rem
rem  "CodeBench.bat java": compila y abre la version Java anterior.
rem  Usa lib\ (driver SQLite y compilador de Kotlin), que no esta en el
rem  repositorio: se descarga una vez con tools\restore-lib.ps1.
rem  El JDK se busca igual que en la app: primero PATH, luego JAVA_HOME.
rem
rem  "CodeBench.bat export java": genera export\java\CodeBench.exe, el
rem  portable Java (ver tools\build-export.ps1). Necesita JDK 17+.
rem ============================================================
setlocal EnableExtensions

set "APP_DIR=%~dp0"
cd /d "%APP_DIR%"
set "BUILT=%APP_DIR%app\target\release\CodeBench.exe"

if /i "%~1"=="java" goto :java
if /i "%~1"=="export" goto :export

rem --- Abrir la version Rust ---
call :build
if errorlevel 1 goto :fail
set "EXE=%APP_DIR%CodeBench.exe"
rem Si CodeBench ya esta abierto el .exe no se puede reemplazar y se abre el que hay.
copy /y "%BUILT%" "%EXE%" >nul 2>nul
if not exist "%EXE%" goto :copyfail
start "" "%EXE%"
exit /b 0

rem --- Portable Rust ---
:export
if /i "%~2"=="java" goto :exportjava
call :needjars
if errorlevel 1 goto :fail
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
echo         Consulte app\README.md o use "CodeBench.bat java".
exit /b 1

:buildfail
cd /d "%APP_DIR%"
echo [ERROR] La compilacion fallo. Revise los mensajes anteriores.
exit /b 1

rem --- Version Java ---
:java
if not exist "%APP_DIR%src\codebench\Main.java" (
    echo [ERROR] No se encontro src\codebench\Main.java.
    echo         Ejecute CodeBench.bat desde la carpeta original del proyecto.
    goto :fail
)
call :needjars
if errorlevel 1 goto :fail

rem --- 1. Localizar javac: primero PATH (igual que la app), luego JAVA_HOME ---
set "JAVAC="
for /f "delims=" %%I in ('where javac 2^>nul') do if not defined JAVAC set "JAVAC=%%I"
if not defined JAVAC if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" set "JAVAC=%JAVA_HOME%\bin\javac.exe"

if not defined JAVAC (
    echo [ERROR] No se encontro un JDK ^(javac^).
    echo         Instale JDK 11 o superior y configure el PATH o JAVA_HOME.
    goto :fail
)

rem Carpeta bin del JDK seleccionado (con barra final)
for %%D in ("%JAVAC%") do set "JBIN=%%~dpD"

if not exist "%JBIN%javaw.exe" (
    echo [ERROR] No se encontro javaw.exe en "%JBIN%".
    echo         La instalacion del JDK parece incompleta.
    goto :fail
)

rem --- 2. Compilar el proyecto, solo si algo cambio desde la ultima compilacion ---
rem     tools\needs-build.ps1 sale con 1 si falta out\codebench\Main.class o algun .java de src\ o .jar de lib\
rem     es mas reciente; con 0 si todo esta al dia. Ante cualquier duda compila.
powershell -NoProfile -ExecutionPolicy Bypass -File "%APP_DIR%tools\needs-build.ps1"
if errorlevel 1 (
    echo Compilando CodeBench Desktop...
    "%JAVAC%" -encoding UTF-8 -cp "%APP_DIR%lib\*" -d "%APP_DIR%out" -sourcepath "%APP_DIR%src" "%APP_DIR%src\codebench\Main.java"
    if errorlevel 1 (
        echo [ERROR] La compilacion fallo. Revise los mensajes anteriores.
        goto :fail
    )
) else (
    echo Compilacion al dia.
)

rem --- 3. Iniciar la aplicacion con javaw (sin consola) ---
start "" "%JBIN%javaw.exe" -cp "%APP_DIR%out;%APP_DIR%assets;%APP_DIR%lib\*" codebench.Main
exit /b 0

:exportjava
call :needjars
if errorlevel 1 goto :fail
echo Generando export\java\CodeBench.exe ^(portable Java, un solo archivo^)...
powershell -NoProfile -ExecutionPolicy Bypass -File "%APP_DIR%tools\build-export.ps1"
if errorlevel 1 goto :fail
echo.
echo Listo: "%APP_DIR%export\java\CodeBench.exe"
exit /b 0

:needjars
if exist "%APP_DIR%lib\*.jar" exit /b 0
echo [ERROR] Faltan los JAR de lib\. Descarguelos una vez (necesita Maven):
echo         powershell -NoProfile -ExecutionPolicy Bypass -File tools\restore-lib.ps1
exit /b 1

:fail
echo.
pause
exit /b 1
