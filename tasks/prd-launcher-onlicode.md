[PRD]
# PRD: Launcher Principal + Modo OnliCode

## Overview

CodeBench actualmente abre directamente en modo "Leet" (sesiones de problemas tipo LeetCode). Se necesita una ventana de inicio (launcher) que permita al usuario elegir entre dos modos de trabajo: **Leet Mode** (funcionalidad existente) y **OnliCode Mode** (un entorno minimalista para pruebas generales de código). OnliCode ofrece file explorer, editor, notas editables y consola de salida — sin la complejidad de test cases, métricas ni comparaciones. Soporta Java y Python desde el inicio, diseñado para agregar más lenguajes después.

## Goals

- Ofrecer una pantalla de bienvenida clara para seleccionar el modo de trabajo
- Crear un modo OnliCode limpio y minimalista enfocado solo en escribir y probar código
- Soportar proyectos locales (dentro de workspace/) y carpetas externas en OnliCode
- Incluir file explorer con CRUD completo, editor, scratchpad de notas y consola
- Soportar Java y Python como lenguajes de ejecución, con arquitectura extensible
- Permitir navegar entre modos sin cerrar la aplicación (botón Home)

## Quality Gates

Estos comandos deben pasar para cada historia de usuario:
- `javac` sin errores en todos los archivos `.java` del proyecto (compilación limpia)
- Verificación visual: la app arranca y la funcionalidad implementada es operativa

## User Stories

### US-001: Ventana Launcher con selección de modo
**Descripción:** Como usuario, quiero ver una pantalla de inicio al abrir CodeBench que me permita elegir entre Leet Mode y OnliCode Mode, para acceder rápidamente al entorno que necesito.

**Criterios de aceptación:**
- [ ] Al iniciar la app se muestra una ventana centrada tipo splash (sin decoración del SO, estilo consistente con el tema actual)
- [ ] Se muestran dos tarjetas grandes: "Leet Mode" y "OnliCode Mode", cada una con icono representativo y descripción breve
- [ ] Al hacer clic en "Leet Mode" se abre el flujo existente (SessionsDialog → MainWindow)
- [ ] Al hacer clic en "OnliCode Mode" se abre el diálogo de selección de proyecto OnliCode (US-002)
- [ ] La ventana launcher reemplaza el punto de entrada actual sin romper el flujo existente de sesiones
- [ ] El launcher respeta el idioma configurado (i18n) y el tema visual (Theme)

### US-002: Selector de proyecto OnliCode
**Descripción:** Como usuario, quiero poder crear un proyecto local nuevo o abrir una carpeta existente al entrar en modo OnliCode, para organizar mi código de pruebas.

**Criterios de aceptación:**
- [ ] Al seleccionar OnliCode en el launcher, se muestra un diálogo con dos opciones: "Nuevo proyecto local" y "Abrir carpeta existente"
- [ ] "Nuevo proyecto local" pide un nombre y crea una carpeta en `workspace/onlicode-projects/{nombre}/` con un archivo inicial (ej. `Main.java`)
- [ ] "Abrir carpeta existente" abre un JFileChooser para seleccionar cualquier directorio del sistema
- [ ] Se muestra una lista de proyectos locales recientes para acceso rápido
- [ ] El estado del proyecto seleccionado se persiste en `workspace/onlicode-state.json` para reabrirlo la próxima vez
- [ ] Si existe un proyecto previo, se ofrece reabrirlo directamente

### US-003: Layout principal del modo OnliCode
**Descripción:** Como usuario, quiero un entorno minimalista con file explorer, editor, zona de notas y consola de salida, para escribir y probar código sin distracciones.

**Criterios de aceptación:**
- [ ] La ventana OnliCode tiene 4 áreas principales: file explorer (izquierda), editor (centro), notas (derecha o inferior), consola de salida (inferior)
- [ ] El layout usa JSplitPane para que el usuario pueda redimensionar cada área
- [ ] El activity rail de la izquierda muestra solo los iconos relevantes: Explorer, Notas y un botón Home
- [ ] El editor reutiliza el componente CodeEditor existente con syntax highlighting
- [ ] La barra de estado inferior muestra el archivo actual, lenguaje detectado y estado de ejecución
- [ ] El aspecto general es limpio: sin paneles de test cases, métricas, ni comparaciones

### US-004: File Explorer con CRUD completo
**Descripción:** Como usuario, quiero navegar la estructura de archivos de mi proyecto y crear, renombrar o eliminar archivos y carpetas desde el explorer.

**Criterios de aceptación:**
- [ ] El file explorer muestra el árbol de directorios del proyecto seleccionado usando JTree
- [ ] Al hacer clic en un archivo se abre en el editor
- [ ] Clic derecho muestra un menú contextual con opciones: Nuevo archivo, Nueva carpeta, Renombrar, Eliminar
- [ ] "Nuevo archivo" pide nombre y lo crea en el directorio seleccionado (o raíz si no hay selección)
- [ ] "Nueva carpeta" pide nombre y la crea en el directorio seleccionado
- [ ] "Renombrar" permite cambiar el nombre del archivo/carpeta seleccionado
- [ ] "Eliminar" pide confirmación antes de borrar (archivos van directo, carpetas solo si están vacías o con confirmación adicional)
- [ ] El árbol se actualiza automáticamente tras cada operación CRUD
- [ ] Se detecta el tipo de archivo por extensión para mostrar icono apropiado (.java, .py, .txt, etc.)

### US-005: Scratchpad de notas editable
**Descripción:** Como usuario, quiero un área de notas editable que se guarde con el proyecto, para anotar ideas, pseudocódigo o instrucciones mientras codifico.

**Criterios de aceptación:**
- [ ] El panel de notas es un JTextArea editable con fuente monoespaciada
- [ ] Las notas se guardan automáticamente en `{proyecto}/notes.md` al hacer cambios (con debounce similar al editor, ~700ms)
- [ ] Si el archivo `notes.md` existe al abrir el proyecto, se carga su contenido
- [ ] Si no existe, el área muestra un placeholder: "Escribe tus notas aquí..."
- [ ] El panel de notas es accesible desde el activity rail con un icono dedicado

### US-006: Consola de salida y ejecución de código
**Descripción:** Como usuario, quiero ejecutar mi código y ver la salida en una consola integrada, para probar rápidamente mis programas.

**Criterios de aceptación:**
- [ ] La consola de salida muestra stdout y stderr de la última ejecución
- [ ] Un botón "Run" (o Ctrl+Enter) ejecuta el archivo activo en el editor
- [ ] Para archivos `.java`: compila con `javac` y ejecuta con `java`, reutilizando la infraestructura de CodeRunner/Compiler existente
- [ ] Para archivos `.py`: ejecuta con el intérprete Python del sistema (`python` o `python3`)
- [ ] El lenguaje se detecta automáticamente por la extensión del archivo
- [ ] Se muestra el tiempo de ejecución al finalizar
- [ ] Un botón "Clear" limpia la consola
- [ ] Si la ejecución está en curso, el botón "Run" cambia a "Stop" para cancelar el proceso

### US-007: Selector de lenguaje y detección automática
**Descripción:** Como usuario, quiero que el sistema detecte el lenguaje del archivo activo y permita ejecutarlo con el runtime correcto.

**Criterios de aceptación:**
- [ ] Se crea un enum o registro de lenguajes soportados con: nombre, extensiones, comando de compilación (si aplica) y comando de ejecución
- [ ] Java: detecta `.java`, compila con `javac`, ejecuta con `java`
- [ ] Python: detecta `.py`, ejecuta con `python3` (o `python` en Windows)
- [ ] El lenguaje activo se muestra en la barra de estado
- [ ] Si no se encuentra el runtime necesario (ej. python no instalado), se muestra un mensaje claro en la consola
- [ ] La arquitectura permite agregar nuevos lenguajes añadiendo una entrada al registro sin modificar el flujo de ejecución

### US-008: Botón Home para volver al launcher
**Descripción:** Como usuario, quiero poder volver a la pantalla de inicio desde cualquier modo para cambiar de modo de trabajo sin cerrar la aplicación.

**Criterios de aceptación:**
- [ ] El activity rail (tanto en Leet como en OnliCode) incluye un botón "Home" en la parte superior
- [ ] Al hacer clic en Home se guarda el estado actual (sesión o proyecto) automáticamente
- [ ] Se cierra la ventana del modo actual y se reabre el launcher
- [ ] El launcher recuerda el último modo usado y lo resalta visualmente
- [ ] La transición es fluida: no hay parpadeo ni ventanas intermedias visibles

### US-009: Persistencia de estado OnliCode
**Descripción:** Como usuario, quiero que mi proyecto OnliCode recuerde qué archivos tenía abiertos y mis notas, para continuar donde lo dejé.

**Criterios de aceptación:**
- [ ] Al cerrar el modo OnliCode (por Home o cierre de app) se guarda en `workspace/onlicode-state.json`: ruta del proyecto, archivo activo, posición del cursor, contenido de notas si está modificado
- [ ] Al reabrir el mismo proyecto, se restaura el archivo activo y la posición del cursor
- [ ] La lista de proyectos recientes se mantiene (máximo 10 entradas) para acceso rápido desde US-002
- [ ] Si el proyecto ya no existe en disco, se marca como no disponible en la lista reciente

## Functional Requirements

- FR-1: El punto de entrada `Main.java` debe mostrar el launcher antes de cualquier otro diálogo
- FR-2: El launcher debe ser una ventana sin decoración del SO (undecorated), consistente con MainWindow
- FR-3: El modo OnliCode debe ser una ventana independiente (`OnliCodeWindow extends JFrame`) separada de MainWindow
- FR-4: El file explorer debe usar `java.nio.file` para operaciones de filesystem (no `java.io.File`)
- FR-5: La ejecución de Python debe usar `ProcessBuilder` igual que la ejecución de Java existente
- FR-6: La detección de runtime de Python debe buscar `python3` y luego `python` en el PATH del sistema
- FR-7: Los textos de UI deben estar en el sistema i18n existente (`Texts.java`, `Messages.java`, `Messages_en.java`)
- FR-8: Todos los componentes nuevos deben usar los colores y fuentes definidos en `Theme.java`
- FR-9: El guardado automático de notas debe usar debounce con `javax.swing.Timer` (patrón existente en MainWindow)
- FR-10: No se deben agregar dependencias externas; todo con la librería estándar de Java 11+

## Non-Goals (Out of Scope)

- Tabs múltiples en el editor (un archivo a la vez es suficiente para esta versión)
- Terminal interactiva integrada (la consola es solo de salida, no acepta input del usuario)
- Soporte de proyectos con build systems (Maven, Gradle); solo compilación directa
- Debugging step-by-step (breakpoints, watches, etc.)
- Integración con git desde el modo OnliCode
- Auto-completado o IntelliSense en el editor
- Soporte de lenguajes más allá de Java y Python en esta iteración
- Temas claros (solo dark theme, consistente con el diseño actual)

## Technical Considerations

- Reutilizar `CodeEditor`, `Theme`, `Card`, `ActionButton`, `ActivityRail` y otros componentes UI existentes
- El `ProcessRunner` existente puede extenderse para soportar ejecución de Python
- La clase `Language` enum existente maneja Java; extenderla o crear un registro separado para OnliCode que incluya Python
- El patrón de persistencia JSON existente (`Json.java`, `SessionStore`) sirve de base para `OnliCodeState`
- El file explorer JTree necesita un `TreeModel` personalizado basado en `java.nio.file.Path`
- Considerar usar `WatchService` para detectar cambios externos en el filesystem (futuro, no requerido ahora)

## Success Metrics

- El launcher se muestra correctamente al iniciar la app y permite navegar a ambos modos
- El modo OnliCode abre proyectos locales y carpetas externas sin errores
- Se pueden crear, renombrar y eliminar archivos desde el explorer
- El código Java y Python se ejecuta correctamente desde la consola
- Las notas se guardan y restauran entre sesiones
- El botón Home permite cambiar de modo sin reiniciar la app
- No hay regresiones en el modo Leet existente

## Open Questions

- ¿Se debería permitir input del usuario en la consola (stdin) en una versión futura?
- ¿Los proyectos locales OnliCode deberían tener templates iniciales por lenguaje (ej. `main.py` para Python)?
- ¿Se necesitará importar/exportar proyectos OnliCode como ZIP?
[/PRD]
