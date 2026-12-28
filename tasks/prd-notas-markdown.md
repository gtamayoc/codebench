[PRD]
# PRD: Editor Markdown de notas de OnliCode

## Overview

El panel de Notas de OnliCode es hoy un `JTextArea` plano que guarda un único `notes.md` por proyecto. Este PRD lo convierte en un editor Markdown ligero, con el estilo Darcula del IDE:

- **Varios documentos en pestañas:** `notes.md` es la nota principal; las demás viven en la carpeta `notes/` del proyecto.
- **Tres modos:** Edición (con resaltado de sintaxis y barra de formato), Dividida y Vista previa.
- **Herramientas esenciales:** plantillas (Nota rápida, Documentación técnica, Apuntes), buscar y reemplazar, y contador de palabras, caracteres y estado de guardado.

Este documento sustituye a la versión anterior de este archivo y conserva sus decisiones: el fondo claro afecta solo al contenido de las notas; la letra de la Edición y la de la Vista se eligen por separado; Ctrl+S guarda y muestra la Vista previa; las casillas se marcan desde la Vista previa; y las preferencias valen para todos los proyectos.

El alcance es el panel de Notas. No cambian la cabecera general, la consola, el editor de código ni el modo Leet. El único cambio fuera del panel es el explorador de archivos, y solo para abrir `notes/*.md` en el panel (US-017).

## Goals

- Escribir, organizar y leer notas Markdown sin salir de OnliCode.
- Ver la nota con formato con una sola acción (Ctrl+S) o a la vez que se escribe (modo Dividido).
- Mantener la simplicidad: sin paneles adicionales ni herramientas avanzadas.
- Mantener `notes.md` como fuente de datos, en Markdown estándar y sin metadatos.
- No añadir dependencias a `lib/`.

## Quality Gates

These commands must pass for every user story (Git Bash, desde la raíz del proyecto):
- `find src -name '*.java' -print0 | xargs -0 javac -encoding UTF-8 -cp "lib/*" -d out -sourcepath src` - Compila todas las clases sin errores

Se compilan todos los archivos porque `javac` con `-sourcepath` omite las clases que todavía no usa nadie. La revisión visual la hace el usuario: ninguna historia se da por verificada solo con capturas offscreen.

## User Stories

### US-001: Documento de demostración en Markdown
**Description:** Como desarrollador, quiero una nota de ejemplo con sintaxis Markdown real para ver el antes y el después de cada cambio.

**Acceptance Criteria:**
- [x] `workspace/onlicode-projects/demo/notes/205-isomorphic-strings.md` contiene, byte a byte, el texto que hoy tiene `workspace/onlicode-projects/demo/notes.md`
- [x] `workspace/onlicode-projects/demo/notes.md` pasa a ser una nota de demostración con: títulos `#`, `##` y `###`; **negrita**, *cursiva* y ~~tachado~~; lista con dos niveles; lista numerada; `- [ ]` y `- [x]`; cita `>`; enlace `https://`; código en línea; bloque de código con lenguaje; tabla con cabecera; separador `---`
- [x] Ningún archivo de `src/` cambia en esta historia

### US-002: Extraer el panel de notas a su propia clase
**Description:** Como desarrollador, quiero que las notas vivan en `NotesPanel` para añadir funciones sin hacer crecer `OnliCodeWindow`.

**Acceptance Criteria:**
- [x] Existe `src/codebench/ui/NotesPanel.java`, con la cabecera, el área de texto, la carga, el autoguardado y el guardado de `notes.md`
- [x] `OnliCodeWindow` ya no contiene `notesArea`, `NotesArea`, `notesDirty`, `noteSaveTimer`, `loadNotes()`, `saveNotes()` ni `onNotesEdited()`
- [x] `NotesPanel` ofrece un guardado que devuelve `false` si falla; `OnliCodeWindow.close()` lo usa y conserva la confirmación actual antes de perder texto
- [x] El autoguardado ocurre 700 ms después del último cambio, en UTF-8, y su temporizador se detiene al cerrar la ventana
- [x] Abrir un proyecto no marca las notas como modificadas ni reescribe `notes.md`
- [ ] Mostrar y ocultar Notas desde la barra lateral sigue funcionando, y se conserva la posición de los divisores
- [ ] El comportamiento visible es idéntico al actual: esta historia solo mueve código

### US-003: Convertir Markdown a HTML
**Description:** Como usuario, quiero que mi Markdown se vea con su formato, sin que el texto escrito pueda ejecutar HTML.

**Acceptance Criteria:**
- [x] Existe `src/codebench/notes/Markdown.java` con `public static String toHtml(String source)`, sin importar clases de `javax.swing` ni de `java.awt`
- [x] Convierte títulos `#` a `######`, párrafos, separadores `---` y citas `>`
- [x] Convierte listas con `-`, `*` y `1.`, con al menos dos niveles de anidación por sangría
- [x] Convierte `- [ ]` y `- [x]` (también `[X]`) en casillas con `href="task:N"`, donde N es el número de línea del texto original, desde 0
- [x] Convierte **negrita**, *cursiva*, ~~tachado~~, `código` y `[texto](url)`
- [x] Convierte bloques delimitados por tres acentos graves, conserva espacios y saltos de línea e ignora el nombre del lenguaje; dentro de un bloque no se interpreta ningún otro Markdown, y un `- [ ]` dentro de un bloque no es casilla
- [x] Convierte tablas con cabecera (línea `| a | b |` seguida de `|---|---|`) en `<table>`
- [x] Escapa `&`, `<`, `>` y `"` del texto del usuario: `<script>` o `<img src=...>` se muestran como texto
- [x] Solo crea enlaces para `http://` y `https://`; con otro esquema muestra solo el texto
- [x] El Markdown incompleto (un `**` sin cerrar, un bloque sin cierre) no lanza excepciones ni pierde texto
- [x] Acepta texto vacío y saltos de línea `\n` y `\r\n`

### US-004: Paletas clara y oscura para las notas
**Description:** Como usuario, quiero colores legibles en claro y en oscuro para leer mis notas cómodamente en ambos modos.

**Acceptance Criteria:**
- [x] Existe `src/codebench/ui/NotesPalette.java` con dos instancias inmutables, `DARK` y `LIGHT`, con los valores de la tabla «Paleta» de Technical Considerations
- [x] `DARK` reutiliza las constantes de `Theme` cuando el valor coincide
- [x] `Theme.java` no cambia ninguno de sus colores actuales
- [x] La paleta se documenta en `docs/sistema-de-diseno.md`

### US-005: Preferencias de notas
**Description:** Como usuario, quiero que la aplicación recuerde cómo veo mis notas para no configurarlo cada vez.

**Acceptance Criteria:**
- [x] `OnliCodeState` añade `notesLight` (booleano, `false` por defecto), `notesEditorFont` y `notesViewFont` (texto, `null` por defecto, es decir, la letra predeterminada)
- [x] Los tres valores se leen y escriben en `workspace/onlicode-state.json` y se aplican a todos los proyectos
- [x] Un `onlicode-state.json` anterior, sin estas claves, se carga con los valores por defecto y conserva los demás datos
- [x] Un valor de tipo incorrecto en estas claves se ignora sin descartar el resto del estado
- [x] Ningún archivo de notas (`notes.md` ni `notes/*.md`) contiene datos de preferencias
- [x] Con `state == null`, las preferencias funcionan en memoria

### US-006: Modos Edición, Dividida y Vista previa
**Description:** Como usuario, quiero alternar entre escribir, ver el resultado a la vez o solo leer la nota.

**Acceptance Criteria:**
- [x] `NotesPanel` tiene tres modos excluyentes: **Edición** (solo editor), **Dividida** (editor y vista en un `JSplitPane` con el divisor de `FlatSplitPaneUI`) y **Vista previa** (solo vista)
- [x] En la cabecera, un control de tres opciones («Editar», «Dividida», «Vista previa») marca el modo activo; se usa con ratón, Espacio y Enter
- [x] Ctrl+S, con el foco dentro del panel, guarda el documento activo; si estaba en Edición y tiene contenido, pasa a Vista previa; en Dividida se mantiene
- [x] El autoguardado guarda, pero no cambia el modo
- [x] Cambiar de modo guarda antes los cambios pendientes
- [x] Si el guardado falla, se muestra `onlicode.saveFailed`, el modo no cambia y no se pierde texto
- [x] En Dividida, la vista se actualiza 300 ms después de la última pulsación
- [x] Con la nota vacía o solo con espacios, los modos Dividida y Vista previa están desactivados; Ctrl+S guarda sin cambiar de modo
- [x] Un doble clic en la Vista previa, fuera de enlaces y casillas, vuelve a Edición
- [x] Al volver a Edición, el foco pasa al editor y se conservan el cursor y el desplazamiento
- [x] Si `notes.md` no se puede leer, el panel muestra un error, desactiva la edición y nunca sobrescribe el archivo

### US-007: Estilos de la Vista previa
**Description:** Como usuario, quiero que la nota se vea como un documento bien maquetado para leerla de un vistazo.

**Acceptance Criteria:**
- [x] Los títulos usan tamaños decrecientes y negrita; el nivel 1 es claramente mayor que el texto normal de 13 px
- [x] El código en línea y en bloque usa `Theme.MONO` y el fondo `CODE_BG` de la paleta
- [x] Las citas se distinguen por sangría y color `MUTED`
- [x] Las tablas tienen bordes `RULE` y la cabecera en negrita
- [x] El texto se ajusta al ancho del panel; una línea larga de código produce desplazamiento horizontal y no se corta
- [x] Todos los colores proceden de `NotesPalette`, sin colores escritos directamente en las reglas CSS
- [x] La Vista previa usa una hoja de estilos propia: abrir la ayuda (F1) antes o después no cambia el aspecto de las notas, ni las notas cambian el de la ayuda
- [x] Un clic en un enlace lo abre en el navegador del sistema sin bloquear la interfaz; si no es posible, se muestra un `Toast`
- [x] La Vista previa no carga recursos de red: la salida de `Markdown.toHtml` no contiene `<img>`

### US-008: Marcar casillas desde la Vista previa
**Description:** Como usuario, quiero marcar tareas con un clic para actualizar mi lista sin volver a editar.

**Acceptance Criteria:**
- [x] Un clic en una casilla cambia `[ ]` por `[x]`, o al revés, solo en su línea
- [x] El resto del texto queda idéntico, incluidos los espacios y la sangría
- [x] El cambio se guarda con el autoguardado normal
- [x] La Vista previa se actualiza sin saltar de posición de desplazamiento
- [x] Las casillas se pintan con `Graphics2D`, no con los caracteres ☐ y ☑, porque las letras instaladas pueden no incluirlos
- [x] Las casillas marcadas y sin marcar se distinguen por su forma, no solo por el color
- [x] Un doble clic sobre una casilla no vuelve a Edición

### US-009: Menú «⋯» con fondo claro
**Description:** Como usuario, quiero un menú discreto en la cabecera de Notas para cambiar a fondo claro cuando me resulte más cómodo leer.

**Acceptance Criteria:**
- [x] A la derecha del control de modos hay un botón «⋯», pintado con `Graphics2D`, con texto de ayuda y nombre accesible «Opciones de notas»; tiene estados normal, hover, pulsado y foco, y se abre con ratón, Espacio y Enter
- [x] El menú contiene «Fondo claro» como opción marcable que refleja el estado actual, y los submenús «Letra del editor» y «Letra de la vista» (US-010)
- [x] Al activar «Fondo claro», Edición, Dividida y Vista previa cambian al instante: fondo, texto, sugerencia, cursor, selección, resaltado, barra de formato y área visible del `JScrollPane`
- [x] El cambio conserva el texto, el modo, el cursor y la posición de desplazamiento, y no marca las notas como modificadas
- [x] La cabecera del panel, la consola, el editor de código y el resto de la ventana no cambian de color
- [x] La preferencia se guarda al cambiarla y se aplica al abrir cualquier proyecto, sin destello previo del otro color
- [x] Los colores del menú se definen en el propio menú: `Theme.install()` no cambia, para no alterar otros menús de la aplicación
- [x] Con la ventana en su ancho mínimo (780 px) y todos los paneles visibles, el título y los controles de la cabecera caben sin cortarse

### US-010: Elegir la letra de la Edición y de la Vista
**Description:** Como usuario, quiero una letra para escribir y otra para leer, de modo que cada modo me resulte cómodo.

**Acceptance Criteria:**
- [x] Los submenús «Letra del editor» y «Letra de la vista» ofrecen Inter, Segoe UI, Georgia, JetBrains Mono y Consolas, y omiten las que no estén instaladas
- [x] Cada opción se muestra con su propia letra, y la activa aparece marcada
- [x] Los valores predeterminados son `Theme.MONO` en la Edición y `Theme.UI_FONT` en la Vista previa
- [x] Cambiar la letra del editor no altera la de la Vista previa, ni al revés
- [x] El código de la Vista previa siempre usa `Theme.MONO`, sea cual sea la letra elegida
- [x] El cambio se aplica al instante, se guarda al elegirlo y no marca las notas como modificadas
- [x] Si la letra guardada no está instalada, se usa la predeterminada sin borrar la preferencia

### US-011: Varios documentos en pestañas
**Description:** Como usuario, quiero tener varias notas en el mismo proyecto y cambiar entre ellas con pestañas.

**Acceptance Criteria:**
- [x] `notes.md` de la raíz es siempre la primera pestaña y no se puede cerrar
- [x] Las notas adicionales son `{proyecto}/notes/*.md`, ordenadas por nombre; la carpeta `notes/` se crea solo al crear la primera nota
- [x] Pulsar una pestaña muestra ese documento sin cambiar el modo; antes se guardan los cambios pendientes del documento anterior
- [x] Cerrar una pestaña no borra el archivo; la pestaña activa pasa a la anterior
- [x] Si el guardado falla al cambiar de pestaña o al cerrarla, la pestaña no se cierra y se muestra `onlicode.saveFailed`
- [x] Un mismo archivo nunca se carga en dos pestañas
- [x] Al abrir un proyecto se activa `notes.md`; si no existe y hay notas en `notes/`, se activa la primera; el modo sigue la regla de US-006
- [x] Las pestañas se desplazan horizontalmente si no caben en el ancho del panel
- [x] Un archivo `notes/*.md` que no se puede leer muestra el mismo error que `notes.md` y no se sobrescribe

### US-012: Crear notas desde plantillas
**Description:** Como usuario, quiero empezar una nota desde una plantilla para no escribir la estructura desde cero.

**Acceptance Criteria:**
- [x] El botón «+» de la franja de pestañas abre un menú con «Nota rápida», «Documentación técnica», «Apuntes» y «En blanco»
- [x] Cada opción crea `notes/<nombre>.md`, donde el nombre base es `nota-rapida`, `documentacion-tecnica`, `apuntes` o `nueva-nota`; si ya existe, se añade el sufijo `-2`, `-3`, etc.
- [x] «Nota rápida» tiene un título, una lista y una casilla; «Documentación técnica» tiene `## Resumen`, `## Requisitos`, `## Pasos` (lista numerada), `## Código` (bloque de código) y una tabla; «Apuntes» tiene `## Conceptos clave` (lista), `## Ejemplo` (bloque de código), `## Preguntas` (casillas) y una cita
- [x] El texto de las plantillas está en `Messages.java` y `Messages_en.java`, con las mismas claves
- [x] La nota nueva se abre en una pestaña nueva, en Edición, con el cursor al final del título
- [x] Crear una nota no modifica `notes.md` ni las demás notas

### US-013: Resaltado de sintaxis en la edición
**Description:** Como usuario, quiero ver la estructura de mi Markdown mientras escribo.

**Acceptance Criteria:**
- [x] Existe `src/codebench/notes/MarkdownSpans.java`, sin dependencias de Swing, que devuelve los rangos (inicio, fin y tipo) de: encabezados, negrita, cursiva, tachado, código en línea, bloques de código, enlaces, citas, separadores, marcadores de lista y casillas
- [x] La Edición pinta esos rangos con colores de `NotesPalette`: encabezados en `HEADING` y negrita; enlaces en `LINK`; código con `CODE_BG` y `Theme.MONO`; citas y separadores en `MUTED` y `RULE`; marcadores de lista y casillas en `CARET`
- [x] El resaltado no cambia el texto, no mueve el cursor y no crea pasos de deshacer: Ctrl+Z revierte solo las ediciones del usuario (ver Technical Considerations)
- [x] El resaltado se actualiza 150 ms después de la última pulsación como máximo
- [x] Un bloque de código sin cierre se resalta hasta el final del texto
- [x] El texto sin Markdown se muestra con `NotesPalette.TEXT` y sin estilos

### US-014: Barra de formato compacta
**Description:** Como usuario, quiero aplicar formato con un clic sin recordar la sintaxis.

**Acceptance Criteria:**
- [x] En Edición y Dividida hay una barra de una sola fila, encima del editor, con: encabezado, negrita, cursiva, tachado, lista, lista de tareas, enlace, cita, tabla y bloque de código
- [x] Cada botón tiene un texto corto o un icono dibujado con `Graphics2D`, un tooltip con el nombre completo y un estado de foco visible
- [x] Negrita, cursiva, tachado y código en línea envuelven la selección; sin selección, insertan el marcador y dejan seleccionado el texto a escribir
- [x] Encabezado cambia el prefijo de la línea del cursor entre `#`, `##`, `###` y ninguno, en ese orden
- [x] Lista, lista de tareas y cita añaden su prefijo a cada línea seleccionada
- [x] Enlace usa la selección como texto y deja seleccionado `https://` para escribir la URL
- [x] Tabla inserta en una línea nueva una cabecera y una fila; bloque de código envuelve la selección entre tres acentos graves
- [x] Cada acción se deshace con un solo Ctrl+Z y pasa por el autoguardado
- [x] Con el ancho mínimo de la ventana (780 px), todos los botones se ven completos; si no caben, la barra se desplaza horizontalmente

### US-015: Buscar y reemplazar
**Description:** Como usuario, quiero buscar un texto en la nota y reemplazarlo sin copiar y pegar.

**Acceptance Criteria:**
- [x] Ctrl+F abre una barra encima del editor con el campo «Buscar», el contador «N de M», «Anterior», «Siguiente» y «Cerrar»; Esc la cierra
- [x] Ctrl+H abre la misma barra con el campo «Reemplazar» y los botones «Reemplazar» y «Reemplazar todo»
- [x] La búsqueda no distingue mayúsculas; la coincidencia actual aparece seleccionada; sin coincidencias, el contador muestra «0 resultados»
- [x] Con la Vista previa activa, Ctrl+F cambia a Edición y abre la barra
- [x] «Reemplazar todo» es un solo paso de deshacer y se guarda con el autoguardado normal
- [x] Ctrl+F y Ctrl+H solo actúan con el foco dentro del panel de Notas

### US-016: Estado del documento y contador
**Description:** Como usuario, quiero saber cuántas palabras tiene la nota y si ya está guardada.

**Acceptance Criteria:**
- [x] Una barra de estado en la parte inferior del panel muestra «N palabras · N caracteres · estado»
- [x] Palabras: secuencias no vacías separadas por espacios o saltos de línea en el texto fuente. Caracteres: longitud del texto fuente, con espacios y saltos de línea
- [x] El estado es «Guardado» (con la hora, hh:mm), «Sin guardar», «Guardando…» o «Error al guardar»; el estado se entiende también sin color
- [x] Los contadores se actualizan al escribir y al cambiar de documento

### US-017: El explorador abre `notes/*.md` en el panel
**Description:** Como usuario, quiero que abrir una nota desde el explorador me lleve al panel de Notas, para no editar el mismo archivo en dos sitios.

**Acceptance Criteria:**
- [ ] Abrir desde el explorador `notes.md` de la raíz o un `notes/*.md` muestra el panel de Notas si estaba oculto, activa esa pestaña y da el foco al panel; no lo carga en el editor de código
- [ ] El archivo de código que estaba abierto sigue abierto y sin cambios
- [x] Otros `.md`, en subcarpetas distintas de `notes/`, se abren en el editor de código como hasta ahora
- [ ] Si el último archivo activo guardado era el `notes.md` de la raíz, al abrir el proyecto se carga `Main.java` en el editor de código, si existe

### US-018: Textos y ayuda
**Description:** Como usuario, quiero que las opciones estén en mi idioma y explicadas en la ayuda para descubrir cómo usarlas.

**Acceptance Criteria:**
- [x] Todos los textos visibles y accesibles nuevos están en `Messages.java` y `Messages_en.java`, con las mismas claves; no hay textos de interfaz escritos directamente en `NotesPanel` ni en las clases nuevas
- [x] `ayuda/atajos.html` indica que, con el foco en Notas, Ctrl+S guarda y muestra la Vista previa; Ctrl+F y Ctrl+H buscan y reemplazan; Esc cierra la barra de búsqueda
- [x] `docs/USO.md` describe los modos, las pestañas y `notes/`, las plantillas, la barra de formato, el Markdown admitido, las casillas, el fondo claro y las letras

## Functional Requirements

- FR-1: El panel muestra tres modos excluyentes: Edición, Dividida y Vista previa.
- FR-2: Con el foco en el panel, Ctrl+S guarda el documento activo y, si estaba en Edición y tiene contenido, muestra la Vista previa.
- FR-3: El autoguardado guarda sin cambiar el modo ni la posición de desplazamiento.
- FR-4: El texto fuente es la única fuente de la vista y de los archivos; el HTML nunca se guarda.
- FR-5: Los documentos son `{proyecto}/notes.md` (principal) y `{proyecto}/notes/*.md`.
- FR-6: Toda acción de formato o reemplazo se deshace con un Ctrl+Z; «Reemplazar todo» cuenta como un solo paso. Crear una nota desde plantilla crea un archivo nuevo y no es un paso de deshacer.
- FR-7: El sistema escapa todo HTML escrito por el usuario.
- FR-8: Marcar una casilla en la Vista previa modifica solo su línea y pasa por el autoguardado.
- FR-9: El fondo claro y las letras son preferencias comunes a todos los proyectos y solo afectan al contenido de las notas.
- FR-10: Un mismo archivo de notas nunca se edita a la vez en el panel y en el editor de código.
- FR-11: No se añaden archivos a `lib/`.

## Non-Goals (Out of Scope)

- Modo claro para el resto de la aplicación. La opción «Tema: Claro» de Ajustes no se toca.
- Renombrar o eliminar notas desde el panel (ver Open Questions).
- Tamaño de letra y color de acento de la interfaz.
- Coloreado de sintaxis dentro de los bloques de código: los colores de `JavaHighlighter` están pensados solo para fondo oscuro.
- Imágenes, HTML incrustado, fórmulas, notas al pie y alineación de columnas en las tablas.
- Sincronización del desplazamiento entre el editor y la vista dividida.
- Exportación a PDF o HTML.
- Notas en el modo Leet.
- Cambios en `Theme.install()` o en los menús de otras zonas de la aplicación.
- La migración a Rust/Tauri (`tasks/prd-rust-migration.md`).

## Technical Considerations

### Paleta

Contraste calculado sobre el fondo en que se usa cada color. Todos los textos superan 4,5:1.

| Uso | `DARK` | Contraste | `LIGHT` | Contraste |
|---|---|---|---|---|
| `BG` | `#1B1D21` (`Theme.SURFACE`) | - | `#FFFFFF` | - |
| `TEXT` | `#A9B7C6` (`Theme.TEXT`) | 8,3 | `#24292F` | 14,7 |
| `HEADING` | `#D5DCE4` | 12,2 | `#111214` | 18,7 |
| `MUTED` (citas, tachado, sugerencia) | `#8C939C` | 5,4 | `#57606A` | 6,4 |
| `LINK` | `#6897BB` (`Theme.ACCENT_TEXT`) | 5,4 | `#2F5F94` | 6,6 |
| `CODE_BG` (con `TEXT`) | `#252729` (`Theme.SURFACE_HIGH`) | 7,3 | `#F1F3F5` | 13,2 |
| `SELECTION` (con `TEXT`) | `#214283` (`Theme.SELECTION`) | 4,7 | `#CFE3FA` | 11,2 |
| `CARET` | `#4A88C7` (`Theme.ACCENT`) | - | `#3D6DA4` | 5,4 |
| `RULE` (separadores y bordes de tabla) | `#2E3034` (`Theme.OUTLINE`) | - | `#D8DCE1` | - |
| `ERROR` (aviso en el área de texto) | `#FF6B68` (`Theme.ERROR_TEXT`) | 6,1 | `#CF222E` | 5,4 |

No use `Theme.TEXT_MUTED` (`#808080`) para texto de lectura en la Vista previa: sobre `SURFACE` solo llega a 4,3:1.

### Indicaciones de implementación

- **Edición con resaltado:** `JTextPane` con `StyledDocument`. `setCharacterAttributes` modifica el documento sin registrarlo en el `UndoManager`, y eso duplicaba texto al deshacer en OnliCode (commit `898c00e`). `NotesPanel` debe usar el mismo enfoque que `CodeEditor` tras ese commit: historial propio por instantáneas. No se modifica `CodeEditor`.
- **Vista previa:** `JEditorPane` con `HTMLEditorKit`, como en `HelpDialog`. Una subclase sobrescribe `getStyleSheet()` y devuelve su propia hoja, con los márgenes de títulos, párrafos, listas, tablas y `pre` definidos de forma explícita. Swing solo admite HTML 3.2 y un CSS limitado.
- **Cambio de paleta o letra:** crear una hoja nueva y volver a generar el documento, en lugar de acumular reglas.
- **Casillas:** `HTMLFactory` con una `View` pintada dentro del enlace `task:N`. Al pulsar, se modifica la línea en el documento de la Edición, para que pase por el autoguardado normal.
- **Atajos:** `Dialogs.onKey` con `WHEN_ANCESTOR_OF_FOCUSED_COMPONENT` para Ctrl+S, Ctrl+F y Ctrl+H; tienen prioridad sobre el atajo de la ventana.
- **Dividida:** `JSplitPane` con `FlatSplitPaneUI`.
- **Letras instaladas:** `Theme` ya calcula `INSTALLED_FONTS`; conviene exponer una consulta en lugar de repetir la búsqueda.
- **Estado nulo:** `OnliCodeWindow` admite `state == null`; las preferencias deben funcionar en memoria en ese caso.
- **Componentes reutilizables:** `ActionButton`, `FocusRing`, `Fade`, `Toast` y `Dialogs.centered`. Seguir `docs/sistema-de-diseno.md`.
- **Compatibilidad:** Java 11, sin sintaxis posterior.

### Archivos previstos

- Nuevos: `src/codebench/notes/Markdown.java`, `src/codebench/notes/MarkdownSpans.java`, `src/codebench/notes/NotesStore.java` (lista, lectura, escritura y creación de `notes.md` y `notes/*.md`), `src/codebench/ui/NotesPanel.java`, `src/codebench/ui/NotesPalette.java`.
- Cambios mínimos: `OnliCodeWindow.java` (retirar el código movido y apertura de notas), `OnliCodeState.java` (preferencias), `FileExplorer.java` (apertura de `notes/*.md`), `Messages.java` y `Messages_en.java`, `ayuda/atajos.html`, `docs/USO.md`, `docs/sistema-de-diseno.md`.

### Orden y dependencias

| Historia | Depende de |
|---|---|
| US-001, US-002, US-003, US-004, US-005 | Ninguna |
| US-006 | US-002, US-003 |
| US-007 | US-004, US-006 |
| US-008 | US-007 |
| US-009 | US-005, US-007 |
| US-010 | US-009 |
| US-011 | US-002, US-006 |
| US-012 | US-011 |
| US-013 | US-004, US-006 |
| US-014 | US-006 |
| US-015 | US-006 |
| US-016 | US-006 |
| US-017 | US-011 |
| US-018 | Todas las anteriores |

## Success Metrics

- Ver una nota con estilos requiere una sola acción: Ctrl+S.
- Escribir y ver el resultado a la vez requiere un clic: el modo Dividido.
- Cambiar entre fondo claro y oscuro requiere dos clics y no necesita reinicio.
- Crear una nota desde plantilla requiere dos clics: «+» y la plantilla.
- Ninguna acción de la Vista previa altera `notes.md`, salvo marcar una casilla.
- El editor de código, la consola y los menús de otras zonas no cambian de aspecto.
- `lib/` no contiene archivos nuevos.

## Open Questions

- ¿Hace falta renombrar y eliminar notas desde el panel? Este PRD lo deja fuera.
- ¿Debe ocultarse la opción «Tema: Claro» de Ajustes mientras no tenga efecto? Queda fuera de este alcance.
- ¿Debe Ctrl+Z deshacer la creación de una nota desde plantilla? Hoy no: deshacerla sería borrar el archivo. FR-6 lo deja fuera.
## Estado de cierre

- Historias: US-001 a US-018 implementadas y comiteadas. Ningún pendiente de código.
- Pruebas headless (sin ventanas): pasan las de barra de formato, búsqueda, barra de estado, enrutado de notas y contenedores de barras.
- Pendiente: 5 criterios marcados `[ ]` que necesitan ventana, y las comprobaciones de la tabla siguiente. No se ejecutan sin permiso porque requieren ratón o teclado. Cada fila dice qué puede fallar y dónde revisar.
- Nota: la apertura de `notes/*.md` desde el explorador se resuelve en `OnliCodeWindow.openFile`; `FileExplorer.java` no cambió.

| Historia | Qué comprobar | Qué puede fallar | Dónde revisar |
|---|---|---|---|
| US-002 | Ocultar y mostrar Notas con su botón de la barra lateral; los divisores vuelven a su posición | El divisor de la parte inferior o el de Notas/Consola no vuelve a su sitio | `OnliCodeWindow.updateBottomPanels` (`savedBottomSplitDivider`, `savedEditorBottomDivider`) |
| US-002 | El aspecto visible es el de antes | Ya no es igual por diseño: US-014 añade la barra de formato y US-016 la barra de estado. Comprobar que consola, editor y cabecera no cambian | `NotesPanel` (`editorTop`, `statusBar`) |
| US-017 | Abrir `notes.md` o `notes/*.md` desde el explorador | Si el panel estaba oculto no aparece, o no toma el foco | `OnliCodeWindow.openFile` → `openNote` → `NotesPanel.showNote` → `focusContent`. Si el foco falla, diferirlo con `SwingUtilities.invokeLater` |
| US-017 | El archivo de código abierto sigue igual | Cambia de contenido o queda marcado como modificado | `openNote` no llama a `showFile` ni a `saveActiveFile` |
| US-017 | Un `.md` de una subcarpeta de `notes/` va al editor de código | Va al panel de Notas | `NotesStore.isNote` (cubierto por prueba headless) |
| US-017 | Al abrir el proyecto, si la última nota era `notes.md`, carga `Main.java` | No carga nada, o carga otro archivo | `OnliCodeWindow.restoreState`, `saveState` (`lastActive`) |
| US-011 | Menú «+» de plantillas, con ratón y con teclado | Posición o foco del menú | `NewNoteMenu`, `NotesPanel.newNoteRequested` |
| US-013 | Resaltado de sintaxis en pantalla, claro y oscuro | Colores poco legibles, o retraso al pintar | `MarkdownStyler.apply`, `highlightTimer` |
| US-014 | Barra de formato con ratón y teclado; foco visible en cada botón | Un botón sin foco visible, o un clic que no aplica la acción | `FormatBar.FormatButton`, `NotesPanel.format` |
| US-015 | Ctrl+F y Ctrl+H con el foco en Notas; Esc cierra la barra | El atajo llega a la ventana en vez de a Notas | `NotesPanel.openFind`, `Dialogs.onKey` con `WHEN_ANCESTOR_OF_FOCUSED_COMPONENT` |
| US-016 | Barra de estado legible en claro y oscuro, y sin cortes a 780 px | El texto se corta; «Guardando…» es tan breve que no se ve | `NotesStatusBar`, `NotesPanel.saveTab` |

[/PRD]
