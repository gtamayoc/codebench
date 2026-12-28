[PRD]
# PRD de simplificación del modo Leet

**Estado al 11 de diciembre de 2026.** Implementación completada. La validación de escritorio del 11 de diciembre de 2026 pasó con 269 comprobaciones. Queda pendiente solo la revisión física con ratón y teclado (ver «Estado de implementación»). Consultar [el inventario](leet-inventario-validacion.md) para la distribución aprobada.

## Resumen

Simplificar el recorrido completo de Leet en CodeBench Desktop, desde abrir un problema hasta probar la solución, interpretar resultados y retomar una sesión. La barra superior ya combina ejecución, comparación, copia y accesos a paneles. OnliCode servirá como referencia de organización. La prioridad y ubicación de los controles de Leet se decidirán tras revisar su inventario y una propuesta de distribución.

## Objetivos

- Reducir los controles visibles en la vista inicial respecto a la línea base.
- Mantener localizables todas las funciones existentes y conservar los atajos y datos guardados.
- Mantener los recorridos habituales dentro del espacio de trabajo de Leet, incluida la ventana mínima de 820 × 540.

## Quality Gates

Desde la raíz del repositorio, ejecutar este bloque de PowerShell en cada historia, incluido el inventario. Cada comando debe terminar con código de salida 0.

```powershell
$fuentes = Get-ChildItem .\src -Recurse -Filter *.java
$pruebas = Get-ChildItem .\tools -Filter '*Check.java'
javac --release 11 -encoding UTF-8 -cp 'lib/*' -d build/verify $fuentes.FullName $pruebas.FullName
$classpath = 'build/verify;assets;lib/*'
java '-Djava.awt.headless=true' -cp $classpath EditorUndoCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesScrollCheck
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesWorkspaceCheck tabs
java '-Djava.awt.headless=true' -cp $classpath codebench.ui.NotesWorkspaceCheck tree
java '-Djava.awt.headless=true' -cp $classpath LeetWorkspaceCheck
```

Para cada historia con cambios visuales, abrir la aplicación de escritorio en Windows y verificar los controles tocados con una sesión nueva y otra guardada antes del cambio. Usar datos de prueba y comprobar foco, legibilidad y acceso por ratón y teclado en una ventana de tamaño habitual y a 820 × 540.

## User Stories

### US-001 — Inventariar el recorrido y acordar qué queda visible

**Descripción.** Como usuario de Leet, quiero revisar sus controles y recorridos antes de decidir cuáles deben quedar a la vista.

- [x] Registrar cada acción de las pantallas, barras, paneles, menús y diálogos de Leet, con su ruta, atajo, estados de disponibilidad y accesos repetidos. Identificar los controles visibles de la vista inicial y contar cada instancia interactiva.
- [x] Registrar los pasos con ratón y las rutas por teclado para crear, importar o reabrir un problema, probar un caso, probar todos, entender y repetir un fallo y retomar una sesión. Comparar la organización con OnliCode donde haya controles equivalentes.
- [x] Presentar una propuesta con la ruta futura de cada acción y el recuento previsto. Registrar la distribución que apruebe el usuario y cualquier aumento aceptado de pasos antes de comenzar las historias de interfaz.

### US-002 — Encontrar y preparar un problema

**Descripción.** Como usuario de Leet, quiero encontrar la forma de abrir un problema y llegar al editor con su contexto.

- [x] Aplicar la distribución acordada a los accesos de sesiones, creación, importación y ficha del problema. Verificar las rutas vigentes de importación y exportación recogidas en el inventario.
- [x] Verificar que una ficha con ejemplos abre el editor con su enunciado y sus casos, y que cerrar y reabrir la sesión recupera el código y los cambios guardados.

### US-003 — Probar una solución y entender el resultado

**Descripción.** Como usuario de Leet, quiero ejecutar mis casos y encontrar el diagnóstico con facilidad.

- [x] Aplicar la distribución acordada a ejecución y paneles de salida. Verificar probar el caso seleccionado, probar todos, ejecutar `main`, detener y abrir Resultados, Consola y Rendimiento.
- [x] Con un caso fallido, comprobar que se puede consultar la entrada, el valor esperado y el obtenido, y repetir ese caso. Con un error de compilación, comprobar el acceso al diagnóstico y al editor según el comportamiento de la línea base.

### US-004 — Encontrar herramientas complementarias y retomar el trabajo

**Descripción.** Como usuario de Leet, quiero encontrar las herramientas que uso con menor frecuencia y conservar el contexto al cambiar de actividad.

- [x] Aplicar la distribución acordada a las acciones complementarias del inventario, incluidas las rutas vigentes para generar casos, copiar la solución, guardar y cargar versiones, comparar, abrir ajustes y consultar ayuda.
- [x] Guardar una versión, editar el código, cargar la versión y comparar dos versiones. Cerrar y reabrir la sesión y comprobar sus casos, versiones, notas y registros de historial con los mismos datos de prueba.

## Validación general al terminar las historias

1. Repetir en Windows el recorrido desde el lanzador. Crear o importar una ficha de prueba, editar una solución, ejecutar un caso y todos, detener una ejecución, revisar un fallo, repetir el caso, comparar versiones y reabrir la sesión. Usar una sesión Java y otra Kotlin. Comprobar también la apertura y recuperación de una sesión guardada antes del cambio.
2. Contrastar todas las acciones y atajos vigentes con el inventario. Probar el recorrido con ratón y teclado, y comprobar a 820 × 540 que los controles siguen siendo accesibles y legibles. Registrar los recuentos y pasos antes y después.
3. Abrir OnliCode desde el mismo lanzador, abrir un proyecto de prueba, editar y ejecutar un archivo, recuperar el proyecto tras reabrir y comprobar el acceso a sus notas.
4. Ejecutar de nuevo los controles de calidad sobre la revisión final. Registrar escenario, resultado e incidencias. Completar la validación cuando todos los recorridos requeridos pasen y cada diferencia de navegación coincida con la propuesta aprobada.

## Requisitos funcionales

1. Cada acción operativa del inventario conserva una ruta por la interfaz. Los accesos repetidos pueden unificarse si se conserva la operación y sus estados de disponibilidad.
2. Los atajos vigentes conservan su efecto. Los flujos de ejecución conservan el caso seleccionado, las reglas de comparación, el estado de ejecución y el diagnóstico que correspondan.
3. Las sesiones existentes se abren y guardan con los formatos actuales. El cambio de panel durante la edición conserva el código, la selección del caso y el contexto que conserve la línea base.
4. Los controles reorganizados muestran una etiqueta o nombre accesible en español e inglés según el idioma activo.

## Fuera de alcance

- Cambios funcionales en OnliCode, el lanzador, el motor de ejecución, las dependencias, los formatos de datos y el empaquetado portable.
- Funciones nuevas de resolución de problemas y correcciones ajenas a la reorganización. Registrar los fallos preexistentes descubiertos durante el inventario.

## Consideraciones técnicas

- Inspeccionar `src/codebench/ui/MainWindow.java`, `LauncherWindow.java`, `SessionsDialog.java`, `ProblemDialog.java`, `ProblemPanel.java`, `TestCasesPanel.java` y `ActivityRail.java`. Consultar `OnliCodeWindow.java` como referencia.
- Reutilizar las acciones y atajos existentes y el mecanismo de traducciones `Texts`. Mantener la compatibilidad con JDK 11 y usar `tools/LeetWorkspaceCheck.java` para comprobar las regresiones que ya cubre.

## Métricas de éxito

- Menos controles interactivos visibles al abrir la misma sesión de referencia con el mismo tamaño, idioma y estado de los paneles.
- El 100 % de las acciones operativas inventariadas conserva un acceso y el 100 % de los atajos vigentes conserva su efecto en los estados comprobados.
- Los recorridos habituales definidos en US-001 requieren los mismos pasos o menos, salvo diferencias aprobadas expresamente en la propuesta.

## Estado de implementación

**Verificado sin ventana (revisión del 11 de diciembre de 2026):**

- Compilación con `javac --release 11` y los cinco comandos del bloque de calidad con código 0: EditorUndoCheck (24 comprobaciones), NotesScrollCheck, NotesWorkspaceCheck en modos tabs y tree, y LeetWorkspaceCheck (103 comprobaciones).
- US-001: inventario en `tasks/leet-inventario-validacion.md`, recuento de 43 a 33 controles visibles y distribución aprobada (opción A).
- US-002 y US-004: el formato de exportación e importación de fichas (ida y vuelta) y de versiones lo cubre `LeetWorkspaceCheck` sin ventana.
- US-003: los controles de Resultados y los parámetros tipados (reglas del motor) cubiertos por `LeetWorkspaceCheck`.

**Verificado en ventana (`LeetNavigationCheck`, 269 comprobaciones con código 0, 11 de diciembre de 2026):**

- US-002: sesión guardada antes del cambio abierta y código recuperado tras reabrir. Ficha de ejemplo creada desde Sesiones con «Crear y abrir», con un enunciado escrito antes de crear: se abre con él y con sus cuatro casos, conserva el enunciado al guardar y al reabrir, y se ejecuta. Importar una ficha con Nueva sesión → Abrir archivo reemplaza el borrador. Exportar con Opciones del problema → Exportar problema escribe un archivo que conserva el nombre de la sesión.
- US-003: Java y Kotlin. Probar caso, probar todos, detener, ejecutar main, error de compilación, caso fallido con entrada, esperado y obtenido, y repetir caso. Plegado de Detalle con reapertura. Disposición inicial del panel de Resultados tras la corrección del divisor (captura `kotlin-result.png` con la tabla de casos visible). Cambio de altura sin cambio de ancho. Caso tipado con un campo por parámetro, ejecutado con resultado aprobado en Java y Kotlin. En Kotlin, Generar casos añade casos.
- US-004: Java y Kotlin. Guardar, cargar y comparar versiones; guardado de notas y casos; reapertura; historial de ejecuciones registrado. Ajustes y Ayuda (esta con el ratón) abren y cierran. Copiar solución pone el editor completo en el portapapeles. OnliCode: abrir, ejecutar, guardar, notas y reabrir.
- Teclado: menú de acciones con Espacio, flechas y Escape; atajos Ctrl+S y F2.
- Tamaños 820 × 540 y 1140 × 720 en español e inglés (capturas de sesión guardada, nueva e inglés).

**Pendiente (no cubierto por el arnés):**

- US-004: Generar casos se verificó solo con Kotlin y la configuración por defecto.
- Validación general: revisión física con ratón y teclado, que queda como comprobación manual complementaria.
- Observación: en la ejecución anterior, `kotlin-versions.png` mostró el menú Más acciones abierto. En esta ejecución, elegir Ayuda con el ratón deja el menú cerrado (ruta 0). La captura antigua vino de un clic programático; probablemente fue un artefacto del arnés, no confirmado en uso real.

## Pregunta abierta

- Resuelta con la distribución aprobada (opción A), registrada en `tasks/leet-inventario-validacion.md`.
[/PRD]
