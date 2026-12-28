<p align="center">
  <img src="assets/codebench.png" width="96" alt="Icono de CodeBench Desktop">
</p>

# CodeBench Desktop

**Practica algoritmos y programación en Java y Kotlin con un juez local, notas en Markdown y un ejecutable portable para Windows. Funciona sin conexión a Internet y no necesita cuenta.**

*CodeBench Desktop is an offline Windows app for practicing algorithms in Java and Kotlin: a local judge with time limits, saved sessions, Markdown notes and a portable single-file `.exe`.*

[![Licencia: MIT](https://img.shields.io/github/license/gtamayoc/codebench)](LICENSE) [![Plataforma: Windows](https://img.shields.io/badge/plataforma-Windows%2010%20%7C%2011-0078D4)](docs/USO.md) [![Stack: Rust y Tauri 2](https://img.shields.io/badge/stack-Rust%20%2B%20Tauri%202-24C8DB)](app/README.md)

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
- **JDK 11 o posterior** con `javac`, para compilar tus soluciones de Java. Para Kotlin hace falta además un **JDK 17 o posterior**, que la aplicación usa solo para su compilador.
- Python 3, solo si quieres ejecutar Python en OnliCode.

## Empezar

1. Comprueba que tienes un **JDK 11 o posterior** con `javac` (`javac -version`). La aplicación lo busca en el `PATH` y en `JAVA_HOME`. Si quieres programar en Kotlin, instala también un **JDK 17 o posterior**: sin él, Kotlin no aparece en la lista de lenguajes.
2. Abre `CodeBench.bat` y elige **Leet** u **OnliCode**. La primera vez compila la versión Rust, que además necesita lo indicado en [app/README.md](app/README.md). Con `CodeBench.bat java` se abre la versión Java anterior, que necesita antes los JAR de `lib/` (ver [Descargar los JAR](#descargar-los-jar)).
3. Pulsa **F1** para consultar la ayuda de la aplicación. Para ejecutar Python en OnliCode, instala Python 3.

## Ejecutable portable

```powershell
.\CodeBench.bat export
```

Genera `export\CodeBench.exe`: un solo archivo de pocos megabytes que se copia a cualquier carpeta y se abre, sin instalar nada ni extraer archivos. Sus datos (`workspace/`) quedan junto a él, o en `%LOCALAPPDATA%\CodeBench\data` si la carpeta es de solo lectura. Necesita WebView2 (incluido en Windows actualizado) y, para compilar tus soluciones, un JDK. No tiene firma digital y Windows puede mostrar un aviso de SmartScreen.

Solo recompila si cambió el código. La aplicación está en `app/` (Rust + Tauri); sus requisitos de compilación están en [app/README.md](app/README.md) y las cifras frente a Java en [tasks/rust-linea-base.md](tasks/rust-linea-base.md).

El portable de la versión Java anterior se genera con `.\CodeBench.bat export java` (JDK 17+ con `jpackage`) en `export\java\CodeBench.exe`.

## Desarrollo

### Descargar los JAR

El repositorio no guarda binarios. La app Java, sus comprobaciones y las pruebas Rust de Kotlin usan los JAR de `lib/`; descárgalos una vez con Maven. La app Rust no los necesita.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File tools\restore-lib.ps1
```

### Comprobaciones locales

Compila el proyecto desde PowerShell en la raíz del repositorio.

```powershell
$fuentes = Get-ChildItem .\src -Recurse -Filter *.java
$pruebas = Get-ChildItem .\tools -Filter '*Check.java'
javac --release 11 -encoding UTF-8 -cp 'lib/*' -d build/verify $fuentes.FullName $pruebas.FullName
```

Después de compilar correctamente, ejecuta las comprobaciones.

```powershell
$classpath = 'build/verify;assets;lib/*'
java '-Djava.awt.headless=true' -cp $classpath EditorUndoCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesScrollCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesWorkspaceCheck tabs
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesWorkspaceCheck tree
java '-Djava.awt.headless=true' -cp $classpath LeetWorkspaceCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.UiPerfCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.PanelDockCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.PanelShortcutsCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesHeaderCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesStyleCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.ExplorerFilterCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.SaveIndicatorCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.RunOutcomeCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.LeetPanelsCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.DocsCheck
java '-Djava.awt.headless=true' -cp $classpath HighlightCheck
java '-Djava.awt.headless=true' -cp $classpath OnliCodeStateCheck
powershell -NoProfile -ExecutionPolicy Bypass -File tools\test-needs-build.ps1
```

`UiPerfCheck` mide los tiempos de la interfaz sin abrir ventanas (arranque de `Theme`, construcción de paneles, resaltado, vista previa, divisores) y nunca falla por un tiempo; imprime la tabla que `tasks/ui-ux-linea-base.md` usa de referencia. `LeetNavigationCheck` abre ventanas de Swing reales, pero no usa el ratón ni el teclado del usuario: despacha los clics, las teclas y los arrastres como eventos de Swing. No forma parte de esta lista y solo se ejecuta a propósito, con `tools\run-desktop-check.ps1`, que la lanza en un escritorio de Windows aparte (no se ve ni quita el foco) y no toca el portapapeles, así que omite la prueba de Copiar solución. Deja el registro, las capturas y el recuento de controles en `build\desktop-<guid>`.

### Dependencias

Antes de cambiar una versión, consulta la documentación oficial y comprueba la compatibilidad con JDK 11 (Java) y con JDK 17 (compilador de Kotlin 2.5). CodeBench usa los JAR locales de `lib/` para compilar, ejecutar y empaquetar la versión Java.

| Dependencia directa | Versión |
| --- | --- |
| Kotlin Compiler | 2.5.0 |
| SQLite JDBC | 3.55.0.0 |
| SLF4J API y NOP | 2.0.20 |

Kotlin 2.5.0 necesita un JDK 17 o posterior para ejecutar su compilador. CodeBench elige ese JDK entre los instalados sin pedir nada al usuario; si no hay ninguno, Kotlin no aparece en la lista de lenguajes. Java sigue funcionando con JDK 11. Kotlin compila con `-Xjdk-release`, igual que `javac --release`: usa la API del JDK que ejecuta el programa, y el bytecode resultante requiere ese JDK o uno posterior. Con JDK 24 el compilador se ejecuta con `--sun-misc-unsafe-memory-access=allow` para no mostrar avisos de la JVM. [Versiones de Kotlin](https://kotlinlang.org/docs/releases.html) · [Cambios de Kotlin 2.5](https://kotlinlang.org/docs/whatsnew25.html)

Para preparar una actualización, cambia las versiones en [el POM de mantenimiento](tools/dependencies/pom.xml) y resuelve los JAR en una carpeta nueva. Este paso requiere Maven y acceso a Maven Central.

```powershell
$staging = Join-Path (Get-Location) ('build/dependencies-' + [guid]::NewGuid())
mvn -B -C -f tools/dependencies/pom.xml "-DoutputDirectory=$staging" "-DincludeScope=runtime" org.apache.maven.plugins:maven-dependency-plugin:3.9.0:copy-dependencies
```

Reemplaza el conjunto de JAR de `lib/` por el conjunto resuelto y, si cambió Kotlin, sincroniza `KOTLIN_VERSION` en [Environment.java](src/codebench/engine/Environment.java). Ejecuta las comprobaciones locales y genera el portable antes de publicar la actualización.

## Documentación

- [Guía de uso](docs/USO.md)
- [Alcance del aislamiento al ejecutar código](docs/SEGURIDAD.md)
- [Criterios de aceptación](docs/ACEPTACION.md)
- [Decisiones técnicas](docs/decisiones-stack.md)
- [Sistema de diseño](docs/sistema-de-diseno.md)

## Preguntas frecuentes

### ¿Necesito instalar CodeBench?

No. El ejecutable es portable. Solo necesitas un JDK 11 o posterior para compilar tus soluciones de Java (y un JDK 17 o posterior para Kotlin), y WebView2, que viene con Windows 10 y 11 actualizados.

### ¿Funciona sin Internet?

Sí. La aplicación no se conecta al arrancar ni en segundo plano. Solo usa la red cuando lo pides: «Cargar ficha» descarga la página de una URL `https` que escribas, y los enlaces abren tu navegador.

### ¿Descarga los problemas de LeetCode?

No. Las URL de leetcode.com no se descargan: solo rellenan el origen del borrador, así que el enunciado lo escribes o lo pegas tú.

### ¿Dónde se guardan mis datos?

Junto al `.exe`, en `workspace\` y `logs\`. Si la carpeta es de solo lectura, en `%LOCALAPPDATA%\CodeBench\data`. Ninguno de estos datos sale de tu equipo.

### ¿Está en español?

Sí. La interfaz está en español e inglés, y se cambia desde Ajustes.

### ¿Es un sandbox?

No. Cada compilación y ejecución corre en un proceso aparte, con límite de tiempo y de memoria, pero el código tiene los mismos permisos que tu usuario de Windows. Lee [docs/SEGURIDAD.md](docs/SEGURIDAD.md) antes de ejecutar código que no hayas escrito tú.

## Seguridad

CodeBench ejecuta el código que escribes, así que ejecutarlo en un proceso aparte **no es un sandbox**. Antes de ejecutar código ajeno, lee [docs/SEGURIDAD.md](docs/SEGURIDAD.md). Para reportar una vulnerabilidad, sigue la [política de seguridad](SECURITY.md) y no abras un issue público.

## Contribuir

Las contribuciones son bienvenidas. Lee [CONTRIBUTING.md](CONTRIBUTING.md) y el [código de conducta](CODE_OF_CONDUCT.md).

## Licencia

CodeBench Desktop se distribuye bajo la [licencia MIT](LICENSE). Puedes usarlo, copiarlo, modificarlo y redistribuirlo, también en proyectos comerciales, siempre que conserves el aviso de copyright y de licencia.

Componentes de terceros:

- Las fuentes **CodeBench Sans** de `assets/fonts/` se distribuyen bajo la [SIL Open Font License 1.1](assets/fonts/OFL.txt).
- Las dependencias (por ejemplo Kotlin, SQLite JDBC, SLF4J, Tauri, CodeMirror o Svelte) mantienen sus propias licencias, en su mayoría permisivas. Consulta la de cada proyecto antes de redistribuir el ejecutable.
