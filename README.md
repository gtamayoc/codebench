<p align="center">
  <img src="assets/codebench.png" width="96" alt="Icono de CodeBench Desktop">
</p>

# CodeBench Desktop

**Practica algoritmos y programación en Java y Kotlin con un juez local, notas en Markdown y un ejecutable portable para Windows. Funciona sin conexión a Internet y no necesita cuenta.**

*CodeBench Desktop is an offline Windows app for practicing algorithms in Java and Kotlin: a local judge with time limits, saved sessions, Markdown notes and a portable single-file `.exe`.*

[![Comprobaciones](https://github.com/gtamayoc/codebench/actions/workflows/comprobaciones.yml/badge.svg?branch=main)](https://github.com/gtamayoc/codebench/actions/workflows/comprobaciones.yml) [![Licencia: MIT](https://img.shields.io/github/license/gtamayoc/codebench)](LICENSE) [![Plataforma: Windows](https://img.shields.io/badge/plataforma-Windows%2010%20%7C%2011-0078D4)](docs/USO.md) [![Stack: Rust y Tauri 2](https://img.shields.io/badge/stack-Rust%20%2B%20Tauri%202-24C8DB)](app/README.md)

CodeBench es una aplicación de escritorio para practicar algoritmos, resolver problemas al estilo LeetCode y trabajar con código en Windows. Compila y ejecuta tus soluciones en tu propio equipo y guarda las sesiones localmente.

| Modo | Qué puedes hacer |
| --- | --- |
| **Leet** | Probar soluciones Java y Kotlin con tus casos y enviarlas a cientos de casos juez con límite de tiempo, comparar versiones, consultar tiempos y memoria, y conservar el historial en SQLite. |
| **OnliCode** | Abrir un proyecto local, editar y ejecutar archivos Java o Python y documentar el trabajo con notas Markdown. |

## Características

- **Juez con casos propios y casos juez.** En Leet, **Ctrl+Enter** prueba tus casos y **Ctrl+Shift+Enter** envía la solución a los casos juez.
- **Tiempos y memoria** de cada ejecución, y comparación de versiones de una misma solución.
- **Historial y sesiones guardados en tu equipo**, con SQLite para el historial.
- **Editor de proyectos** (OnliCode) con explorador de archivos, consola integrada y notas Markdown con vista previa.
- **Interfaz en español e inglés**, y ayuda integrada con **F1**.
- **Ejecutable portable** de un solo archivo: se copia y se abre, sin instalación.
- **Sin cuentas, sin telemetría ni análisis de uso.** Lo que se guarda y dónde está explicado dentro de la aplicación, en Ajustes → Privacidad.

## Requisitos

- Windows 10 u 11 con **WebView2** (viene incluido en Windows actualizado).
- **JDK 11 o posterior** con `javac`, para compilar tus soluciones de Java.
- Para Kotlin, además, **`kotlinc`** (en el `PATH` o en `KOTLIN_HOME`) y un **JDK 17 o posterior**, que la aplicación usa solo para ese compilador.
- Python 3, solo si quieres ejecutar Python en OnliCode.

## Empezar

1. Comprueba que tienes un **JDK 11 o posterior** con `javac` (`javac -version`). La aplicación lo busca en el `PATH` y en `JAVA_HOME`. Si quieres programar en Kotlin, instala también `kotlinc` y un **JDK 17 o posterior**: sin ese JDK, Kotlin no aparece en la lista de lenguajes.
2. Abre `CodeBench.bat` y elige **Leet** u **OnliCode**. La primera vez compila la aplicación, que además necesita lo indicado en [app/README.md](app/README.md).
3. Pulsa **F1** para consultar la ayuda de la aplicación. Para ejecutar Python en OnliCode, instala Python 3.

## Descargar

Cada versión de [Releases](https://github.com/gtamayoc/codebench/releases) trae lo mismo de tres formas:

| Archivo | Para qué |
| --- | --- |
| `CodeBench-<versión>-setup.exe` | **Instalador.** Añade CodeBench al menú Inicio y a Aplicaciones, solo para tu usuario y sin permisos de administrador. |
| `CodeBench-<versión>-portable.exe` | **Portable.** Un solo archivo: se copia y se abre. |
| `CodeBench-<versión>-windows-x64.zip` | El portable con las licencias de sus componentes. |

El instalador pone la aplicación en `%LOCALAPPDATA%\CodeBench`, con tus datos (`workspace\`) al lado. Al actualizar o desinstalar se conservan; para borrarlos, marca la casilla de eliminar los datos al desinstalar.

Ninguno tiene firma digital, y Windows puede mostrar un aviso de SmartScreen.

## Ejecutable portable

- **Descargarlo.** Está en [Releases](#descargar). El de cada cambio de `main` se descarga desde su ejecución en [Actions](https://github.com/gtamayoc/codebench/actions/workflows/comprobaciones.yml), en «Artifacts», durante 30 días y con una cuenta de GitHub.
- **Generarlo.** `.\CodeBench.bat export` lo deja en `export\CodeBench.exe`.

Es un solo archivo de pocos megabytes que se copia a cualquier carpeta y se abre, sin instalar nada. Sus datos (`workspace/`) quedan junto a él, o en `%LOCALAPPDATA%\CodeBench\data` si la carpeta es de solo lectura. Necesita WebView2 (incluido en Windows actualizado) y, para compilar tus soluciones, un JDK.

`CodeBench.bat` solo recompila si cambió el código. Los requisitos de compilación están en [app/README.md](app/README.md).

## Desarrollo

El código está en `app/`: Rust y Tauri 2 para la aplicación y Svelte 5 para la interfaz. [app/README.md](app/README.md) explica la estructura, lo que hay que instalar y las versiones fijadas.

### Comprobaciones locales

Desde `app/`:

```powershell
npm ci
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
npm run check
npm test
npm run build
```

Las pruebas de Kotlin necesitan los JAR del compilador en `lib/`. El repositorio no guarda binarios: descárgalos una vez con Maven, desde la raíz.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools\restore-lib.ps1
```

Antes de entregar un `.exe`, genera el definitivo con `npm run build:exe` y pasa el recorrido de [aceptación](docs/ACEPTACION.md).

GitHub repite las comprobaciones y la aceptación en cada pull request y en cada cambio de `main`. Cómo publicar una versión está en [app/README.md](app/README.md#publicar-una-versión).

### Kotlin

La aplicación usa el `kotlinc` instalado en el equipo; no lleva ninguno dentro. Las pruebas usan la versión de [tools/dependencies/pom.xml](tools/dependencies/pom.xml), hoy la 2.5.0. Para probar otra, cámbiala ahí y vuelve a ejecutar `restore-lib.ps1`.

Kotlin 2.5 necesita un JDK 17 o posterior para ejecutar su compilador. Por qué, y cómo se elige, está en las [decisiones técnicas](docs/decisiones-stack.md#kotlin-y-jdk).

## Documentación

- [Guía de uso](docs/USO.md)
- [Alcance del aislamiento al ejecutar código](docs/SEGURIDAD.md)
- [Criterios de aceptación](docs/ACEPTACION.md)
- [Decisiones técnicas](docs/decisiones-stack.md)
- [Sistema de diseño](docs/sistema-de-diseno.md)
- [Pendientes](docs/pendientes.md)

## Preguntas frecuentes

### ¿Necesito instalar CodeBench?

No. Hay un [instalador](#descargar), pero el portable funciona igual sin instalar nada. Solo necesitas un JDK 11 o posterior para compilar tus soluciones de Java (para Kotlin, `kotlinc` y un JDK 17 o posterior), y WebView2, que viene con Windows 10 y 11 actualizados.

### ¿Funciona sin Internet?

Sí. La aplicación no se conecta al arrancar ni en segundo plano. Solo usa la red cuando lo pides: «Cargar ficha» descarga la página de una URL `https` que escribas, y los enlaces abren tu navegador.

### ¿Descarga los problemas de LeetCode?

No. Las URL de leetcode.com no se descargan: solo rellenan el origen del borrador, así que el enunciado lo escribes o lo pegas tú.

### ¿Dónde se guardan mis datos?

Junto al `.exe`, en `workspace\` y `logs\`. Si la carpeta es de solo lectura, en `%LOCALAPPDATA%\CodeBench\data`. Ninguno de estos datos sale de tu equipo.

### ¿Está en español?

Sí. La interfaz está en español e inglés, y se cambia desde Ajustes.

### ¿Es un sandbox?

No. Cada compilación y ejecución corre en un proceso aparte y con límite de tiempo, pero el código tiene los mismos permisos que tu usuario de Windows. Lee [docs/SEGURIDAD.md](docs/SEGURIDAD.md) antes de ejecutar código que no hayas escrito tú.

## Seguridad

CodeBench ejecuta el código que escribes, así que ejecutarlo en un proceso aparte **no es un sandbox**. Antes de ejecutar código ajeno, lee [docs/SEGURIDAD.md](docs/SEGURIDAD.md). Para reportar una vulnerabilidad, sigue la [política de seguridad](SECURITY.md) y no abras un issue público.

## Contribuir

Las contribuciones son bienvenidas. Lee [CONTRIBUTING.md](CONTRIBUTING.md) y el [código de conducta](CODE_OF_CONDUCT.md).

## Licencia

CodeBench Desktop se distribuye bajo la [licencia MIT](LICENSE). Puedes usarlo, copiarlo, modificarlo y redistribuirlo, también en proyectos comerciales, siempre que conserves el aviso de copyright y de licencia.

Componentes de terceros:

- Las fuentes **CodeBench Sans** de `assets/fonts/` se distribuyen bajo la [SIL Open Font License 1.1](assets/fonts/OFL.txt).
- Las dependencias (por ejemplo Tauri, SQLite, CodeMirror o Svelte) mantienen sus propias licencias, en su mayoría permisivas. El instalador y el `.zip` las llevan en `licencias/`. Si redistribuyes un ejecutable que hayas compilado tú, genéralas desde `app/` con `node tools\licenses.mjs <carpeta>` y entrégalas con él.
