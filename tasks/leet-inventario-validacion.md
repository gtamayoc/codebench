# Inventario y validación de la simplificación de Leet

**Estado.** Implementación completada. Validación de escritorio del 11 de diciembre de 2026: `LeetNavigationCheck` completó 269 comprobaciones con código 0. Queda fuera del arnés solo la revisión física con ratón y teclado.

## Distribución acordada

El usuario aprobó la opción A durante la implementación. Probar caso y Ejecutar todos quedan en la barra principal. Resultados, Consola y Rendimiento se sitúan sobre la salida. Las versiones se reúnen en el lateral. Ejecutar main y Copiar solución pasan a Más acciones. Abrir original y Exportar problema pasan a Opciones del problema.

OnliCode aporta la organización de cabecera, barra lateral y editor. La ejecución por casos, la ficha y las versiones determinan la distribución propia de Leet. Se utilizan los componentes y colores de Theme, con el editor como área principal y el azul para la acción de ejecución y la selección.

## Inventario de accesos

Las rutas parten del espacio de trabajo de Leet, salvo las que indican el lanzador. La disponibilidad conserva las condiciones de la operación subyacente.

| Acción o grupo de controles | Acceso final | Disponibilidad y teclado |
| --- | --- | --- |
| Entrar a Leet o OnliCode | Tarjetas del lanzador | Flechas, Enter y Espacio |
| Abrir una sesión | Sesiones, lista, Abrir | Se bloquea el cambio durante una ejecución. Enter o doble clic sobre la sesión |
| Crear una sesión | Sesiones, Nueva sesión | Abre la ficha de preparación |
| Borrar una sesión | Sesiones, Eliminar | Requiere selección y confirmación. Supr en la lista |
| Crear en blanco o usar un ejemplo | Nueva sesión, En blanco o Ejemplo de práctica | Acciones de la ficha |
| Importar archivo | Nueva sesión, Abrir archivo | Selector de archivo y validación del formato |
| Pegar enunciado | Nueva sesión, Pegar texto | Añade el contenido del portapapeles |
| Abrir desde URL o enlace de LeetCode | Nueva sesión, campo de enlace y cargar | Validación de URL, Detener durante descarga, Reintentar tras fallo |
| Revisar y crear el problema | Ficha, Crear y abrir | Conserva el borrador y sus ejemplos. Cancelar o Escape cierra la ficha |
| Título y enlace original | Panel Problema | Campos editables con autoguardado |
| Enunciado, restricciones, notas y firma | Pestañas del panel Problema | Edición, validación de firma y vista previa |
| Vista previa de las notas | Pestaña Notas, Vista previa | Alterna edición y lectura |
| Probar un ejemplo del enunciado | Selector de ejemplos y Probar ejemplo | Requiere ejemplos marcados |
| Abrir página original | Opciones del problema, Abrir original | Requiere enlace de origen |
| Exportar ficha | Opciones del problema, Exportar problema | Revisión del contenido y selector de destino |
| Mostrar u ocultar problema | Icono Problema del lateral | Unifica el acceso del lateral y el antiguo botón Enunciado |
| Buscar en el editor | Lupa del lateral | Ctrl+F y Ctrl+Shift+F |
| Volver al editor | Clic o recorrido de foco hasta el editor | Elimina el botón Editor que repetía el acceso al área de edición |
| Probar caso seleccionado | Barra principal, Probar caso | Requiere selección. Ctrl+Enter |
| Probar todos | Barra principal, Ejecutar todos | Disponible al terminar la ejecución activa. Ctrl+Shift+Enter |
| Detener | El botón principal cambia a Detener | Ctrl+F2. Se bloquea mientras termina la cancelación |
| Ejecutar main | Más acciones, Ejecutar main | Se deshabilita durante una ejecución |
| Copiar solución | Más acciones, Copiar solución | Copia el contenido actual del editor |
| Mostrar u ocultar salida | Pestañas Resultados, Consola y Rendimiento | Las pestañas quedan accesibles al plegar el contenido |
| Método y tabla de casos | Resultados | Editar método y seleccionar o editar filas |
| Añadir y eliminar casos | Resultados, Añadir o Eliminar | Eliminar requiere selección. Supr en la tabla |
| Generar casos | Resultados, Generar | Conserva semilla, cantidad, límites, tipos de generación y referencia. Se bloquea durante ejecución |
| Entrada, esperado y obtenido | Detalle del caso | Entrada y esperado editables. Obtenido de lectura |
| Datos tipados, parámetros y ejemplo | Detalle del caso | Datos tipados requiere firma o un caso tipado existente |
| Repetir caso | Detalle, Repetir caso | Requiere selección y ejecución inactiva |
| Plegar detalle | Casilla Detalle | El control permanece visible para volver a abrirlo |
| Diagnóstico de compilación | Franja de resultados, Consola y estado del editor | Enlaces de consola y acceso al primer error |
| Limpiar salida | Consola o Resultados | Ctrl+L, con las condiciones existentes de ejecución |
| Versiones | Icono Versiones del lateral | Lista con nombre y fecha |
| Guardar versión | Versiones, Guardar versión | Guarda el código actual |
| Cargar versión | Versiones, selección y Cargar | Enter o doble clic en la lista. Bloqueado durante ejecución. Aviso con Deshacer |
| Comparar versiones | Versiones, Comparar | Ctrl+Shift+C. Diálogo con selección de candidatos, resultados y detención |
| Lenguaje, JDK y añadir JDK | Barra inferior | Selección de Java o Kotlin y entorno por sesión |
| Guardar sesión | Autoguardado y Ctrl+S | Conserva los formatos actuales |
| Ajustes | Engranaje del lateral | Unifica el acceso del lateral y la barra. Conserva idioma, JDK, privacidad y ayuda |
| Ayuda | Más acciones, Ayuda o Ajustes, Ayuda | F1, buscador y temas de ayuda |
| Cerrar, minimizar o maximizar | Controles de ventana | Cerrar guarda y vuelve al lanzador |

El antiguo icono de extensiones mostraba un aviso de función futura. La variante de la barra lateral de Leet omite ese acceso. El constructor original de ActivityRail mantiene el comportamiento de los demás consumidores.

## Recuento y pasos

La sesión de referencia contiene código Java, un ejemplo, panel Problema abierto y Resultados abiertos, con detalle visible. Se cuentan botones, selectores, campos editables, tabla, lista y contenedor de pestañas. Se excluyen los botones internos de scroll y selectores y los controles de ventana dibujados como JComponent. La misma regla se aplica a ambas versiones.

| Medida | Antes | Después |
| --- | --- | --- |
| Controles visibles a 1140 × 720 | 43 | 33 |
| Controles visibles a 820 × 540 | 43 | 33 |
| Abrir sesión desde lanzador con fila seleccionada | 2 clics | 2 clics |
| Crear ejemplo desde lanzador | 4 clics | 4 clics |
| Abrir archivo de ficha desde lanzador | 3 clics hasta selector de archivo | 3 clics hasta selector de archivo |
| Probar caso con fila seleccionada | 1 clic | 1 clic |
| Probar todos | 1 clic | 1 clic |
| Repetir el fallo seleccionado | 1 clic | 1 clic |
| Alternar a Consola o Rendimiento | 1 clic | 1 clic |
| Recuperar sesión desde el espacio de trabajo con fila seleccionada | 2 clics | 2 clics |
| Ejecutar main o copiar | 1 clic | 2 clics |
| Abrir original o exportar | 1 clic hasta la acción | 2 clics hasta la acción |
| Guardar versión desde el panel Problema | 1 clic | 2 clics |
| Comparar desde el panel Problema | 1 clic hasta diálogo | 2 clics hasta diálogo |

Los incrementos de las herramientas secundarias forman parte de la distribución aprobada. Los atajos de ejecución, comparación, búsqueda, guardado, ayuda y detención conservan sus combinaciones.

## Evidencia de validación

La línea base pasó compilación con JDK 11 y los cinco comandos del README. LeetWorkspaceCheck completó 103 comprobaciones, EditorUndoCheck completó 24 y las tres comprobaciones de notas terminaron correctamente.

`tools/LeetNavigationCheck.java` abre ventanas de Swing en Windows y ejercita los accesos de la aplicación desde el lanzador, con datos desechables. Comprueba sesiones anteriores y nuevas, tamaños de ventana, apertura y plegado de paneles, navegación de menús, ejecución, errores, detención, versiones, persistencia y OnliCode. Guarda capturas del renderizado de las ventanas en el directorio de ejecución. Los eventos de teclado y ratón se dirigen a Swing, junto con sus asociaciones de teclas, para que la prueba sea independiente de la ventana que tenga el foco global del escritorio.

La prueba de entrada global mediante Robot no consiguió activar el menú de forma fiable en este escritorio. La revisión física con teclado y ratón queda identificada como comprobación manual complementaria.

Resultado de la última ejecución (11 de diciembre de 2026, código 0): 269 comprobaciones sobre sesiones Java y Kotlin, la sesión guardada antes del cambio, la ficha de ejemplo con enunciado (se abre con él y con sus cuatro casos, y se conserva al reabrir), importar y exportar fichas con el selector de archivos, caso tipado en Java y Kotlin, Copiar solución, Generar casos en Kotlin, Ajustes, Ayuda, historial de ejecuciones, OnliCode y los tamaños 820 × 540 y 1140 × 720. Las capturas están en `build/leet-navigation-177c5f83-c2a5-4191-938b-e9ea8d77f870`.

## Ejecutar la comprobación de escritorio

Después de compilar con el bloque del README, ejecutar desde la raíz del proyecto.

```powershell
$installationPath = (Get-Location).Path
$validationPath = Join-Path $installationPath ('build/leet-navigation-' + [guid]::NewGuid())
New-Item -ItemType Directory $validationPath | Out-Null
$classpath = "$installationPath/build/verify;$installationPath/assets;$installationPath/lib/*"
Push-Location $validationPath
try {
    java "-Dcodebench.app=$installationPath" -cp $classpath LeetNavigationCheck
    if ($LASTEXITCODE -ne 0) { throw 'Falló la validación de escritorio' }
} finally {
    Pop-Location
}
```

La propiedad `codebench.app` identifica las dependencias y la ayuda de la instalación durante la prueba en una carpeta de datos independiente. La comprobación admite como argumento opcional una carpeta de workspace de prueba creada antes del cambio para cargar una de sus sesiones.
