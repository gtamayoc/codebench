# Instrucciones de uso

CodeBench Desktop sirve para escribir, ejecutar y medir soluciones de algoritmos en Java (y Kotlin) en su propio equipo, sin Internet.

## Versión Rust (un solo `.exe`)

`CodeBench.exe`, compilado desde `app/`, hace lo mismo que la versión Java con estas diferencias:

- Se copia a cualquier carpeta y se abre: no extrae nada ni necesita `lib\`. Necesita WebView2 (incluido en Windows 10 y 11 actualizados); si falta, lo dice al abrir.
- Sus `workspace`, `logs` y `runs` quedan junto al `.exe` (o en `%LOCALAPPDATA%\CodeBench\data` si la carpeta es de solo lectura). Son los mismos datos que usa la versión Java: copie `workspace` junto al `.exe` para seguir donde estaba. No use las dos a la vez sobre los mismos datos.
- Para Kotlin necesita `kotlinc` instalado (en el `PATH` o en `KOTLIN_HOME`); para Java, un JDK; para Python, Python 3.
- El tamaño de letra, la tabulación y el ajuste de línea de Ajustes se aplican. No hay selector de tema.

Las secciones de «Requisitos» y «Abrir la aplicación» que siguen son de la versión Java; el resto vale para las dos.

## Requisitos

- Windows 10 u 11.
- **JDK 11 o superior** con `javac`. El lanzador lo busca primero en el `PATH` y después en `JAVA_HOME`. Si está en otra carpeta, use el botón **+ JDK** de la barra del editor para añadirla.
- Para Kotlin, además, **JDK 17 o superior**. La aplicación lo elige sola entre los JDK instalados; si no hay ninguno, Kotlin no aparece en la lista de lenguajes. Añádalo con el botón **+ JDK** si está en otra carpeta.
- Carpeta `lib\` completa (driver de SQLite y compilador de Kotlin). Se descarga una vez con `tools\restore-lib.ps1`, que necesita Maven.

## Abrir la aplicación

1. Haga doble clic en `CodeBench.bat`. Puede estar en cualquier carpeta; la aplicación se encuentra por su propia ubicación.
2. La primera vez, el lanzador compila la aplicación (tarda varios minutos) y la abre. Necesita lo indicado en `app\README.md`; después solo vuelve a compilar si cambia el código.
3. El lanzador deja `CodeBench.exe` junto a `CodeBench.bat` y lo abre: sus datos son los de la carpeta `workspace` del proyecto. Ese `.exe` se puede copiar solo a cualquier otra carpeta.
4. Si falta algo, el lanzador muestra el motivo en una ventana de consola y espera a que pulse una tecla.
5. `CodeBench.bat java` abre la versión Java anterior. Comparte los mismos datos, así que no conviene tener las dos abiertas a la vez.

### Versión portable

Para usar CodeBench sin la carpeta del proyecto, ejecute `CodeBench.bat export`. Se genera `export\CodeBench.exe`, un único archivo que puede copiar a cualquier carpeta; sus `workspace`, `logs` y `runs` quedan junto a él. Para compilar código Java o Kotlin sigue haciendo falta un JDK instalado. El portable de la versión Java anterior se genera con `CodeBench.bat export java` en `export\java\CodeBench.exe`.

## Escribir y ejecutar una solución

- El código del editor debe tener una clase llamada **`Solution`** con el método que indique el campo **Método** de la tabla de casos (por defecto, `canMakeArithmeticProgression`).
- **Probar caso** (Ctrl+Enter) compila y ejecuta solo el caso seleccionado en la tabla.
- **Ejecutar main**, en el menú **⋯**, ejecuta el método `main` de `Solution` y muestra el estado, el tiempo de compilación, el de ejecución, la memoria y la salida.
- Mientras algo se ejecuta, el botón **Probar caso** pasa a ser **Detener** (Ctrl+F2). El código del editor se puede seguir editando.
- Los errores de compilación se subrayan en el editor, con un punto rojo en el margen. Al pasar el cursor por la línea aparece el mensaje. En la consola, los textos como `Solution.java:6` son enlaces que llevan a esa línea.
- El lenguaje (Java o Kotlin) y el JDK se eligen en la barra superior. Cada sesión recuerda su elección.

## Probar varios casos

- En **Casos de prueba** hay una fila por caso: nombre, entrada (en la sintaxis del lenguaje) y resultado esperado.
- **Ejecutar todos** (Ctrl+Shift+Enter) ejecuta cada caso en su propio proceso y marca aprobado o fallido.
- El resultado aparece **una sola vez**, completo, en la **franja de resultados** sobre la tabla de casos (por ejemplo, «Solo el caso «Case 1»: 1 de 1 casos locales aprobados»). El indicador del panel lateral solo muestra un icono y un estado breve (Compilando, Aprobado, Falló, Detenido), y la barra inferior vuelve a **Listo**; solo muestra mensajes de la sesión, como el guardado, el JDK o el idioma. Un error de compilación muestra su primer mensaje en la franja y el detalle en la **Consola**.
- **Generar** crea casos aleatorios (arrays ordenados, invertidos, repetidos, con signos mixtos o valores extremos). Eliga la semilla, los límites y una versión de referencia: el resultado esperado sale de ejecutar esa versión. La semilla queda en el nombre de cada caso para reproducir un fallo; para reproducirlo, use la misma semilla y los mismos límites.

## Problema

- El panel **Problema** tiene las pestañas **Enunciado**, **Restricciones**, **Notas** y **Firma** en una sola fila. **Vista previa** es un botón dentro de Enunciado, Restricciones y Notas: muestra ese texto con formato Markdown y un segundo clic vuelve a escribir.
- El pie del editor muestra el estado de la última compilación, el botón de errores (cuando los hay) y la posición del cursor (**Ln**, **Col**).

## Medir y comparar

- **Rendimiento** (panel inferior): tiempo de compilación y de ejecución, memoria, heap y CPU de cada ejecución.
- Para medir una solución con repeticiones, use **Comparar** (Ctrl+Shift+C) con las versiones guardadas: muestra la mediana, el mínimo, el máximo y la desviación estándar, y cuántos casos pasa cada versión.
- Las mediciones son locales. No son equivalentes exactos a las de LeetCode.

## Versiones y sesiones

- **Guardar versión** guarda una copia del código; **Cargar** la recupera. Tras cargarla, **Deshacer** en el aviso devuelve el código anterior.
- **Sesiones** abre la lista de problemas guardados. **Cerrar sesión** guarda y vuelve a la lista.
- Todo se guarda solo, mientras escribe. Cerrar y reabrir la aplicación recupera el trabajo.

## Paneles

Los paneles **Casos de prueba**, **Resultados**, **Consola** y **Rendimiento** de Leet se muestran u ocultan con sus interruptores de la barra. Ocultos por defecto, para que el editor quede libre. Las **Notas** son de OnliCode (secciones siguientes).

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

## Ayuda, idioma y privacidad

- **F1** abre la ayuda, que funciona sin Internet. Busque en el cuadro **Buscar**: ignora mayúsculas y acentos.
- **Ajustes** cambia el idioma de la interfaz (se aplica al reiniciar), muestra la lista de atajos y da acceso a la ventana **Ayuda** y a **Privacidad**.

## Atajos principales

| Tecla | Acción |
|---|---|
| Ctrl+Enter | Probar el caso seleccionado (en OnliCode, ejecutar el archivo) |
| Ctrl+Shift+Enter | Ejecutar todos los casos |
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

- El tiempo máximo de ejecución (5 s) y el de compilación (60 s) son fijos; no se pueden cambiar desde la interfaz.
- La interfaz está en español e inglés, pero la ayuda está solo en español.
- Solo se generan casos para argumentos de tipo `int[]`.
- Ejecutar código de terceros supone un riesgo: lea [`SEGURIDAD.md`](SEGURIDAD.md).
