# Decisiones técnicas

Por qué CodeBench es como es. Cada decisión se puede cambiar; aquí está lo que hay que tener en cuenta antes de hacerlo.

## De Java a Rust

CodeBench empezó en Java con Swing. Desde diciembre de 2026 solo existe la versión en Rust, Tauri 2 y Svelte 5. El código de Java está completo en la etiqueta `java-final`.

**Motivo:** el peso y el arranque. Medido el 23-12-2026 en el mismo equipo (Windows 10, WebView2 159; mediana de 5 ejecuciones):

| | Java | Rust |
| --- | --- | --- |
| `.exe` | 98,3 MB, más 117 MB extraídos al abrir | 5,3 MB, sin extraer nada |
| Ventana lista, primer arranque | 4,26 s | 0,54 s |
| Ventana lista, arranques siguientes | 0,74 s | 0,45 s |
| Memoria privada con Leet abierto | 67 MB | 73 MB |

En memoria no se ganó nada: las dos quedan casi a la par. El `.exe` creció después a 10,7 MB (ver «Un fallo no cierra la aplicación»).

**Qué queda de Java:**

- **Cuatro ayudantes** en `app/crates/core/helper/`, que ejecutan las soluciones dentro de la JVM. `build.rs` los compila con `javac --release 11`, porque corren con el JDK de cada usuario.
- **Los formatos de datos.** Lo que guardó la versión de Java se sigue abriendo. Lo fijan los fixtures de `app/crates/core/tests/fixtures/`.

## Sin GPU

La ventana se abre con `--disable-gpu` (`BROWSER_ARGS`, en `app/src-tauri/src/main.rs`). WebView2 dedica un proceso entero a la GPU, y esta interfaz casi no la usa. Medido el 23-12-2026 con el mismo `.exe`:

| | Con GPU | `--disable-gpu` |
| --- | --- | --- |
| Memoria privada, lanzador | 116 MB | 65 MB |
| Memoria privada, Leet abierto | 125 MB | 75 MB |
| Memoria comprometida, Leet abierto | 185 MB | 114 MB |
| Pulsación en un archivo de 5.000 líneas, mediana | 3,7-3,9 ms | 3,5-3,8 ms |
| Pulsación, máximo | 7,0-8,3 ms | 7,6-8,0 ms |

La condición era ahorrar memoria sin pasar de 16 ms por pulsación. La fluidez del desplazamiento en una pantalla visible no se ha medido.

**Memoria privada** es la columna «Memoria» del Administrador de tareas. El conjunto de trabajo no sirve para comparar, porque cuenta varias veces lo que comparten los siete procesos. Las cifras dependen del equipo: `app\tools\measure.ps1` las repite, y con `-BrowserArgs` prueba otras opciones.

## Datos

- **JSON para sesiones, juez, envíos y ajustes; SQLite solo para el historial.** Los JSON se pueden leer, copiar y borrar a mano.
- **Junto al `.exe`.** El portable no deja datos fuera de su carpeta, salvo que sea de solo lectura.
- **Los casos juez y los envíos van aparte de la sesión** (`workspace/judge` y `workspace/submissions`). Se separaron porque la versión de Java reescribía la sesión sin lo que no conocía. Hoy evita además reescribir decenas de MB cada vez que se guarda el código.
- **Nada dañado se sustituye sin copia.** Un archivo que no es UTF-8, o unos envíos que no se pueden leer, se guarda en `<archivo>.corrupt` antes de escribir encima. Las copias de `config.json` se numeran, hasta 20.
- **Una sesión con un lenguaje desconocido no se abre.** Se omite y se registra; el archivo no se toca.

## Proyectos de OnliCode

- **Un enlace no saca del proyecto.** Borrar un enlace borra solo el enlace. Leer, abrir o ejecutar a través de uno que lleva fuera es un error.
- **Se puede abrir cualquier carpeta** como proyecto.
- **El cursor no se recuerda** al cambiar de archivo: se guarda siempre como 0.

## Un fallo no cierra la aplicación

- **Sin `panic = "abort"`.** Un fallo inesperado en un comando se registra y la ventana sigue abierta. Cuesta tamaño: el `.exe` pasó de 6,0 a 10,7 MB. El límite que nos pusimos es 15.
- **Errores con tipo** (`thiserror`) en el núcleo. La interfaz recibe una clave de texto y la traduce.

## Permisos de la ventana

Cada comando tiene su permiso en `app/src-tauri/capabilities/default.json`. La única ventana los necesita todos. Lo que se gana es que una ventana o un comando nuevos no tengan acceso hasta que alguien lo escriba.

## Kotlin y JDK

- **Decisión (28-12-2026):** Kotlin 2.5 usa un JDK 17 o posterior para ejecutar su compilador (`-jdk-home`). El programa se ejecuta con el JDK que elige el usuario. Java sigue con JDK 11 o posterior.
- **Motivo:** kotlinc 2.5 rechaza un compilador anterior a JDK 17 salvo con `-Xallow-pre-17-runtime-jdk`, y esa opción se retira antes de 2.5.20. Subir el mínimo de toda la app a JDK 17 obligaría a Java a usarlo sin necesidad. Usar JDK 17 también para ejecutar los programas Kotlin cambiaría la JVM frente a la de Java y haría no comparables las mediciones.
- **Selección automática:** el primer JDK 17 o posterior de la lista de la app (`PATH`, `JAVA_HOME` y carpetas añadidas). Sin él, Kotlin no se ofrece en la interfaz, salvo que sea el lenguaje de la sesión abierta, para no cambiarlo en silencio.
- **Bytecode:** `-Xjdk-release=min(JDK de ejecución, JDK compilador)`, igual que `javac --release`. Kotlinc 2.5 no admite a la vez `-Xjdk-release` y `-jvm-target 1.8`. Con JDK 11 el bytecode es de versión 55; con JDK 8 no se pasa la opción y queda el valor por defecto de Kotlin.
- **JDK 24:** kotlinc se ejecuta con `--sun-misc-unsafe-memory-access=allow`, porque JDK 24 escribe cuatro avisos en stderr en cada compilación. JDK 17 y 19 no reconocen esa opción y no arrancan si se pasa, por eso solo se usa con JDK 24 o posterior.
- **Versión:** la app usa el `kotlinc` del equipo. Las pruebas, la 2.5.0 de `tools/dependencies/pom.xml`.

## Integración continua

- **Decisión (29-12-2026):** GitHub pasa las comprobaciones de `AGENTS.md` y la aceptación del `.exe`, y publica los paquetes. Antes se pasaban solo a mano.
- **Equipo:** `windows-2022`, que trae Visual Studio 2022 con MSVC 14.44, lo mismo que pide `app/README.md`. `windows-latest` pasa a otra versión de Windows y de Visual Studio cuando GitHub lo decide.
- **JDK:** el 11 como predeterminado y el 17 para el compilador de Kotlin. Así se prueba el mínimo que admite la aplicación.
- **Kotlin:** la aceptación quita del `PATH` el `kotlinc` de GitHub y usa los JAR de `tools/dependencies/pom.xml`, para no depender de la versión que traiga el equipo.
- **Seguridad:** solo acciones oficiales de GitHub, fijadas por su commit; Dependabot propone las nuevas. El permiso es de lectura, salvo en el trabajo que publica la versión.
- **Instalador (29-12-2026):** NSIS, el de Tauri, por usuario y sin permisos de administrador. Los datos quedan junto al `.exe`, igual que en el portable, y desinstalar los conserva. La casilla de Tauri para eliminar los datos borraba otras carpetas; `installer.nsh` la corrige.
- **Sin caché de compilación:** cada paquete se compila desde cero.
- **Permiso para cambiarlos:** por HTTPS, GitHub solo acepta cambios en `.github/workflows/` con una credencial que tenga el permiso `workflow`. También se pueden editar en su página web.
