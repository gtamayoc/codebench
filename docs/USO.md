# Instrucciones de uso

CodeBench Desktop sirve para escribir, ejecutar y medir soluciones de algoritmos en Java y Kotlin, y para trabajar con proyectos de Java y Python, en su propio equipo y sin Internet.

## Requisitos

- Windows 10 u 11 con **WebView2**, incluido en los equipos actualizados. Si falta, la aplicación lo dice al abrir.
- **JDK 11 o superior** con `javac`, para Java. Se busca en el `PATH` y en `JAVA_HOME`. Si está en otra carpeta, use el botón **+ JDK** de la barra inferior de Leet para añadirla.
- Para Kotlin, además, **`kotlinc`** (en el `PATH` o en `KOTLIN_HOME`) y un **JDK 17 o superior**. La aplicación elige ese JDK sola entre los instalados; si no hay ninguno, Kotlin no aparece en la lista de lenguajes.
- **Python 3** en el `PATH`, solo para ejecutar Python en OnliCode.

## Abrir la aplicación

`CodeBench.exe` es un único archivo: se copia a cualquier carpeta y se abre. No instala ni extrae nada.

Desde la carpeta del proyecto:

1. Haga doble clic en `CodeBench.bat`. Puede estar en cualquier carpeta; la aplicación se encuentra por su propia ubicación.
2. La primera vez, el lanzador compila la aplicación (tarda varios minutos) y la abre. Necesita lo indicado en `app\README.md`; después solo vuelve a compilar si cambia el código.
3. El lanzador deja `CodeBench.exe` junto a `CodeBench.bat` y lo abre.
4. Si falta algo, muestra el motivo en una ventana de consola y espera a que pulse una tecla.

`CodeBench.bat export` genera `export\CodeBench.exe`, listo para copiar a otro equipo.

### Sus datos

Las carpetas `workspace` y `logs` quedan junto al `.exe`, o en `%LOCALAPPDATA%\CodeBench\data` si la carpeta es de solo lectura. Para seguir en otro sitio, copie `workspace` junto al `.exe` con la aplicación cerrada. Los datos de versiones anteriores de CodeBench se abren igual. [`SEGURIDAD.md`](SEGURIDAD.md) detalla qué hay en cada carpeta.

## Leet: escribir y probar una solución

- El código del editor debe tener una clase llamada **`Solution`** con el método que indique la **firma** del problema.
- **Ejecutar** (Ctrl+Enter) prueba sus casos, los de la pestaña **Casos de prueba**.
- **Enviar** (Ctrl+Shift+Enter) prueba la solución con los casos juez y da un veredicto.
- **Ejecutar main**, en el menú **⋯**, ejecuta el método `main` de `Solution`. Su salida va a la **Consola**, y sus tiempos y memoria, a **Rendimiento**.
- Mientras algo se ejecuta, el botón que lo empezó pasa a ser **Detener** (Ctrl+F2). El código se puede seguir editando.
- Los errores de compilación se subrayan en el editor, con una marca en el margen. **Ir a la línea** lleva al primero.
- El lenguaje (Java o Kotlin) y el JDK se eligen en la barra inferior. Cada sesión recuerda su elección.

### Casos de prueba

- Hay una pestaña por caso, con un campo por parámetro si el caso es de **Datos tipados** (necesita la firma del problema). Si no, la entrada es una expresión del lenguaje.
- El botón **+** añade un caso, y **⋯** permite probar solo ese, duplicarlo, cambiarle el nombre o eliminarlo.
- Si deja **Esperado** vacío, se usa la respuesta de la solución de referencia. Sin referencia se muestra lo obtenido, sin contarlo como fallo.
- **Generar casos propios…**, en el menú **⋯**, crea casos aleatorios para firmas con enteros y arreglos de enteros. Elija la semilla, los límites y una versión de referencia: el esperado sale de ejecutar esa versión. La misma semilla con los mismos límites da los mismos casos. Con otras firmas la opción está desactivada y dice por qué.

### Enviar y el juez

LeetCode no publica sus casos ocultos, así que CodeBench los crea en su equipo. **Preparar juez…**, en el menú **⋯**, pide los límites de cada parámetro y una solución de referencia correcta, y crea los casos (145 si no cambia la cantidad). El veredicto es el de esos casos, no el de LeetCode. La ayuda (F1), tema «Leet: resultados y paneles», explica cada paso y cada veredicto.

### Problema y envíos

- La pestaña **Enunciado** muestra el problema con formato. **Editar** abre la ficha: enunciado, restricciones, notas y firma.
- La pestaña **Envíos** guarda los 50 últimos de cada problema y permite cargar su código en el editor.
- **Exportar problema** y **Abrir original** están en el menú **⋯**.

### Versiones, comparación y sesiones

- **Versiones…**, en el menú **⋯**, guarda una copia del código o carga una anterior. Tras cargarla, **Deshacer** en el aviso devuelve el código que había.
- **Comparar versiones…** (Ctrl+Shift+C) ejecuta cinco veces cada versión y muestra la mediana, el mínimo, el máximo y la desviación estándar, y cuántos casos pasa. Las mediciones son locales: no equivalen a las de LeetCode.
- **Sesiones** abre la lista de problemas guardados. Todo se guarda solo, mientras escribe; cerrar y reabrir la aplicación recupera el trabajo.

## OnliCode

- **Al abrir.** Un proyecto sin preferencias guardadas abre solo con el **Explorador** y el **Editor**. La **Consola** aparece al ejecutar y las **Notas** al abrir una nota desde el explorador.
- **Paneles por proyecto.** Los botones de la barra lateral (Explorador, Notas y Consola) muestran u ocultan cada panel. Cada proyecto recuerda los suyos, la barra de formato de Notas y si se muestran los archivos generados.
- **Atajos de panel.** **Ctrl+B** muestra u oculta el Explorador, **Ctrl+J** la Consola y **Ctrl+Shift+N** las Notas. Valen con el foco en cualquier panel y el tooltip de cada botón de la barra lateral indica su tecla.
- **Explorador.** El nombre del proyecto es la raíz del árbol. Se ocultan los archivos que genera la ejecución: `*.class`, `*.pyc` y las carpetas `__pycache__`. Siguen en el disco. El botón derecho del árbol tiene **Mostrar archivos generados** para verlos. Al eliminar una carpeta con archivos generados ocultos, la confirmación indica cuántos se borrarán con ella.
- **Guardado.** El punto junto al nombre del archivo indica cambios sin guardar. **Guardado** aparece dos segundos después de guardar y se va; **Error al guardar** permanece hasta que se resuelve.

## Notas

El panel **Notas** está en la parte inferior, a la izquierda de la consola, y empieza oculto. Su botón de la barra lateral (o **Ctrl+Shift+N**) lo muestra u oculta. Tiene dos filas: la de pestañas, con los modos y el botón **⋯** a la derecha, y la barra de estado al pie.

- **Documentos.** `notes.md`, en la raíz del proyecto, es la nota principal: es siempre la primera pestaña y no se puede cerrar. Las demás son los `.md` de la carpeta `notes/`; su **×** cierra la pestaña sin borrar el archivo. Un `.md` en una subcarpeta de `notes/` no es una nota: se abre en el editor de código.
- **Nueva nota.** El botón **+** de la franja de pestañas crea una nota desde una plantilla: **Nota rápida**, **Documentación técnica**, **Apuntes** o **En blanco**. Se guarda en `notes/` y no modifica `notes.md`.
- **Modos.** **Editar** muestra solo el texto; **Dividida**, el texto y la vista a la vez; **Vista previa**, solo la vista. Ctrl+S guarda y, si estaba en Edición con contenido, pasa a la Vista previa. Un doble clic en la vista, fuera de enlaces y casillas, vuelve a Edición.
- **Abrir desde el explorador.** Un `notes.md` o un `notes/*.md` abierto desde el explorador se muestra en este panel y no en el editor de código.
- **Guardado.** Todo se guarda solo, 0,7 segundos después de dejar de escribir. La barra de estado, al pie del panel, muestra las palabras, los caracteres y el estado: **Guardado hh:mm**, **Sin guardar**, **Guardando…** o **Error al guardar**. Si un guardado falla, el texto se queda en el panel y no se pierde.
- **Barra de formato.** Empieza oculta la primera vez que se abre un proyecto y se activa en **⋯ → Barra de formato**; después queda como se dejó, para cada proyecto. Con ella visible, el panel suma una fila encima del editor, en Edición y Dividida. **H** cambia el encabezado entre `#`, `##`, `###` y ninguno; **B** pone negrita; **I**, cursiva; **S**, tachado. Después están el código en línea, la lista, la lista de tareas, el enlace, la cita, la tabla y el bloque de código. Sin texto seleccionado, cada botón escribe un texto de ejemplo seleccionado para que lo sustituya. Cada acción se deshace con un Ctrl+Z.
- **Buscar y reemplazar.** Ctrl+F busca en la nota y Ctrl+H, además, reemplaza. La búsqueda no distingue mayúsculas y Esc cierra la barra. **Reemplazar todo** se deshace con un solo Ctrl+Z.
- **Markdown admitido.** Títulos de `#` a `######`; **negrita**, *cursiva*, ~~tachado~~ y `código en línea`; listas con `-`, `*` o `1.`, anidadas con sangría; listas de tareas `- [ ]` y `- [x]`; citas con `>`; líneas horizontales con `---`; bloques de código entre tres acentos graves; tablas con barras verticales; y enlaces `[texto](https://...)`, solo con `http://` o `https://`. Las imágenes no se muestran, y el HTML que escriba se ve como texto.
- **Casillas.** En la Vista previa, un clic en `[ ]` o `[x]` marca o desmarca esa tarea. Solo cambia su línea del texto, y el cambio pasa por el autoguardado.
- **Fondo claro y letras.** El botón **⋯**, a la derecha de las pestañas, abre **Opciones de notas**, que también tiene **Barra de formato**. **Fondo claro** cambia los colores del contenido de las notas, no los de la aplicación. **Letra del editor** y **Letra de la vista** eligen la tipografía de la Edición y de la Vista previa. Estas preferencias valen para todos los proyectos.

## Ayuda, ajustes y privacidad

- **F1** abre la ayuda, que funciona sin Internet. Busque en el cuadro **Buscar**: ignora mayúsculas y acentos.
- **Ajustes** cambia el idioma de la interfaz (se aplica al reiniciar), el tamaño de letra, la tabulación y el ajuste de línea del editor, y las carpetas de JDK. También muestra la lista de atajos y da acceso a **Ayuda** y a **Privacidad**.

## Atajos principales

| Tecla | Acción |
|---|---|
| Ctrl+Enter | Ejecutar: probar sus casos (en OnliCode, ejecutar el archivo) |
| Ctrl+Shift+Enter | Enviar la solución a los casos juez |
| Ctrl+F2 | Detener la ejecución |
| Ctrl+S | Guardar ahora |
| Ctrl+F | Buscar en el código |
| Ctrl+L | Vaciar la consola |
| Ctrl+Shift+C | Comparar versiones |
| F1 | Abrir la ayuda |
| Ctrl+B | Mostrar u ocultar el Explorador (OnliCode) |
| Ctrl+J | Mostrar u ocultar la Consola (OnliCode) |
| Ctrl+Shift+N | Mostrar u ocultar las Notas (OnliCode) |

La lista completa está en la ayuda (F1) y en Ajustes.

## Límites conocidos

- El tiempo máximo de un caso propio (5 s), el de un archivo de OnliCode (30 s) y el de compilación (60 s) son fijos. El de los casos juez se cambia en «Preparar juez».
- La interfaz está en español e inglés, pero la ayuda está solo en español.
- Los programas no pueden leer del teclado: no hay entrada en la consola.
- Ejecutar código de terceros supone un riesgo: lea [`SEGURIDAD.md`](SEGURIDAD.md).
