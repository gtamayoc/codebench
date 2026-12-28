[PRD]
# PRD: CodeBench en Rust + Tauri

## Overview

Reescribir CodeBench Desktop (Java Swing) con núcleo en Rust e interfaz Tauri 2 sobre WebView2, con paridad funcional, el mismo aspecto y los mismos datos en disco, entregado como un único `CodeBench.exe` portable. El JDK (y `kotlinc` o Python si se usan) sigue siendo necesario para ejecutar el código del usuario.

## Goals

- Un solo `.exe` de 15 MB o menos, sin instalador ni extracción en el primer arranque.
- Ventana utilizable en menos de 1 s.
- Memoria en reposo (suma de todos los procesos) menor que la de la app Java actual.
- Paridad de Leet, OnliCode y Notas.
- Alternar entre la app Java y la de Rust sobre la misma carpeta de datos sin perder información.

## Quality Gates

Deben pasar en cada historia, desde `app/`:

- `cargo fmt --all -- --check`
- `cargo clippy --workspace --all-targets -- -D warnings`
- `cargo test --workspace`
- `npm run check`
- `npm test`
- `npm run build`

Reglas de trabajo:

- Un commit local por historia, sin push.
- Antes de fijar versiones o usar APIs de terceros: Context7 y notas oficiales (`AGENTS.md`).
- Historias de UI: captura en navegador sin ventana (headless) con el IPC simulado, comparada con la app Java. Sin usar el ratón ni el teclado del usuario.
- Las pruebas con la ventana real se hacen al final (US-025), en un escritorio de Windows aparte.
- Conservar los finales de línea CRLF de los archivos existentes.

## User Stories

### US-001: Herramientas y esqueleto
**Description:** Como desarrollador, quiero el proyecto Tauri compilando para empezar sobre una base verificada.

**Acceptance Criteria:**
- [x] Rust estable (MSVC), C++ Build Tools y Windows SDK instalados, con permiso previo del usuario
- [x] `app/` con `crates/core` (lógica sin Tauri), `src-tauri` y `ui` (Svelte 5 + TypeScript + Vite)
- [x] Versiones fijadas en `Cargo.lock` y `package-lock.json`, anotadas en `app/README.md`
- [x] `tauri build --no-bundle` genera un `.exe` que abre una ventana vacía con fondo `#191A1C`
- [x] Perfil release optimizado para tamaño (LTO, `codegen-units=1`, `strip`) y runtime de C++ estático

### US-002: Línea base y medición
**Description:** Como usuario, quiero cifras comparables para saber si la migración cumple lo que busco.

**Acceptance Criteria:**
- [x] Script en `app/tools/` que mide tamaño, tiempo hasta ventana visible y memoria privada de todo el árbol de procesos
- [x] Mediciones del portable Java recién generado y del `.exe` vacío, en un escritorio aparte, mediana de 5
- [x] Resultados en `tasks/rust-linea-base.md`
- [x] Se informa al usuario de la comparación de memoria antes de seguir con US-003

### US-003: Fixtures de referencia desde Java
**Description:** Como desarrollador, quiero salidas de referencia del código Java para probar la paridad sin adivinar.

**Acceptance Criteria:**
- [x] `tools/GoldenDump.java` escribe fixtures en `app/crates/core/tests/fixtures/`
- [x] Cubre: generador de casos (varias semillas y tipos), harness Java y Kotlin, JSON de sesión y estado, diagnósticos, estadísticas, Markdown a HTML y búsqueda de ayuda
- [x] Exporta las 462 claves de `Messages` y `Messages_en` a `es.json` y `en.json`, resolviendo el formato de `MessageFormat`

### US-004: Datos de Leet
**Description:** Como usuario, quiero abrir mis sesiones y versiones actuales.

**Acceptance Criteria:**
- [x] Lee y escribe `sessions/<uuid>.json`, `state.json` y `config.json` con los mismos campos, orden y `null` explícitos, UTF-8 sin BOM
- [x] Escritura atómica; un archivo dañado se omite y se registra en `logs/codebench.log`
- [x] Datos junto al `.exe`, o en `%LOCALAPPDATA%\CodeBench\data` si la carpeta es de solo lectura
- [x] Ida y vuelta de los fixtures sin diferencias
- [x] Tolera los restos `sessions/state.json` y `sessions/sessions/`

### US-005: Estado de OnliCode e historial
**Description:** Como usuario, quiero conservar proyectos recientes, paneles e historial.

**Acceptance Criteria:**
- [x] `onlicode-state.json` compatible, con 10 recientes y 50 entradas de `projectPanels` cuyo orden de claves (LRU) se preserva
- [x] `history.db` en modo WAL con el mismo esquema `executions` (`rusqlite` embebido)
- [x] Si la base no abre, la app funciona sin historial

### US-006: Problemas, firmas e importación
**Description:** Como usuario, quiero importar, exportar y tipar problemas como hoy.

**Acceptance Criteria:**
- [x] Formato `.codebench.json` versión 1, sin notas personales al exportar
- [x] Firmas y datos tipados (`int`, `boolean`, `String`, sus arrays, `ListNode`, `TreeNode`, `void`) con las mismas validaciones
- [x] «Cargar ficha»: solo `https` sin credenciales, sin redirecciones, 10 s de conexión, 20 s totales, rechazo de HTML, cancelable
- [x] Un enlace de leetcode.com no hace ninguna petición: se normaliza la URL

### US-007: Ejecución de procesos
**Description:** Como usuario, quiero que ejecutar y detener sea fiable.

**Acceptance Criteria:**
- [x] Ejecución asíncrona con stdin cerrado, tiempo límite y salida por fragmentos
- [x] Detener o agotar el tiempo mata todo el árbol de procesos (Job Object)
- [x] Salida limitada a 64 KiB por flujo con la marca `[output truncated]`
- [x] Sin ventanas de consola visibles
- [x] Tests de éxito, fallo, tiempo agotado y proceso nieto

### US-008: Detección de herramientas
**Description:** Como usuario, quiero que encuentre mi JDK, `kotlinc` y Python.

**Acceptance Criteria:**
- [x] Leet: JDK por `PATH`, `JAVA_HOME` y carpetas añadidas, en ese orden; OnliCode: `JAVA_HOME` y después `PATH`
- [x] `kotlinc` por `KOTLIN_HOME` y después `PATH`, localizando `kotlin-compiler.jar` y `kotlin-stdlib.jar`
- [x] Sin `kotlinc`, una sesión Kotlin se abre y edita, y al ejecutar muestra cómo instalarlo
- [x] Python: `python3`, `python`, `py`
- [x] Si falta el JDK de la sesión, usa el primero y avisa

### US-009: Compilar y ejecutar `main`
**Description:** Como usuario, quiero compilar y ejecutar `Solution` con métricas.

**Acceptance Criteria:**
- [x] Harness Java y Kotlin idénticos a los fixtures, con los imports Java por defecto en la línea 1
- [x] Mismas opciones de `javac` y `java` (`-Xmx256m`, UTF-8), 60 s para compilar y 5 s para ejecutar
- [x] Métricas leídas de `metrics.txt`; diagnósticos con número de línea
- [x] Rechaza fuentes con `package`
- [x] Tests reales con JDK 11 para OK, error de compilación, excepción y bucle infinito; Kotlin con un `KOTLIN_HOME` temporal armado desde `lib/`

### US-010: Casos de prueba
**Description:** Como usuario, quiero ejecutar uno o todos mis casos.

**Acceptance Criteria:**
- [x] Casos sin tipar y tipados, un proceso por caso
- [x] El ayudante Java (`TypedRuntime`, `TypedData`, `ProblemSignature`, `Json`) se compila con `--release 11` y va embebido en el `.exe`
- [x] Mismos estados y comparación de resultados; un caso sin esperado nunca queda aprobado
- [x] Resultados notificados caso a caso

### US-011: Generador y comparador
**Description:** Como usuario, quiero casos reproducibles y comparar versiones.

**Acceptance Criteria:**
- [x] `java.util.Random` reimplementado: la misma semilla produce los mismos casos que los fixtures
- [x] Los seis tipos de array y los mismos límites
- [x] 5 repeticiones; mediana, mínimo, máximo, desviación muestral y memoria máxima
- [x] Veredictos «más rápida» y «más ligera» con el umbral de 0,05 MB

### US-012: Ejecutar en OnliCode
**Description:** Como usuario, quiero ejecutar mis archivos Java y Python.

**Acceptance Criteria:**
- [x] Java compila desde una carpeta temporal y deja los `.class` junto al fuente; Python usa UTF-8 sin búfer
- [x] Salida en vivo, 30 s de ejecución y 60 s de compilación
- [x] Resultados: OK, error de compilación, código de salida, tiempo agotado, detenido, sin runtime

### US-013: Archivos y notas en disco
**Description:** Como usuario, quiero que mis proyectos y notas se traten con el mismo cuidado.

**Acceptance Criteria:**
- [x] Editor limitado a 2 MiB; rechaza binarios y UTF-8 inválido
- [x] Nombres validados para Windows; las operaciones no salen de la carpeta del proyecto
- [x] Árbol con carpetas primero, ocultando `.class`, `.pyc` y `__pycache__`
- [x] `notes.md` y `notes/*.md`; leer no crea archivos; una nota ilegible no se sobrescribe

### US-014: Base visual, lanzador e idioma
**Description:** Como usuario, quiero reconocer la app.

**Acceptance Criteria:**
- [x] Colores, tamaños y fuentes de `Theme.java` como variables CSS; fuentes de `assets/fonts` embebidas
- [x] Barra de título propia con arrastre, doble clic y controles de ventana
- [x] Lanzador de 620×344 con las dos tarjetas, teclado y último modo
- [x] Español e inglés (cambio al reiniciar)
- [x] Diálogos, confirmaciones y avisos emergentes reutilizables, navegables con teclado

### US-015: Editor de código
**Description:** Como usuario, quiero el editor actual, fluido con archivos grandes.

**Acceptance Criteria:**
- [x] CodeMirror 6 con Java, Kotlin y Python y la paleta de `JavaHighlighter`
- [x] Números de línea, línea actual, Tab de 4, Enter conserva sangría, deshacer de 300 pasos
- [x] Búsqueda con contador; errores subrayados con punto en el margen y tooltip
- [x] Aplica tamaño de letra, tabulación y ajuste de línea de Ajustes
- [x] Editar la línea 2.500 de un archivo de 5.000 tarda menos de 16 ms en responder

### US-016: OnliCode, proyecto y paneles
**Description:** Como usuario, quiero abrir un proyecto y organizar los paneles.

**Acceptance Criteria:**
- [x] Selector con recientes, abrir carpeta y proyecto nuevo con `Main.java`
- [x] Explorador con menú contextual completo y atajos Enter, F2, F5 y Supr
- [x] Paneles redimensionables con los mismos tamaños; visibilidad guardada por proyecto
- [x] Ctrl+B, Ctrl+J y Ctrl+Shift+N

### US-017: OnliCode, editar y ejecutar
**Description:** Como usuario, quiero editar, guardar y ejecutar.

**Acceptance Criteria:**
- [x] Autoguardado a 700 ms; «Guardado» 2 s y el error permanece
- [x] Consola con 2.000 líneas o 64 KiB, enlaces a `X.java:N`, `X.kt:N` y trazas de Python, copiar y limpiar
- [x] Ctrl+Enter, Ctrl+F2, Ctrl+S, Ctrl+L
- [x] Restaura el último archivo

### US-018: Notas, pestañas y vista
**Description:** Como usuario, quiero escribir y previsualizar mis notas.

**Acceptance Criteria:**
- [x] Markdown propio portado a Rust, igual a los fixtures
- [x] El HTML escrito por el usuario se escapa; enlaces solo `http`/`https` abiertos en el navegador; CSP sin scripts remotos
- [x] Modos Editar, Dividida y Vista previa; casillas clicables; doble clic vuelve a Editar
- [x] Autoguardado 700 ms, vista 300 ms; cursor, scroll y 200 deshaceres por pestaña

### US-019: Notas, herramientas
**Description:** Como usuario, quiero el resto de las herramientas de notas.

**Acceptance Criteria:**
- [x] Cuatro plantillas sin sobrescribir archivos
- [x] Barra de formato, cada acción como un solo deshacer
- [x] Buscar y reemplazar
- [x] Fondo claro, tipografías, contador de palabras y estado de guardado

### US-020: Leet, sesiones y problema nuevo
**Description:** Como usuario, quiero crear y retomar problemas.

**Acceptance Criteria:**
- [x] Diálogo de sesiones: abrir, nueva y eliminar con confirmación
- [x] Orígenes: en blanco, ejemplo, archivo, texto pegado y URL
- [x] Tras un cierre incorrecto reabre la última sesión

### US-021: Leet, ventana principal
**Description:** Como usuario, quiero el espacio de trabajo de Leet.

**Acceptance Criteria:**
- [x] 1140×720 (mínimo 820×540): rail, panel izquierdo plegable, editor, dock inferior y barra de estado
- [x] Panel Problema con sus cuatro pestañas y vista previa
- [x] Versiones: guardar, cargar con «Deshacer»
- [x] Autoguardado a 700 ms; selectores de lenguaje y JDK
- [x] El origen solo se abre si es `http` o `https`

### US-022: Leet, casos y resultados
**Description:** Como usuario, quiero ejecutar y ver resultados y rendimiento.

**Acceptance Criteria:**
- [x] Tabla de casos, detalle plegable y modo de datos tipados
- [x] Ctrl+Enter ejecuta el caso seleccionado; Ctrl+Shift+Enter, todos; Ctrl+F2 detiene
- [x] Banner de resultado, consola y rejilla de métricas
- [x] Editar durante una ejecución marca los resultados como desactualizados
- [x] Cada ejecución se registra en el historial

### US-023: Leet, comparar y generar
**Description:** Como usuario, quiero usar el comparador y el generador.

**Acceptance Criteria:**
- [x] Comparar al menos dos versiones con progreso y Detener
- [x] Generador con semilla, límites, tipos y versión de referencia

### US-024: Ajustes, ayuda y privacidad
**Description:** Como usuario, quiero configurar y consultar sin Internet.

**Acceptance Criteria:**
- [x] Ajustes: idioma, tamaño de letra, tabulación, ajuste, carpetas JDK y lista de atajos
- [x] Las 10 páginas de `ayuda/` embebidas, con búsqueda igual a los fixtures; F1
- [x] Diálogo de privacidad
- [x] Páginas de ayuda actualizadas donde citen `lib/` o el `.bat`

### US-025: Portable final y validación
**Description:** Como usuario, quiero el `.exe` definitivo, probado y medido.

**Acceptance Criteria:**
- [x] `CodeBench.exe` de 15 MB o menos, copiado solo a una carpeta vacía y funcionando
- [x] Mensaje claro si falta WebView2
- [x] Recorrido de `docs/ACEPTACION.md` sobre el `.exe` en un escritorio aparte
- [x] Datos creados por Java abiertos en Rust y viceversa, sobre una copia de `workspace/`
- [x] Cifras finales frente a la línea base en `tasks/rust-linea-base.md`, incluidas las que no cumplan
- [x] `README.md`, `docs/USO.md` y `AGENTS.md` actualizados (corrige que Ctrl+Enter ejecuta el caso, no `main`)

## Functional Requirements

- FR-1: La app debe funcionar sin red, salvo «Cargar ficha» y los enlaces que abra el usuario.
- FR-2: Ningún dato existente debe reescribirse con un formato que la app Java no pueda leer.
- FR-3: El `.exe` debe contener la interfaz, fuentes, ayuda, traducciones y el ayudante Java.
- FR-4: El código del usuario debe ejecutarse en procesos aparte que se puedan detener por completo.
- FR-5: La interfaz no debe bloquearse mientras compila, ejecuta o lee disco.
- FR-6: El contenido de notas, problemas y consola no debe poder ejecutar scripts ni comandos en la app.

## Non-Goals

- Funciones nuevas (LSP, autocompletado, depurador, visor de historial, tema claro).
- Instalador, firma digital, actualización automática, Linux o macOS.
- Empaquetar JDK, `kotlinc`, Python o WebView2.
- Borrar la app Java: se decide después de US-025.
- Usar la app Java y la de Rust a la vez sobre los mismos datos.

## Technical Considerations

- Referencias de comportamiento: `src/codebench/engine/` (`Compiler`, `CodeRunner`, `TestRunner`, `Harness`, `CaseGenerator`, `OnliCodeRunner`), `storage/` (`SessionStore`, `Json`, `History`, `OnliCodeState`), `notes/`, `ui/Theme.java`.
- Recursos reutilizables: `ayuda/`, `assets/`, `tools/run-desktop-check.ps1`, las comprobaciones `tools/*Check.java` como especificación.
- Los iconos se dibujan hoy por código: hay que rehacerlos en SVG.
- `docs/sistema-de-diseno.md` tiene una paleta antigua; manda `Theme.java`.
- `kotlinc` no está instalado en este equipo.
- La automatización de la ventana real con WebView2 en un escritorio aparte no está probada; US-002 debe comprobarla.

## Success Metrics

| Métrica | Objetivo |
|---|---|
| Tamaño del `.exe` | ≤ 15 MB (hoy ~100 MB) |
| Ventana utilizable | < 1 s |
| Memoria en reposo, todos los procesos | menor que Java (línea base de US-002) |
| Paridad | recorrido de aceptación completo |
| Datos | ida y vuelta Java ↔ Rust sin pérdidas |

## Open Questions

- Si US-002 muestra que la memoria no mejora, ¿se sigue con Tauri o se cambia a una interfaz nativa? `crates/core` sirve en ambos casos.
- ¿Instalar `kotlinc` en este equipo para probar Kotlin con una distribución real?
- ¿Se retira la app Java al terminar?
[/PRD]
