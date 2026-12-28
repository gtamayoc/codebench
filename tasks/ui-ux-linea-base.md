# Línea base de rendimiento y de controles (UI/UX de OnliCode y Leet)

Medida el 21 de diciembre de 2026 con JDK 11.0.29 (Temurin) en Windows 10, antes de aplicar `tasks/prd-ui-ux-onlicode.md`. Todas las cifras salen de `tools/UiPerfCheck.java`, que no abre ventanas. Los tiempos varían entre equipos y ejecuciones: cada objetivo se expresa como relación con esta línea base, medida en el mismo equipo.

## Cómo repetir la medición

Compilar con el bloque del README y ejecutar desde la raíz del repositorio:

```powershell
java '-Djava.awt.headless=true' -cp 'build/verify;assets;lib/*' codebench.ui.UiPerfCheck
```

Mediana de 5 repeticiones tras 2 de calentamiento, cada una en el hilo de eventos. Theme se mide en una JVM nueva por repetición, porque su inicialización estática solo ocurre una vez por proceso. El resultado final siempre es `OK UiPerfCheck`: el arnés informa tiempos y no falla por superarlos.

## Cifras de la línea base

Valores de la segunda ejecución. La primera dio cifras dentro del 15 %: Theme 940,5 ms, resaltado completo 116,6 ms, resaltado tras editar 38,5 ms, estilizado de nota 24,4 ms, vista previa 114,5 ms.

| Grupo | Medida | Línea base |
| --- | --- | --- |
| a | Inicialización de `Theme` (JVM nueva) | 1005,7 ms |
| b | Construir `CodeEditor` | 2,3 ms |
| b | Construir `NotesPanel` (sin cargar notas) | 9,2 ms |
| b | Construir `FileExplorer` | 0,5 ms |
| b | Construir `ConsoleView` | 1,5 ms |
| c | Resaltar 5.000 líneas Java sin estilos (apertura) | 121,3 ms |
| c | Resaltar tras editar una línea (5.000 líneas) | 35,0 ms |
| d | Estilizar nota de 2.000 líneas (completa) | 25,9 ms |
| d | Estilizar tras editar una línea (2.000 líneas) | 25,8 ms |
| d | Generar la vista previa (2.000 líneas) | 111,9 ms |
| e | 50 movimientos de divisor **vertical** (editor sobre notas) | 141,0 ms (2,8 ms por movimiento) |
| e | 50 movimientos de divisor **horizontal** (panel junto al editor) | 2.183,5 ms (**43,7 ms por movimiento**) |
| f | 20 alternancias de un panel en un `JSplitPane` | 33,3 ms (1,7 ms cada una) |
| g | `javac` del lanzador de desarrollo (3 mediciones) | 3.428, 3.408 y 3.552 ms en cada arranque |

El grupo g no lo mide `UiPerfCheck`: se midió ejecutando el mismo `javac` que `CodeBench.bat` hacia una carpeta temporal.

## Lo que la medición cambia respecto al PRD

1. **Mover divisores.** El coste no está en los divisores verticales (2,8 ms por movimiento) sino en los **horizontales junto al editor**: 43,7 ms por movimiento, casi tres cuadros de 16 ms. El editor ajusta las líneas largas al ancho, y cada cambio de ancho recalcula todo el documento. Con arrastre continuo se paga una vez por evento del ratón. Es la causa más probable de la lentitud al mover divisores que el usuario describió. El tiempo medido es solo layout y pintado sobre un `BufferedImage`: en una ventana real el pintado a pantalla se suma.
2. **Arranque de Theme.** Enumerar las familias de fuentes cuesta unos 115 ms. El grueso (~470 ms) está en `Font.createFont(InputStream)`: la variante con flujo copia la fuente a un archivo temporal, y con `File` la misma fuente de 14 KB tarda 1 ms. En una JVM nueva, con la fuente leída de disco:

   | Variante | Total de la carga de fuentes |
   | --- | --- |
   | `createFont(InputStream)` con enumeración (como hoy) | 803 y 1.009 ms |
   | `createFont(File)` con enumeración | 346 y 332 ms |
   | `createFont(File)` sin enumeración | 335 y 332 ms |
   | `createFont(InputStream)` sin enumeración | 796 y 771 ms |

   Quitar solo la enumeración no gana nada: el coste se traslada al gestor de fuentes de la JDK. La mejora viene de **no copiar a un archivo temporal**. En el portable las fuentes van dentro de `codebench.jar`, así que hace falta extraerlas una vez a una carpeta en disco.
3. **Resaltado de código.** `JavaHighlighter` ya compara atributos y solo escribe los tramos que cambian. Lo caro es analizar todo el texto con una expresión regular en cada pausa: 35 ms con 5.000 líneas.
4. **Notas.** `MarkdownStyler` sí reescribe los atributos del documento entero (25,8 ms con 2.000 líneas) y la vista previa regenera todo el HTML (111,9 ms).
5. **Lanzador de desarrollo.** `CodeBench.bat` gasta ~3,4 s en `javac` en cada arranque aunque no haya cambios.

## Objetivos por historia

| Historia | Objetivo medible |
| --- | --- |
| US-002 | Theme de 1.005 ms a 500 ms o menos (mejora de al menos un 50 %), con `createFont(File)` y la caché de fuentes. La enumeración pasa a ser perezosa. |
| US-003 | Con Notas oculta al abrir, `NotesPanel` no se construye: 0 ms y ninguna clase de `HTMLEditorKit` cargada en el arranque. Hoy son 9,2 ms en caliente y bastante más en frío. |
| US-004 | Divisor horizontal junto al editor: de 43,7 ms por evento a un solo reajuste por arrastre (arrastre con contorno, decisión confirmada por el usuario), con el resultado final igual. Alternar un panel: un solo ciclo de layout. Los divisores verticales siguen continuos (2,8 ms). |
| US-005 | Resaltado tras editar una línea de 35,0 ms a 5 ms o menos (mejora de al menos un 85 %), con atributos idénticos a los del resaltado completo. |
| US-006 | Estilizado de una nota tras editar una línea de 25,8 ms a 8 ms o menos (al menos un 70 %). La vista previa no se regenera si el texto no cambió. |
| US-007 | `CodeBench.bat` no ejecuta `javac` si nada cambió: de ~3,4 s a 0 ms de compilación. |

Parámetros de la JVM (`-XX:+UseSerialGC`, `-XX:TieredStopAtLevel=1`, CDS): opcionales según el usuario. Se evaluarán al final con la misma herramienta y solo se adoptan si la mejora es clara.

## Inventario de controles visibles

Mismo método que `tasks/leet-inventario-validacion.md`: se cuentan botones, selectores, campos editables, tabla, lista, árbol y contenedor de pestañas. Se excluyen los controles de ventana. Estado inicial a 1100 × 700.

### OnliCode antes del cambio (Explorador, Notas y Consola abiertos)

| Zona | Controles | Total |
| --- | --- | --- |
| Rail | Inicio, Explorador, Notas, Consola | 4 |
| Explorador | Árbol de archivos | 1 |
| Editor | Ejecutar y área de código | 2 |
| Notas | Franja de pestañas, «+», Editar, Dividida, Vista previa, «⋯», 11 botones de formato (Encabezado, Negrita, Cursiva, Tachado, Código, Lista, Tareas, Enlace, Cita, Tabla, Bloque de código) y área de texto | 18 |
| Consola | Limpiar | 1 |
| **Total** | | **26** |

Filas de cromo propias de Notas: 4 (cabecera con modos, pestañas, barra de formato y contador). Controles en la fila superior de Notas: rótulo, 3 modos y «⋯».

### Leet (referencia)

33 controles tras la simplificación anterior. El resumen de un resultado aparece 3 veces: franja de resultados, indicador junto a las pestañas y barra inferior. El panel Problema muestra dos filas de pestañas a 820 px.

### Objetivo

- OnliCode en estado inicial (Explorador y Editor): 4 + 1 + 2 = **7 controles**, un 73 % menos que los 26 de hoy.
- OnliCode con todos los paneles abiertos y la barra de formato oculta: 4 + 1 + 2 + 7 (Notas) + 1 = **15 controles**, un 42 % menos.
- Leet: 28 controles o menos.

## Resultados tras cada historia

Mismas condiciones y herramienta que la línea base (`codebench.ui.UiPerfCheck`, mediana de 5).

| Historia | Medida | Antes | Después |
| --- | --- | --- | --- |
| US-002 | Inicialización de `Theme` (JVM nueva, fuentes en disco) | 1.005,7 ms | 421,3 ms (−58 %) |
| US-002 | Inicialización de `Theme` con las fuentes dentro de un jar (portable simulado) | 800–1.000 ms | 862 ms la primera vez (crea la caché) y 324–359 ms después |
| US-003 | `NotesPanel` al abrir un proyecto con Notas oculta | se construía siempre (9,2 ms en caliente) | no se construye hasta mostrarlo (`PanelDockCheck`) |
| US-004 | Divisor horizontal junto al editor (5.000 líneas) | 50 eventos continuos = 2.183 ms (43,7 ms/evento) | contorno: un reajuste al soltar = 85 ms; vertical sin cambios (166,8 ms por 50 eventos, 3,3 ms/evento) |
| US-004 | Mostrar/ocultar un panel | visibilidad + divisor + `invokeLater` aparte | un solo evento; cada divisor se mueve como mucho una vez (`PanelDockCheck`) |
| US-005 | Resaltar tras editar una línea de código (5.000 líneas) | 35,0 ms | 0,4 ms (Javadoc de una línea: 0,9 ms); apertura sin cambios (92–125 ms) |
| US-006 | Estilizar tras editar una línea (nota de 2.000 líneas) | 18,5 ms | 0,1 ms |
| US-006 | Vista previa al volver a un modo sin cambios | se generaba siempre (≈ 100 ms por 2.000 líneas) | no se genera (`NotesStyleCheck`); solo cambia el contador si cambian texto, nota, paleta, letra, ancho o modo |
| US-007 | Arranque de `CodeBench.bat` (hasta lanzar la aplicación) | 3,4–4,1 s en cada inicio (javac) | 0,6 s si nada cambió; 4,0 s si algo cambió |
| US-008 | Estado inicial de OnliCode | Explorador, Notas y Consola abiertos (26 controles) | Explorador y Editor (7 controles esperados); las preferencias son de cada proyecto (`OnliCodeStateCheck`) |
| US-009 | Filas de cromo del Explorador y mensajes de guardado | rótulo «Explorador» y estado de guardado siempre visible | sin rótulo; «Guardado» 2 s y «Error al guardar» hasta resolverse (`SaveIndicatorCheck`) |
| US-010 | Filas propias de Notas con la barra de formato oculta | 4 (cabecera, pestañas, barra de formato, contador) | 2 (pestañas con modos y «⋯», contador); 3 con la barra. Controles de Notas: 18 → 7 (`NotesHeaderCheck`, a 720, 480 y 330 px) |
| US-011 | Archivos en el Explorador | `Main.class`, `.pyc` y `__pycache__` visibles | ocultos por proyecto y visibles desde el menú contextual; borrar avisa de lo oculto (`ExplorerFilterCheck`) |
| US-012 | Mostrar o quitar un panel | solo con el rail | también Ctrl+B, Ctrl+J y Ctrl+Shift+N desde cualquier panel (`PanelShortcutsCheck`) |
| US-013 | Apariciones del resumen de un resultado en Leet | 3 (franja, indicador, barra inferior) | 1: franja; indicador con estado breve y barra inferior en «Listo» (`RunOutcomeCheck`) |
| US-014 | Filas de pestañas del panel Problema (300 px) | 2 (cinco pestañas, 392 px) | 1 (cuatro pestañas hasta x = 274 en español y 276 en inglés); pie del editor sin «Espacios», «UTF-8», «LF» ni «\|» (`LeetPanelsCheck`) |
| US-015 | Documentación y textos | guía, ayuda y sistema de diseño del estado anterior | temas `leet` y `onlicode` en la ayuda, guía, sistema de diseño y README al día; 462 claves iguales en español e inglés (`DocsCheck`) |

## Comparación final de `UiPerfCheck`

Tres ejecuciones el 21 de diciembre de 2026, mismas condiciones que la línea base (JDK 11.0.29, Windows 10, mediana de 5 repeticiones). Los tiempos de un mismo equipo varían entre ejecuciones; se dan los tres valores.

| Grupo | Medida | Línea base | Final (3 ejecuciones) | Cambio |
| --- | --- | --- | --- | --- |
| a | Inicialización de `Theme` (JVM nueva) | 1.005,7 ms | 427,7 · 464,8 · 450,3 ms | −55 % |
| b | Construir `CodeEditor` | 2,3 ms | 3,0 · 3,0 · 2,9 ms | sin cambio relevante |
| b | Construir `NotesPanel` | 9,2 ms | 13,7 · 14,0 · 15,2 ms | +5 ms, pero ya no se construye al abrir el proyecto: solo la primera vez que se muestra |
| b | Construir `FileExplorer` y `ConsoleView` | 0,5 y 1,5 ms | 0,5–0,6 y 1,5–2,0 ms | sin cambio relevante |
| c | Resaltar 5.000 líneas al abrir | 121,3 ms | 122,4 · 112,7 · 171,3 ms | sin cambio (la apertura sigue haciendo el análisis completo) |
| c | Resaltar tras editar una línea de código | 35,0 ms | 0,2 · 0,4 · 0,4 ms | −99 % |
| c | Resaltar tras editar un Javadoc de una línea | 35,0 ms | 1,0 · 0,8 · 1,4 ms | −97 % |
| d | Estilizar una nota de 2.000 líneas (completa) | 25,9 ms | 40,6 · 27,2 · 35,7 ms | sin cambio en el código; la variación es ruido del equipo |
| d | Estilizar tras editar una línea | 25,8 ms | 0,2 · 0,1 · 0,2 ms | −99 % |
| d | Generar la vista previa (2.000 líneas) | 111,9 ms | 124,2 · 116,4 · 118,1 ms | sin cambio por generación; se genera menos veces (`NotesStyleCheck`) |
| e | 50 movimientos de divisor vertical | 141,0 ms | 125,9 · 106,8 · 129,5 ms | sin cambio (sigue continuo) |
| e | 50 movimientos de divisor horizontal, continuo | 2.183,5 ms | 1.977,3 · 2.111,0 · 2.222,8 ms | el coste por evento sigue igual, pero ya no se paga en cada evento |
| e | 1 reajuste al soltar el divisor con contorno | no existía | 84,3 · 79,4 · 89,5 ms | **−96 %** frente a los 50 eventos continuos |
| f | 20 alternancias de un panel | 33,3 ms | 39,5 · 35,7 · 38,6 ms | sin cambio relevante; ahora cada alternancia es un solo evento |
| g | Arranque de `CodeBench.bat` si nada cambió | ~3,4 s | 0,6 s | −82 % |

Lo que **no** mejora: la apertura de un archivo grande (análisis completo), la generación de la vista previa y el estilizado completo de una nota. Se dejaron como estaban porque la medición no los señaló como el cuello de botella y el ajuste era conservador.

## Controles visibles: recuento real (US-016)

Medido con ventanas reales sobre un escritorio de Windows aparte (21-12-2026). Método de `tasks/leet-inventario-validacion.md`: cuenta botones, selectores, campos editables, tabla, lista, árbol y *un* contenedor de pestañas; no cuenta etiquetas, barras de desplazamiento ni controles de ventana, y solo componentes con área visible. El «antes» usa **el mismo código de recuento** sobre el commit `d410a1c` (el último sin cambios de interfaz), extraído con `git archive`; el detalle de cada control está en `controls-*.txt`.

| Estado | Antes (`d410a1c`) | Ahora | Cambio |
| --- | --- | --- | --- |
| OnliCode inicial (Explorador y Editor), 1100 × 700 y 780 × 500, es y en | 26 | **7** (rail 4, árbol 1, Ejecutar y código 2) | −73 %; objetivo de −25 % cumplido |
| OnliCode con Explorador, Notas y Consola abiertos, barra de formato oculta, 1100 × 700 | 26 | **15** | −42 % |
| Ídem a 780 × 500 | 26 | **14** (la «+» de nueva nota queda recortada, ver F1) | −46 % |
| Leet (ficha de ejemplo, Problema y Resultados abiertos, detalle visible), 1140 × 720 y 820 × 540, es y en | 30 | **30** | sin cambio; objetivo de 28 o menos **sin cumplir** |
| Apariciones del resumen de un resultado en Leet (Java y Kotlin) | 3 | **1** (la etiqueta de la franja) | −67 % |

**La cifra de 33 controles de Leet no se reproduce.** Es la de `tasks/leet-inventario-validacion.md`, medida con un arnés temporal que no se conservó. Con el código de recuento actual, el commit anterior a este PRD da 30, igual que ahora. Ninguna historia de Leet quita un control contado, de modo que 28 exigiría retirar o pasar a un menú al menos dos de estos (lista completa en `controls-leet-new-1140.txt`): «Datos tipados», «Ejemplo del enunciado», «Repetir caso», «Detalle», «Probar ejemplo», «Opciones del problema», el selector de ejemplos o los tres botones «Eliminar», «Generar» y «Añadir». Es una decisión de diseño del usuario; no se ha tocado nada de Leet por esto. Lo que sí cambió en Leet: el resumen del resultado pasa de 3 sitios a 1, el panel Problema tiene una sola fila de pestañas y el pie del editor perdió cuatro etiquetas.

## Validación con ventana (US-016, 21-12-2026)

El usuario autorizó la validación con la condición de no usar su teclado ni su ratón. Se ejecutó con `tools\run-desktop-check.ps1`, que crea un escritorio de Windows aparte (`CreateDesktop`) y lanza ahí la comprobación: sus ventanas no se ven, no quitan el foco y no reciben la entrada del usuario. `LeetNavigationCheck` tampoco usa `java.awt.Robot`: despacha eventos a Swing.

**Resultado:** `LeetNavigationCheck` termina con código 0 y 313 comprobaciones (tercera ejecución). Las dos anteriores sirvieron para ajustar el arnés: la primera falló porque el botón Inicio del rail vuelve al lanzador, no al selector de proyecto (error del arnés, no de la aplicación); la segunda pasó 316 comprobaciones, pero no terminó al no poder restaurar el portapapeles. Cubre, además de lo que ya cubría (sesiones Java y Kotlin, ejecuciones, versiones, comparación, importar y exportar, tamaños 820 × 540 y 1140 × 720 en es y en):

- OnliCode, estado inicial: Explorador y Editor visibles, Notas sin construir (`notesPanel == null`) y Consola oculta, a 780 × 500 y 1100 × 700.
- Ejecutar con la Consola oculta la muestra; Ctrl+J la oculta y la muestra; el rail muestra Notas, que se construyen entonces y tienen la barra de formato oculta; Ctrl+Shift+N las oculta; abrir `notes.md` desde el explorador las vuelve a mostrar; Ctrl+B oculta y muestra el Explorador.
- Todo abierto a 780 × 500 y 1100 × 700; botón Inicio del rail (vuelve al lanzador); al reabrir, Explorador, Notas y Consola quedan como se cerraron.
- OnliCode en inglés (estado inicial y todo abierto, a los dos tamaños) y Leet en inglés.
- Arrastre de los tres divisores con eventos de ratón sintéticos, con coordenadas relativas al divisor como las de un ratón real: cada uno se mueve 40 px (±2).
- Un solo resumen del resultado en la ventana de Leet, en Java y en Kotlin.

Veinte capturas y catorce recuentos quedan en `build/us-016/` (carpeta ignorada por Git; se regeneran con el script).

**Qué no cubre.** El arrastre con el ratón físico (el de contorno horizontal y el continuo vertical se sienten, no se miden) sigue como revisión manual. La prueba de Copiar solución usa el portapapeles de toda la sesión de Windows, también en otro escritorio, así que el modo oculto la omite (`-Dcheck.noClipboard=true`); se verificó el 11-12-2026 y US-014 no tocó esa acción. Para repetirla hace falta ejecutar `LeetNavigationCheck` sin esa propiedad, en el escritorio visible y con permiso.

**Revisión a ojo de las capturas.** Limpias: OnliCode inicial a 780 × 500 y 1100 × 700 (es y en); OnliCode con todo abierto a 1100 × 700; Leet a 820 × 540 y 1140 × 720 (es y en), con una fila de pestañas en Problema, el resumen solo en la franja, «Listo» abajo y el pie del editor sin constantes. Un hallazgo:

- **F1 (bajo). OnliCode a 780 × 500 con Explorador, Notas y Consola abiertos, las pestañas de Notas se quedan en unos 35 px.** El nombre de la nota se recorta («n» en español, «note» en inglés), la «+» de nueva nota queda fuera de la vista y la cabecera de la Consola abrevia «Terminado…». Los modos (Editar, Dividida, Vista previa) y «⋯» no se recortan, como pedía US-010. Todo sigue accesible (la tira se desplaza, y cerrar la Consola o arrastrar un divisor devuelve el espacio), pero se ve apretado. Posible arreglo, sin hacer: que las Notas tengan un ancho mínimo de unos 330 px (el de `NotesHeaderCheck`) o que los modos pasen a iconos por debajo de ese ancho.

## Pendiente

1. Revisión manual del arrastre de divisores con el ratón físico.
2. Decidir F1 y el objetivo de Leet (28 o menos, hoy 30).
3. Opcional: evaluar parámetros de la JVM (`-XX:+UseSerialGC`, `-XX:TieredStopAtLevel=1`, CDS) con `UiPerfCheck`; no están hechos.
4. Opcional: repetir Copiar solución en el escritorio visible, con permiso.
