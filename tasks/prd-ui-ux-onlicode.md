# PRD: Interfaz más ligera y rápida en OnliCode y Leet

## Overview

OnliCode y Leet se perciben cargados y lentos. La carga viene de filas de cromo que se repiten (rótulos de panel, estados de guardado, resúmenes de resultado duplicados, constantes sin función) y de paneles que abren sin que el usuario los pida. La lentitud se nota al mover divisores, al mostrar u ocultar paneles y, en general, en el arranque y al escribir.

Este PRD es un **ajuste conservador**: conserva la estructura, la paleta, la tipografía y todos los componentes de `Theme`. Primero **mide** (línea base sin ventana), después optimiza solo lo que la medición justifique y por último reduce filas y controles. Alcance: ventana OnliCode, ventana Leet y el lanzador de desarrollo.

## Goals

- Medir el rendimiento de la interfaz sin abrir ventanas y fijar objetivos numéricos a partir de esa línea base.
- Reducir el trabajo del hilo de eventos: arranque, mover divisores, mostrar y ocultar paneles, resaltado y vista previa.
- Abrir OnliCode solo con Explorador y Editor, y que cada panel secundario aparezca cuando se necesita.
- Reducir al menos un 25 % los controles visibles de OnliCode en su estado inicial y llevar Leet de 33 a 28 o menos, con el método de `tasks/leet-inventario-validacion.md`.
- Mostrar cada dato una sola vez: el resultado de una ejecución, el estado de guardado y el nombre del panel.
- No perder ninguna función: todo lo que se oculta o se mueve sigue accesible.

## Quality Gates

These commands must pass for every user story, desde la raíz del repositorio (PowerShell, JDK 11 o posterior):

- Compilación con `--release 11`:
  ```powershell
  $fuentes = Get-ChildItem .\src -Recurse -Filter *.java
  $pruebas = Get-ChildItem .\tools -Filter '*Check.java'
  javac --release 11 -encoding UTF-8 -cp 'lib/*' -d build/verify $fuentes.FullName $pruebas.FullName
  ```
- Comprobaciones sin ventana, con `$classpath = 'build/verify;assets;lib/*'`:
  - `java '-Djava.awt.headless=true' -cp $classpath EditorUndoCheck`
  - `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesScrollCheck`
  - `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesWorkspaceCheck tabs`
  - `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesWorkspaceCheck tree`
  - `java '-Djava.awt.headless=true' -cp $classpath LeetWorkspaceCheck`
- Desde US-001: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.UiPerfCheck` termina con código 0. Informa tiempos; no falla por superarlos.
- Desde US-003: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.PanelDockCheck` termina con código 0.
- Desde US-005: `java '-Djava.awt.headless=true' -cp $classpath HighlightCheck` termina con código 0.
- Desde US-006: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesStyleCheck` termina con código 0.
- Desde US-007: `powershell -NoProfile -ExecutionPolicy Bypass -File tools\test-needs-build.ps1` termina con código 0.
- Desde US-008: `java '-Djava.awt.headless=true' -cp $classpath OnliCodeStateCheck` termina con código 0.
- Desde US-009: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.SaveIndicatorCheck` termina con código 0.
- Desde US-010: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesHeaderCheck` termina con código 0.
- Desde US-011: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.ExplorerFilterCheck` termina con código 0.
- Desde US-012: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.PanelShortcutsCheck` termina con código 0.
- Desde US-013: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.RunOutcomeCheck` termina con código 0.
- Desde US-014: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.LeetPanelsCheck` termina con código 0.
- Desde US-015: `java '-Djava.awt.headless=true' -cp $classpath codebench.ui.DocsCheck` termina con código 0 (se ejecuta desde la raíz del repositorio).

For UI stories, also include:
- No abrir ventanas ni mover el ratón: la revisión visual con ventana es solo US-016 y requiere permiso expreso del usuario.
- Un commit local por historia, sin push (no hay remoto).

## User Stories

### US-001: Línea base de rendimiento y de controles
**Description:** As a maintainer, I want measured baseline numbers so that each optimization is justified and can be checked.

**Acceptance Criteria:**
- [x] `tools/UiPerfCheck.java` (paquete `codebench.ui`, para alcanzar `ConsoleView` y `MarkdownStyler`) se ejecuta con `-Djava.awt.headless=true`, imprime una tabla en ms (mediana de 5 repeticiones tras 2 de calentamiento) y termina con código 0.
- [x] Mide: (a) inicialización de `Theme`; (b) construcción de `CodeEditor`, `NotesPanel(project, null, null)`, `FileExplorer` y `ConsoleView`; (c) resaltado completo de un documento Java de 5.000 líneas y tras editar una sola línea; (d) estilizado de una nota Markdown de 2.000 líneas y generación de su vista previa; (e) 50 movimientos de un `JSplitPane` vertical (`CodeEditor` sobre `NotesPanel`) y 50 de uno horizontal junto al editor, con layout y pintado sobre `BufferedImage` (patrón de `tools/EditorUndoCheck.java:173`); (f) 20 alternancias de visibilidad de un panel dentro de un `JSplitPane`.
- [x] `tasks/ui-ux-linea-base.md` registra fecha, JDK, cifras y el inventario de controles visibles de OnliCode en estado inicial, con el método de `tasks/leet-inventario-validacion.md`. Incluye la referencia de Leet (33 controles) y las 3 apariciones del resumen de resultado.
- [x] El documento fija un objetivo numérico por cada historia US-002 a US-007.

**Resultado:** la medición cambió dos historias. El coste de mover divisores está en los **horizontales junto al editor** (43,7 ms por movimiento, frente a 2,8 ms en los verticales) y el de Theme está en `Font.createFont(InputStream)` (~470 ms), no en enumerar las fuentes (~115 ms). Ver `tasks/ui-ux-linea-base.md`.

### US-002: Arranque de Theme sin enumerar las fuentes del sistema
**Description:** As a user, I want the app to open faster so that I reach my code sooner.

**Acceptance Criteria:**
- [x] `Theme` carga CodeBench Sans con `Font.createFont(int, File)` cuando el recurso es un archivo y, si está dentro de un jar (portable), lo extrae una vez a una caché en el directorio temporal y la reutiliza. Si algo falla, vuelve a la variante con flujo y después a las fuentes del sistema, como hoy.
- [x] `Theme` no llama a `GraphicsEnvironment.getAvailableFontFamilyNames()` durante su inicialización estática (`Theme.java:21-22`). `Theme.isInstalled(family)` conserva su contrato y construye la lista solo la primera vez que se consulta.
- [x] La familia monoespaciada sigue siendo JetBrains Mono si está instalada y Consolas si no. Si falta CodeBench Sans, la interfaz cae a Inter, Segoe UI o SansSerif, como hoy.
- [x] Las preferencias de letra de Notas siguen validando la letra guardada con `isInstalled`.
- [x] `UiPerfCheck` muestra la inicialización de `Theme` en 500 ms o menos (línea base: 1.005 ms).

### US-003: Notas de OnliCode creadas bajo demanda
**Description:** As a user, I want OnliCode to open without building a panel I am not using so that the project opens faster.

**Acceptance Criteria:**
- [x] Con Notas oculta al abrir, `NotesPanel` no se construye (ni `HTMLEditorKit`, `FormatBar`, `FindBar` ni `NotesTabs`). Se crea la primera vez que se muestra desde el rail, el atajo o al abrir una nota desde el explorador.
- [x] `openFile` decide si un archivo es una nota sin necesitar el panel: `OnliCodeWindow` consulta su propio `NotesStore` (`NotesStore.isNote`, `NotesStore.java:67`), en lugar de `NotesPanel.isNote`, que solo delega.
- [x] Cerrar o volver al Inicio con Notas nunca mostrada no crea ni escribe `notes.md`. Con Notas mostrada, el guardado actual no cambia.
- [x] `NotesScrollCheck` y `NotesWorkspaceCheck tabs|tree` pasan sin cambiar su comportamiento esperado.
- [x] La lógica de los tres paneles vive en `PanelDock` (nueva), que `tools/PanelDockCheck.java` prueba sin ventana: Notas se construye una sola vez, al mostrarse; un cambio deja la geometría final en un solo evento; los divisores recuperan su posición guardada.

### US-004: Divisores y paneles sin relayout innecesario
**Description:** As a user, I want dragging a divider and toggling a panel to feel immediate so that resizing does not stutter.

**Acceptance Criteria:**
- [x] Alternar Notas o Consola aplica visibilidad, grosor de divisor y posición en un solo evento, sin el `invokeLater` aparte que había en `OnliCodeWindow.updateBottomPanels`. `PanelDockCheck` lo comprueba: la geometría final existe al volver de `setVisible`, vaciar la cola no cambia nada y cada divisor se mueve como mucho una vez por alternancia.
- [x] Los divisores horizontales junto al editor (Explorador | editor en OnliCode; panel Problema | editor en Leet) usan arrastre con contorno (`setContinuousLayout(false)`): el editor se reajusta una vez al soltar, no en cada evento (hoy 43,7 ms por evento). Los verticales siguen continuos (2,8 ms por evento). Medición: 50 eventos continuos = 2.183 ms; un reajuste al soltar = 85 ms.
- [x] `savedExplorerWidth`, `savedEditorBottomDivider` y `savedBottomSplitDivider` (ahora dentro de `PanelDock`) se siguen restaurando al volver a mostrar un panel; `PanelDockCheck` lo comprueba.
- [x] La misma revisión se aplica a Leet: `outerSplit` (Problema | editor) usa contorno; `hsplit` (vertical) sigue continuo y el recolocado de Resultados (`sideDividerPending`) no cambia.

### US-005: Resaltado del editor limitado a lo editado
**Description:** As a user, I want typing in large files to stay smooth so that the highlighter does not reprocess the whole file on each pause.

**Acceptance Criteria:**
- [x] Tras una edición, `JavaHighlighter.apply` (llamado desde `CodeEditor.highlight`, `CodeEditor.java:709`) vuelve a colorear solo las líneas modificadas (`DirtyRange` sigue el tramo editado). Retrocede al principio del comentario de bloque o bloque de texto que contiene la edición, avanza hasta la primera línea en la que el análisis nuevo y el antiguo coinciden, y hace el análisis completo si una línea editada puede cerrar un abridor anterior sin cerrar.
- [x] Para un conjunto de ediciones de muestra (insertar, borrar, pegar, abrir y cerrar `/*`), los atributos resultantes son idénticos a los del resaltado completo. Lo comprueba una prueba sin ventana, en `EditorUndoCheck` o en una nueva `HighlightCheck`.
- [x] Con 5.000 líneas, el resaltado tras editar una línea tarda como máximo el 20 % de la línea base completa en `UiPerfCheck`.
- [x] Java y Kotlin siguen con reglas separadas (`JavaHighlighter.java:35-45`) y el deshacer no registra los cambios de color (`EditorUndoCheck` pasa).
- Resultado: tras editar una línea de código con 5.000 líneas, 35,0 ms → 0,4 ms; en un Javadoc de una línea, 0,9 ms. `HighlightCheck` compara 12 × 650 ediciones aleatorias, 5 casos dirigidos y 300 ediciones a través de `CodeEditor` con el resaltado completo, y detecta las cuatro mutaciones que se le probaron.

### US-006: Notas sin estilizado ni vista previa redundantes
**Description:** As a user, I want writing notes to stay responsive so that long notes do not slow the window.

**Acceptance Criteria:**
- [x] `MarkdownStyler.apply` (llamado desde `NotesPanel.highlightActive`, `NotesPanel.java:407`) restiliza solo las líneas modificadas (`MarkdownStyler.applyEdited`; `MarkdownSpans.find(texto, inicio, minFin, normalEn)` para en la primera línea donde el análisis nuevo y el antiguo coinciden fuera de un bloque de código). `NoteTab` sigue su tramo editado con `DirtyRange` y la paleta con la que se pintó.
- [x] La vista previa solo se regenera si el texto, la nota, la paleta, la letra o el ancho del panel cambiaron desde la última generación, o si el modo no es el de la última generación (al pasar de Vista previa a Dividida el HTML necesita colocarse para el ancho nuevo: `NotesScrollCheck` lo detectó). En Edición no se genera.
- [x] Los atributos resultantes son idénticos a los del estilizado completo en una nota de muestra, `NotesStyleCheck` lo comprueba con 12 × 500 ediciones aleatorias y 7 casos dirigidos, y `UiPerfCheck` alcanza el objetivo de US-001.
- [x] La posición de desplazamiento de la vista se conserva. `NotesScrollCheck` y `NotesWorkspaceCheck` pasan.
- Resultado: estilizar tras editar una línea de una nota de 2.000 líneas, 18,5 ms → 0,1 ms (objetivo ≤ 8 ms). La generación de la vista previa no cambia (92–128 ms por 2.000 líneas): lo que baja es cuántas veces se hace. Cuatro mutaciones del estilizador se detectan.

### US-007: Lanzador de desarrollo sin recompilar si nada cambió
**Description:** As a developer, I want `CodeBench.bat` to skip `javac` when nothing changed so that the app opens right away.

**Acceptance Criteria:**
- [x] `CodeBench.bat` omite `javac` cuando `out\codebench\Main.class` existe y ningún `.java` de `src\` ni `.jar` de `lib\` es más reciente. Si algo cambió o falta `out`, compila como hoy.
- [x] La decisión vive en `tools/needs-build.ps1` (código 0 = al día, 1 = compilar; ante cualquier error compila), que `tools/test-needs-build.ps1` prueba con carpetas temporales en 10 casos: sin cambios omite; sin `out`, sin `Main.class`, un `.java` tocado, de una subcarpeta o nuevo, un `.jar` tocado o sin `src` compilan; un archivo que no es `.java` y la ausencia de `lib` no cambian el resultado.
- [x] El bat muestra «Compilacion al dia.» o «Compilando CodeBench Desktop...» (sin tildes, como el resto del bat). `CodeBench.bat export` y el portable no cambian.
- Resultado: arranque de `CodeBench.bat` (con el `start` sustituido por un `echo`): 4,0–4,1 s con compilación, 0,6 s con la compilación al día.

### US-008: OnliCode abre solo con Explorador y Editor
**Description:** As a user, I want OnliCode to open with only the explorer and the editor so that the window starts clean and the editor gets the space.

**Acceptance Criteria:**
- [x] Un proyecto sin preferencias guardadas se abre con Notas y Consola ocultas y el Explorador visible. Las preferencias de paneles son **por proyecto** en `OnliCodeState` (decisión del usuario). Las claves globales anteriores (`explorerVisible`, `notesVisible`, `consoleVisible`) dejan de usarse y no se reescriben.
- [x] Un proyecto con preferencias guardadas se abre tal como se cerró, sin que cambie lo de otro proyecto.
- [x] Ejecutar con la Consola oculta la muestra y no la vuelve a ocultar sola (`OnliCodeWindow.java:494`).
- [x] Los botones del rail reflejan el estado real (`syncRail`) en el primer arranque.
- Implementación: `OnliCodeState.getPanelPrefs(ruta)` devuelve las preferencias del proyecto (Explorador, Notas, Consola, barra de formato y archivos generados), con clave de ruta normalizada (sin distinguir mayúsculas en Windows) y tope de 50 proyectos. `onlicode-state.json` guarda `projectPanels`; las claves globales antiguas se ignoran y desaparecen al guardar. `OnliCodeStateCheck` lo comprueba: valores iniciales, independencia, persistencia, claves antiguas, clave normalizada, tope, valores no válidos y estado en memoria.

### US-009: Cabeceras y barras sin repetir en OnliCode
**Description:** As a user, I want each piece of information shown once so that the window has fewer rows competing for attention.

**Acceptance Criteria:**
- [x] Se elimina la fila de rótulo «Explorador» sobre el árbol (`OnliCodeWindow.java:690-708`). El nodo raíz identifica el proyecto y el rail con su tooltip nombra el panel.
- [x] El estado de guardado deja de mostrarse siempre: el punto de la pestaña indica cambios pendientes, «Guardado» aparece 2 s tras guardar y «Error al guardar» permanece hasta resolverse.
- [x] La barra de estado conserva lenguaje y «Ln, Col».
- [x] Los textos nuevos están en `Messages.java` y `Messages_en.java` con las mismas claves (no hizo falta ninguno: se reutilizan `onlicode.saved`, `onlicode.saveError` y `onlicode.unsaved`, ahora tooltip del punto).
- Implementación: `SaveIndicator` (nuevo) lleva el mensaje de guardado: «Guardado» 2 s y se calla, el error se queda hasta un guardado correcto o cambiar de archivo, y editar quita «Guardado». `SaveIndicatorCheck` lo comprueba sin ventana. Se quita el rótulo «Explorador»; el árbol muestra su nodo raíz (`setRootVisible(true)`).

### US-010: Panel de Notas en menos filas
**Description:** As a user, I want a lighter notes panel so that taking a quick note does not require four rows of controls.

**Acceptance Criteria:**
- [x] Pestañas de notas, modos (Editar, Dividida, Vista previa) y «⋯» comparten una fila: pestañas a la izquierda, modos y «⋯» a la derecha. Se elimina el rótulo «Notas». Si no caben, las pestañas se desplazan y los modos nunca se recortan a 780 px de ancho.
- [x] La barra de formato se muestra solo si el usuario la activa. El alternador está en el menú «⋯» (`NotesOptionsMenu`). Está oculta la primera vez que se abre un proyecto y, desde entonces, queda como se cerró: la preferencia se guarda por proyecto en `OnliCodeState`.
- [x] Siguen accesibles: nueva nota, modos, formato, buscar y reemplazar (Ctrl+F y Ctrl+H), fuente de edición y de vista, y fondo claro.
- [x] El panel pasa de cuatro filas propias a dos (pestañas con modos, y estado), tres con la barra de formato activa.
- [x] `NotesScrollCheck` y `NotesWorkspaceCheck tabs|tree` pasan; si dependen de la estructura, se actualizan sin quitar comprobaciones.
- Implementación: la fila es `NotesTabs` (centro) + modos y «⋯» (este), sin rótulo «Notas». «Barra de formato» es una casilla de «⋯» (`NotesOptionsMenu`, clave `onlicode.notesFormatBar` en es y en); la preferencia es `PanelPrefs.formatBarVisible` del proyecto, oculta por defecto. `NotesHeaderCheck` comprueba a 720, 480 y 330 px que pestañas y modos comparten fila sin recortes ni solapes, que no hay rótulo, que el contenido empieza justo debajo y que la barra se activa, se guarda por proyecto y se respeta al reabrir. Controles de Notas con la barra oculta: 18 → 7 (franja 1, «+» 1, modos 3, «⋯» 1, área de texto 1).

### US-011: Explorador sin archivos generados
**Description:** As a user, I want the explorer to hide files the run itself creates so that I only see my own files.

**Acceptance Criteria:**
- [x] Por defecto se ocultan `*.class`, `__pycache__/` y `*.pyc`.
- [x] El menú contextual del explorador (`FileExplorer.java:261-276`) tiene «Mostrar archivos generados», junto a «Actualizar». La opción se guarda por proyecto en `OnliCodeState` y el árbol se actualiza al cambiarla.
- [x] Eliminar una carpeta con archivos ocultos indica en la confirmación que también se borra su contenido oculto, y lo borra.
- [x] El filtro actúa en el modelo del `FileExplorer` y se prueba sin ventana en `ExplorerFilterCheck` (nueva): árbol por defecto, con «Mostrar archivos generados», de nuevo oculto, disco intacto, y la confirmación de borrado con y sin ocultos.
- Implementación: `GeneratedFiles` (nuevo) decide qué es un generado (`.class` y `.pyc` sin distinguir mayúsculas, carpetas `__pycache__`); `FileExplorer.Snapshot` los omite al leer el disco y `merge` quita o inserta lo que cambie. Claves nuevas `onlicode.showGenerated` y `onlicode.deleteConfirmHidden` en es y en. La preferencia es `PanelPrefs.showGenerated` del proyecto.

### US-012: Atajos para mostrar y ocultar paneles de OnliCode
**Description:** As a user, I want keyboard shortcuts for the panels so that I can show or hide them without reaching for the rail.

**Acceptance Criteria:**
- [x] Ctrl+B alterna el Explorador, Ctrl+J la Consola y Ctrl+Shift+N las Notas (`installShortcuts`, `OnliCodeWindow.java:766`).
- [x] Funcionan con el foco en el editor, el explorador, las Notas y la Consola, y no pisan los atajos de Notas (Ctrl+S, Z, Y, F, H).
- [x] Los tooltips del rail incluyen el atajo. Ajustes (`SettingsDialog`) y la ayuda F1 los listan, en español e inglés con las mismas claves.
- Implementación: `PanelShortcuts` (nuevo) registra Ctrl+B, Ctrl+J y Ctrl+Shift+N con `WHEN_IN_FOCUSED_WINDOW` sobre el `JRootPane` y llama a `PanelDock.toggle`; el rail (`RailButton.setHint`) muestra «Explorador (Ctrl+B)», etc., sin cambiar el nombre accesible. Ajustes añade tres filas (`shortcut.explorer|console|notes`, es y en) y `ayuda/atajos.html` una tabla en «En OnliCode». La ayuda del libro es un único HTML en español: no hay versión en inglés que actualizar. `PanelShortcutsCheck` espera de forma literal qué panel alterna cada tecla (si se leyera de `PanelShortcuts`, un cruce pasaría inadvertido: se probó con una mutación), revisa que ningún componente de los cuatro paneles ni su teclado de texto usa esas teclas y que no chocan con las ya usadas.

### US-013: Leet muestra el resultado una sola vez
**Description:** As a user, I want the result of a run to appear once so that the window does not repeat the same sentence in three places.

**Acceptance Criteria:**
- [x] El resumen completo («Solo el caso «Case 1»: 1 de 1 casos locales aprobados») aparece solo en la franja de resultados (`testResultBanner`, `MainWindow.java:199-202,717`).
- [x] El indicador junto a las pestañas muestra icono y estado breve (Aprobado, Falló, Compilando, Detenido).
- [x] La barra inferior no repite el resumen. Muestra «Listo» o mensajes de sesión: guardado, JDK e idioma.
- [x] Los errores de compilación conservan su detalle en la franja y en la Consola, y el enlace al primer error sigue disponible (`editorErrorButton`).
- [x] Se actualizan las aserciones de `tools/LeetNavigationCheck.java` que lean el texto de la barra inferior.
- Implementación: `RunOutcome` (nuevo) decide qué dice cada sitio al terminar una ejecución de casos: resumen completo para la franja (`summary()`), estado breve para el indicador («Aprobado» con `result.passed`, «Falló» con la clave nueva `status.testsFailed`, es y en) y «Listo» para la barra inferior. En `MainWindow`, `begin`, `progress` y `stopRun` ya no escriben en la barra inferior y `end` la devuelve a «Listo»; los mensajes de sesión (guardado, JDK, idioma) siguen usando `setStatus`. Los errores de compilación conservan el detalle en la franja (`showCompileBanner`) y en la Consola, y el botón de primer error del pie del editor no cambia. `LeetNavigationCheck` no leía la barra inferior ni los resúmenes, así que no hubo aserciones que actualizar. `RunOutcomeCheck` (es y en; un caso y todos; aprobados y fallos) fija el reparto; que el resumen aparezca una sola vez en la ventana real se cuenta en US-016.

### US-014: Leet con el panel Problema en una fila y el pie del editor sin constantes
**Description:** As a user, I want the problem panel and the editor footer to show only what I can use.

**Acceptance Criteria:**
- [x] `ProblemPanel` muestra una sola fila de pestañas a 820×540 en español e inglés (hoy el `JTabbedPane` de 5 pestañas se envuelve en dos filas). Se elige la opción que no recorte etiquetas: `SCROLL_TAB_LAYOUT`, o «Vista previa» como alternador dentro de Enunciado y Restricciones, como ya ocurre en Notas (`notesPreview`).
- [x] Siguen accesibles Enunciado, Restricciones, Notas, Firma y Vista previa.
- [x] El pie del editor (`MainWindow.java:516-546`) deja de mostrar «Espacios: 4», «UTF-8», «LF» y el separador `|`. Conserva el estado de compilación, el botón de primer error y «Ln, Col».
- [x] `LeetWorkspaceCheck` pasa y los tamaños mínimos de `problemPanel` no cambian.
- Implementación: con las cinco pestañas el `JTabbedPane` medía 392 px de pestañas frente a los 300 px del panel (dos filas), y con cuatro seguía sin caber (301 px en español y 323 en inglés), así que se combinan tres cambios: «Vista previa» pasa a ser un alternador dentro de Enunciado, Restricciones y Notas (clase interna `PreviewPane`, cada texto con su propia vista previa), el relleno horizontal de las pestañas baja a 6 px (`CompactTabs`) y la disposición es `SCROLL_TAB_LAYOUT` como red de seguridad por debajo de unos 275 px. Resultado: 1 fila, pestañas hasta x=274 (es) y x=276 (en) en 300 px. El pie del editor sale a `EditorFooter` (estado de compilación, botón de primer error y «Ln, Col»); desaparecen «Espacios: 4», «UTF-8», «LF» y «|», y la clave `editor.spaces` se elimina de ambos `Messages`. `LeetPanelsCheck` (es y en) comprueba pestañas, alternadores, que cargar otra sesión vuelve a escribir y el contenido del pie; se verificó con dos mutaciones (relleno de 14 px y una etiqueta «UTF-8» en el pie).

### US-015: Documentación, ayuda y sistema de diseño
**Description:** As a maintainer, I want the docs to match the new interface so that help and design rules do not go stale.

**Acceptance Criteria:**
- [x] `docs/USO.md` y los temas de `ayuda/` describen el estado inicial de OnliCode, las Notas en dos filas, el filtro del explorador, los atajos nuevos y el resultado único de Leet, en español e inglés.
- [x] `docs/sistema-de-diseno.md` refleja los patrones cambiados: cabeceras, Notas, explorador y resultado único.
- [x] `Messages.java` y `Messages_en.java` tienen exactamente las mismas claves.
- [x] `README.md` añade `UiPerfCheck` a las comprobaciones locales.
- Implementación: temas nuevos `ayuda/leet.html` y `ayuda/onlicode.html` (registrados en `HelpBook.ORDER` tras atajos y enlazados desde `inicio.html`); `docs/USO.md` con las secciones «Problema» y «OnliCode», las Notas actualizadas (oculto al abrir, dos filas, barra de formato opcional por proyecto) y tres atajos nuevos en la tabla; `docs/sistema-de-diseno.md` con el apartado «Chrome rules»; `README.md` con todas las comprobaciones sin ventana, `test-needs-build.ps1` y el aviso de que `LeetNavigationCheck` abre ventanas.
- Idioma: la guía de uso y la ayuda son solo en español por decisión previa del proyecto (`docs/USO.md`, «Límites conocidos»: «la ayuda está solo en español»), así que «en español e inglés» se cumple en los textos de la interfaz: `Messages` y `Messages_en` tienen las mismas 462 claves y los mismos marcadores `{n}`, y lo vigila `DocsCheck`.
- `DocsCheck` (nueva) comprueba paridad de claves y marcadores, los temas y el orden de la ayuda, que atajos, guía y sistema de diseño nombren lo nuevo (y no repitan lo viejo) y que el README liste cada `tools/*Check.java`. Se probó con cuatro mutaciones (atajo ausente en la ayuda, README sin `UiPerfCheck`, guía que dice que Notas abre visible y sistema de diseño sin `PanelDock`).

### US-016: Validación final con ventana (requiere permiso del usuario)
**Description:** As a user, I want the final interface reviewed in a real window so that the visual result matches the plan.

**Acceptance Criteria:**
- [x] Solo se ejecuta con permiso expreso del usuario y desde una carpeta desechable nueva. Si no hay permiso, queda como pendiente documentado. (Permiso el 21-12-2026 con la condición de no usar su teclado ni su ratón: se ejecutó en un escritorio de Windows aparte con `tools/run-desktop-check.ps1`, desde `build/desktop-<guid>`.)
- [x] `LeetNavigationCheck`, ampliado con un recorrido de OnliCode (abrir proyecto, estado inicial, mostrar Notas y Consola por rail y por atajo, abrir una nota desde el explorador, ejecutar, volver al Inicio), termina con código 0. (313 comprobaciones.)
- [ ] Capturas de OnliCode a 780×500 y 1100×700, y de Leet a 820×540 y 1140×720, en español e inglés, sin solapamientos ni recortes, revisadas a ojo. (Capturas hechas y revisadas, en `build/us-016/`. Queda un recorte, F1: a 780×500 con Explorador, Notas y Consola abiertos las pestañas de Notas se quedan en unos 35 px.)
- [ ] El recuento final de controles visibles cumple los objetivos (OnliCode al menos un 25 % menos, Leet 28 o menos) y `tasks/ui-ux-linea-base.md` compara los tiempos finales de `UiPerfCheck` con los iniciales. (OnliCode 26 → 7, −73 %, cumplido; comparación de tiempos hecha. Leet 30 → 30: objetivo sin cumplir y la cifra de partida de 33 no se reproduce.)
- [x] El arrastre real de divisores con el ratón queda anotado como revisión manual pendiente si el usuario no la hace. (Los tres divisores se probaron con eventos sintéticos; el ratón físico sigue pendiente.)
- **Estado (21-12-2026): ejecutada, con dos puntos abiertos.** El detalle, las cifras y F1 están en `tasks/ui-ux-linea-base.md`. La prueba de Copiar solución se omite en el modo oculto porque el portapapeles es de toda la sesión.

## Functional Requirements

- FR-1: `UiPerfCheck` debe ejecutarse sin ventana y no debe fallar por superar un tiempo.
- FR-2: `Theme` no debe enumerar las familias de fuentes del sistema durante la inicialización estática.
- FR-3: `NotesPanel` no debe construirse mientras Notas no se haya mostrado.
- FR-4: Alternar un panel de OnliCode debe provocar un único ciclo de layout y conservar las posiciones guardadas de los divisores.
- FR-5: El resaltado del editor y el de Notas deben producir los mismos atributos que el resaltado completo.
- FR-6: Un proyecto sin preferencias guardadas debe abrir con Explorador y Editor visibles, y Notas y Consola ocultas.
- FR-7: El explorador debe ocultar `*.class`, `__pycache__/` y `*.pyc` salvo que el usuario active «Mostrar archivos generados».
- FR-8: El resumen del resultado de una ejecución de Leet debe aparecer una sola vez, con su detalle en la franja de resultados.
- FR-9: Ninguna función existente debe quedar inaccesible: lo que se oculta o se mueve conserva una vía documentada.
- FR-10: Todo texto nuevo debe existir en español e inglés con las mismas claves.

## Non-Goals (Out of Scope)

- No se cambia la paleta, la tipografía ni los componentes base de `Theme` (ver `tasks/prd-paleta-tipografia-codebench.md`). No se añade modo claro ni animaciones.
- No se reorganiza el layout de OnliCode: Notas y Consola siguen en el panel inferior y el rail conserva sus cuatro botones.
- No se añade entrada estándar (stdin) a la consola ni pestañas de código. Pueden ser un PRD aparte.
- No se cambian el motor de ejecución, la persistencia de sesiones, la comparación ni el formato de `onlicode-state.json` más allá de las claves nuevas.
- No se añaden funciones nuevas a Leet. No se tocan el lanzador visual ni el selector de proyecto.
- No se modifica `CodeBench-clean/` (copia sin seguimiento en git).

## Technical Considerations

- Un `JFrame` no se puede crear en modo headless. `UiPerfCheck` construye paneles sueltos (`CodeEditor`, `NotesPanel(project, null, null)`, `FileExplorer`, `ConsoleView`) y los pinta sobre `BufferedImage`, como hacen `EditorUndoCheck` y `NotesWorkspaceCheck`.
- JDK 11: solo APIs de `--release 11`. Consultar Context7 (`/websites/oracle_javase_tutorial`) antes de usar APIs Swing nuevas, como `JSplitPane` o `Timer`, según `AGENTS.md`.
- Sin enumerar fuentes, la comprobación de la familia monoespaciada puede apoyarse en `Font.getFamily()`, que devuelve «Dialog» si la familia no existe.
- Las preferencias de paneles de OnliCode (Explorador, Notas, Consola, barra de formato y archivos generados) son por proyecto, indexadas por la ruta normalizada del proyecto en `OnliCodeState`. Las de letra y fondo de Notas siguen siendo globales. Cualquier clave nueva se lee con valor por defecto cuando falta.
- Los procesos, el disco y SQLite siguen fuera del hilo de eventos. Se actualiza solo lo que cambió, sin `repaint()` general (`docs/sistema-de-diseno.md`).
- Los tiempos varían entre equipos: cada objetivo se expresa como relación con la línea base medida en el mismo equipo y JDK.

## Success Metrics

- Controles visibles de OnliCode en estado inicial: al menos un 25 % menos que la línea base. Leet: 28 o menos (hoy 33).
- Filas de cromo propias de Notas: de 4 a 2 con la barra de formato oculta.
- Apariciones del resumen de resultado en Leet: de 3 a 1.
- Mejora de al menos un 30 % (o razón documentada) en los tiempos de US-002 a US-006 de `UiPerfCheck`.
- Las 5 comprobaciones del README y `UiPerfCheck` pasan en cada historia. `LeetNavigationCheck` pasa en US-016.

## Decisiones confirmadas (21-12-2026)

- Barra de formato de Notas: oculta la primera vez que se abre un proyecto; después queda como se cerró.
- Arrastre con contorno de los divisores del editor: se acepta si la medición de US-004 lo justifica.
- Parámetros de la JVM (`-XX:+UseSerialGC`, `-XX:TieredStopAtLevel=1`, CDS): se pueden evaluar tras la línea base, pero no son obligatorios.
- Preferencias de paneles: por proyecto.
- stdin en la consola y pestañas de código: se dejan como están, fuera de este PRD.

## Open Questions

- **Objetivo de Leet de 28 controles o menos.** Medido en US-016 con el mismo método sobre el código anterior y el actual: 30 y 30. La cifra de 33 del PRD no se reproduce y ninguna historia de Leet quita un control contado. Decidir si se retiran o pasan a un menú al menos dos controles de Leet (lista en `tasks/ui-ux-linea-base.md`), o si se acepta lo conseguido en filas y repeticiones (resumen 3 → 1, filas de pestañas 2 → 1).
- **F1: Notas a 780 × 500 con los tres paneles abiertos.** Las pestañas quedan en unos 35 px y la «+» queda fuera de la vista. ¿Se fija un ancho mínimo para Notas (unos 330 px) o los modos pasan a iconos por debajo de ese ancho?
- Parámetros de la JVM (`-XX:+UseSerialGC`, `-XX:TieredStopAtLevel=1`, CDS): opcionales según el usuario; sin evaluar.
