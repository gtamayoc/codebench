[PRD]
# PRD: Resolver problemas de LeetCode en CodeBench Desktop

## Overview

Una persona que practica algoritmos debe poder abrir un problema, leerlo, escribir el método de `Solution`, probar un ejemplo y entender un fallo en la misma sesión. Hoy «Ejecutar» invoca `main`, las entradas requieren sintaxis del lenguaje y el comparador distingue `[0,1]` de `[0, 1]`. Las notas Markdown viven en otro modo. Estos comportamientos se comprobaron en la revisión del modo Leet.

El alcance acordado contempla cuatro entregas incrementales para Java y Kotlin. El primer hito se puede publicar por sí solo. En la segunda entrega, «Nuevo problema» abre una ficha común con tres entradas: texto pegado, archivo de intercambio y URL. Sirve para redactar un ejercicio propio, practicar uno recibido de un compañero o retomar uno de LeetCode. La ficha describe el ejercicio. Cada sesión conserva el trabajo personal para resolverlo.

## Goals

- Probar un caso existente con una acción, incluso si la solución carece de `main`. Poder corregir y repetir ese caso sin ejecutar los demás.
- Conservar en una sesión el enunciado, las restricciones, la firma, las notas, el código, los casos y las versiones.
- Llegar al mismo editor desde las tres entradas. Intercambiar un ejercicio con sus ejemplos y abrirlo en otro equipo sin incluir las notas ni la solución de quien lo preparó.
- Ejecutar el mismo ejemplo de Two Sum en Java y Kotlin con idénticos datos y veredicto local.
- Resolver un ejercicio de lista enlazada, uno de árbol binario y uno que modifica su entrada mediante el mismo recorrido de prueba.

## Quality Gates

Desde la raíz del repositorio en PowerShell, cada historia debe aprobar los siguientes comandos.

- `javac --release 11 -encoding UTF-8 -cp "lib/*" -d out -sourcepath src src/codebench/Main.java tools/EditorUndoCheck.java`
- `java "-Djava.awt.headless=true" -cp "out;lib/*" EditorUndoCheck`
- `git diff --check`

Para cambios de motor o persistencia, ejecutar los escenarios de aceptación afectados con datos temporales e indicar en la entrega el comando reproducible y su resultado. Cada cambio del motor se prueba con Java y Kotlin usando el compilador Kotlin incluido en el repositorio. En cada historia de Swing, abrir con `.\CodeBench.bat`, repetir el recorrido afectado con teclado en ventanas de **820 × 540** y **1140 × 720** y comprobar las etiquetas en español e inglés. Una prueba sin pantalla cubre la lógica del componente. La comprobación en ventana cubre foco, lectura y distribución.

## User Stories

### US-001: Probar el caso seleccionado

**Description:** Como estudiante, quiero ejecutar el método con la fila seleccionada para investigar un ejemplo de inmediato.

**Acceptance Criteria:**
- [x] En modo Leet, «Probar caso» ejecuta solo la fila activa y confirma el valor de la celda que se estaba editando. Con cero o varias filas seleccionadas, la acción queda deshabilitada e indica que requiere un caso.
- [x] Con un método `twoSum` sin `main`, dos filas y la segunda seleccionada, solo esa fila recibe el resultado. «Probar todos» sigue evaluando ambas.
- [ ] Mientras hay una ejecución, «Detener» cancela el proceso. Si se elimina la fila o se cambia su entrada durante la prueba, un resultado tardío nunca se asigna a otra fila ni se presenta como resultado de la entrada nueva.
- [ ] Ctrl+Enter prueba el caso y Ctrl+Shift+Enter prueba todos. «Ejecutar main» sigue disponible como acción secundaria. Ayuda y descripciones accesibles indican las tres acciones.

### US-002: Entender y repetir un fallo

**Description:** Como estudiante, quiero ver los datos completos del fallo junto al código para corregirlo y repetirlo.

**Acceptance Criteria:**
- [x] Seleccionar un caso muestra nombre, entrada, esperado, obtenido y estado bajo el editor. Arreglos largos y texto multilínea se pueden leer y copiar completos.
- [x] El estado distingue pendiente, en ejecución, aprobado, resultado distinto, excepción, tiempo agotado y cancelación. Un fallo de compilación previo a las pruebas muestra el diagnóstico y mantiene los casos como pendientes de esa ejecución.
- [x] «Repetir caso» usa la versión actual del código y conserva el caso seleccionado. Al editar la solución, los veredictos previos se identifican como anteriores hasta ejecutar de nuevo.
- [ ] Probar una fila indica el alcance de esa ejecución. Probar todas muestra «X de Y casos locales aprobados». La persona puede volver al editor con teclado.

### US-003: Reorganizar el espacio de resolución

**Description:** Como persona que trabaja con una pantalla pequeña, quiero mantener el código legible mientras consulto un resultado.

**Acceptance Criteria:**
- [ ] A 1140 × 720, se ve el editor y debajo el detalle del caso. A 820 × 540, el detalle se puede plegar y todas las acciones de prueba se alcanzan con teclado sin solaparse.
- [ ] La lista identifica cada caso por nombre y estado. Los valores completos están en el detalle. La navegación conserva la selección y el cursor al cambiar entre casos, consola y rendimiento.
- [x] Hay un acceso principal por herramienta. Los rótulos visibles describen la función disponible. La pestaña indica `Solution.java` o `Solution.kt` según el lenguaje. Comparar versiones sigue disponible.

### US-004: Crear y recuperar la ficha del problema

**Description:** Como estudiante, quiero empezar un problema en blanco o abrir el ejemplo de práctica y recuperar después mi trabajo.

**Acceptance Criteria:**
- [x] «Problema en blanco» crea una sesión con nombre, área de código y cero casos. El ejemplo de progresión aritmética se ofrece como opción explícita con sus cuatro casos.
- [x] La sesión conserva título, enunciado Markdown, restricciones, enlace opcional y notas. El esquema permite añadir firma tipada y origen de cada caso. Reabrir dos sesiones con el mismo título recupera los datos propios de cada identificador.
- [x] Cargar y volver a guardar un JSON creado por la versión anterior conserva código, método, lenguaje, JDK, casos y versiones. Sus entradas y esperados mantienen el comportamiento original.

### US-005: Consultar el enunciado y ejecutar sus ejemplos

**Description:** Como estudiante, quiero pasar del ejemplo que estoy leyendo al caso que lo prueba.

**Acceptance Criteria:**
- [ ] Se puede pegar y editar el enunciado y las restricciones, y leerlos con el renderizador Markdown del proyecto. A 1140 px se leen junto al código. A 820 px se alterna entre enunciado y código conservando cursor y posición de lectura.
- [x] Al marcar un caso como ejemplo del enunciado aparece «Probar ejemplo» en la ficha. La acción selecciona el caso correspondiente y muestra su resultado aunque se haya cambiado su nombre u orden.
- [x] Al eliminar el caso desaparece su acción en la ficha. El caso manual y el ejemplo se distinguen mediante texto.

### US-006: Guardar el razonamiento y recuperar la solución

**Description:** Como estudiante, quiero anotar una hipótesis, retomar el problema y copiar mi código al terminar.

**Acceptance Criteria:**
- [x] «Notas» permite editar y previsualizar Markdown por sesión. Al alternar notas, enunciado y código, cada contenido conserva sus cambios.
- [ ] Cambiar rápidamente entre dos sesiones durante el autoguardado persiste cada nota en su sesión. Un fallo de escritura indica el error, conserva el texto y permite reintentar.
- [ ] «Copiar solución» copia el contenido del editor. El enlace opcional del problema se abre a petición del usuario y practicar sigue siendo posible sin conexión.

### US-007: Describir el método y sus tipos

**Description:** Como estudiante, quiero declarar los parámetros una vez para introducir los casos como datos.

**Acceptance Criteria:**
- [ ] La ficha permite definir nombre del método, parámetros con nombre y orden, y tipo de retorno. La primera entrega tipada cubre entero de 32 bits, booleano, cadena y arreglos unidimensionales de esos tipos.
- [ ] El sistema señala nombres duplicados, tipos incompatibles o firmas incompletas antes de guardar la firma. Cambiarla conserva los casos y señala cuáles necesitan revisión.
- [ ] Al reabrir se recupera la firma. Los casos anteriores siguen disponibles en modo «Expresión Java/Kotlin» y el usuario puede crear nuevos casos de datos en esa sesión.

### US-008: Pegar y validar los valores de un ejemplo

**Description:** Como estudiante, quiero pegar los valores del enunciado para dejar de traducirlos manualmente a Java o Kotlin.

**Acceptance Criteria:**
- [ ] Para `twoSum(nums, target)`, al pegar `nums = [2,7,11,15], target = 9` se reconocen ambos valores. También se puede introducir cada valor en el campo de su parámetro. El esperado se introduce por separado.
- [ ] Las comas y espacios dentro de cadenas se conservan. Se aceptan arreglos vacíos, negativos y cadenas vacías según la firma. Parámetros desconocidos, duplicados, ausentes o fuera de rango indican el campo que debe corregirse.
- [ ] Un error conserva el texto pegado y permite corregirlo antes de lanzar el compilador. El alta de un ejemplo completo crea un solo caso, incluso después de corregir un pegado inválido.

### US-009: Ejecutar y comparar datos tipados en ambos lenguajes

**Description:** Como estudiante, quiero que el veredicto dependa de los valores que devuelve mi método.

**Acceptance Criteria:**
- [x] Two Sum devuelve `[0, 1]` para `[2,7,11,15]` y `9`. El esperado `[0,1]` pasa en Java y Kotlin. Con la regla ordenada, `[1,0]` falla.
- [ ] En un resultado de tipo cadena, `" a "` difiere de `"a"`. Las comillas, barras y saltos de línea de los datos llegan al método conservando su valor.
- [ ] Probar caso, probar todos y comparar versiones aplican la misma regla por caso. Un caso antiguo de expresión conserva su comparación anterior. Un fallo de método o tipo se distingue de un resultado diferente.

### US-010: Probar soluciones con listas enlazadas

**Description:** Como estudiante, quiero escribir una solución con `ListNode` y preparar sus casos con arreglos de valores.

**Acceptance Criteria:**
- [x] Se admite una lista simplemente enlazada de enteros como parámetro y retorno, con miembros `val` y `next`. La vista de firma documenta la representación de nodo en ambos lenguajes.
- [ ] Invertir `[1,2,3]` produce `[3,2,1]`. La lista vacía admite ida y vuelta. Un ciclo en el resultado termina con un diagnóstico legible dentro del límite de ejecución.

### US-011: Probar soluciones con árboles binarios

**Description:** Como estudiante, quiero usar la notación por niveles del ejemplo para probar un método con `TreeNode`.

**Acceptance Criteria:**
- [x] El adaptador admite enteros, hijos ausentes como `null` y árbol vacío como `[]`. Señala una entrada con descendientes que carecen de padre.
- [ ] Invertir `[4,2,7,null,3]` produce `[4,7,2,null,null,3]` en Java y Kotlin. Se aceptan marcadores nulos finales equivalentes y se conservan los huecos internos.

### US-012: Comprobar métodos que modifican un argumento

**Description:** Como estudiante, quiero comprobar el contenido de un argumento después de una llamada que lo modifica.

**Acceptance Criteria:**
- [ ] La ficha ofrece «Comparar retorno» o «Comparar argumento después de ejecutar». La segunda opción exige elegir un parámetro compatible y admite métodos `void` en Java y `Unit` en Kotlin.
- [ ] Con un método que desplaza ceros al final, la entrada `[0,1,0,3,12]` se compara al finalizar con `[1,3,12,0,0]`. Repetir usa otra vez los valores originales. El detalle identifica qué argumento se comparó.

### US-013: Generar casos reproducibles con referencia identificable

**Description:** Como estudiante, quiero conocer el origen del esperado para saber qué demuestra un caso generado.

**Acceptance Criteria:**
- [x] Para firmas compuestas por enteros y arreglos de enteros, el generador respeta los parámetros y límites configurados. Con idéntica firma, semilla y límites reproduce los mismos datos en Java y Kotlin.
- [x] Cada caso generado conserva semilla, configuración y referencia utilizada para calcular el esperado. Si la referencia es el editor, se identifica la revisión utilizada aunque el código cambie después.
- [ ] Si la referencia falla, el caso queda identificado como «sin esperado» y fuera del recuento de aprobados. Las firmas sin generador admiten casos manuales y la interfaz indica esa disponibilidad.

### US-014: Preparar un problema desde una sola pantalla

**Description:** Como persona que crea o recibe un ejercicio, quiero elegir cómo traerlo y revisar sus datos en el mismo lugar.

**Acceptance Criteria:**
- [x] «Nuevo problema» ofrece «Pegar texto», «Abrir archivo» y «Desde URL». Al pegar texto libre se conserva íntegro en el enunciado. La persona puede asignar título, restricciones, firma y ejemplos antes de crear la sesión. Un título basta para empezar en blanco.
- [x] Las tres entradas muestran la misma ficha editable y distinguen datos disponibles de campos por completar. Si una fuente falla, se puede cambiar a pegado conservando el borrador y su enlace.
- [x] «Crear y abrir» crea una sola sesión incluso ante un doble clic. Cancelar la vista previa deja intacta la lista de sesiones. Tras abrir, el foco pasa al editor y el enunciado queda accesible.

### US-015: Intercambiar una ficha de problema

**Description:** Como persona que prepara ejercicios, quiero pasar un archivo a otra persona para que pueda resolver el mismo problema desde cero y sin conexión.

**Acceptance Criteria:**
- [x] «Exportar problema» escribe un archivo UTF-8 `.codebench.json` con versión de formato, título, enunciado, restricciones, URL de origen opcional, firma si existe y ejemplos marcados como parte del problema. Conserva el orden, la entrada, el esperado y el formato de cada ejemplo. Una expresión propia de Java o Kotlin conserva su lenguaje.
- [x] El archivo contiene únicamente campos de la ficha. Las notas personales, el código del editor, sus versiones, el historial, las rutas del equipo y los casos privados quedan en la sesión. La vista de exportación indica qué ejemplos se compartirán.
- [x] Exportar e importar en un espacio de trabajo vacío recupera la misma ficha y el orden de sus ejemplos. Importar de nuevo crea una sesión independiente solo si se elige «Crear y abrir». La lectura del archivo nunca inicia compilación ni ejecución.
- [x] JSON inválido, versión desconocida o un ejemplo incompatible indican el motivo antes de crear la sesión. Si falla la escritura de una exportación, el archivo de destino previo sigue siendo legible.

### US-016: Abrir un problema desde un enlace de LeetCode

**Description:** Como estudiante, quiero pegar el enlace del ejercicio que estoy viendo y recuperar mi trabajo o empezar a resolverlo conservando el origen.

**Acceptance Criteria:**
- [x] Se reconocen `https://leetcode.com/problems/two-sum/` y su variante `/description/?envType=problem-list-v2` como el mismo problema. Se conserva el identificador `two-sum` y un enlace canónico. Un enlace a un perfil o al catálogo indica qué enlace de problema se necesita.
- [x] Si hay sesiones para ese enlace, se muestran con su nombre y fecha y se puede reanudar cualquiera o crear otra práctica. Este recorrido funciona sin conexión.
- [x] Para un enlace nuevo se propone un título editable a partir del identificador y se muestra «Falta el enunciado». «Abrir original» permite consultarlo en el navegador. Pegar el contenido o elegir una ficha local completa el mismo borrador y conserva el enlace.
- [x] Un título deducido de la URL nunca se presenta como contenido recuperado de LeetCode. Se puede guardar el ejercicio incompleto y completarlo en otra sesión.

### US-017: Importar una ficha publicada por URL

**Description:** Como integrante de un grupo de práctica, quiero cargar por enlace una ficha que el grupo publicó y conservar una copia local para resolverla.

**Acceptance Criteria:**
- [x] Al introducir una URL HTTPS directa a un archivo `.codebench.json` y pulsar «Cargar ficha», se obtiene el documento y se aplican el mismo lector, validación y vista previa que al abrir un archivo local. Se preserva la URL del problema original si figura en la ficha.
- [ ] La carga se puede cancelar y no bloquea la ventana. Si la red falla, el servidor devuelve HTML o la versión es incompatible, se conserva el borrador y se ofrecen «Reintentar», «Abrir archivo» y «Pegar texto». Una respuesta tardía no reemplaza una edición posterior.
- [x] Una ficha guardada se vuelve a abrir y sus ejemplos se ejecutan sin solicitudes de red. La prueba de aceptación usa una respuesta controlada con una ficha de ejercicio propio y comprueba también error y cancelación.

## Functional Requirements

- FR-1. El modo Leet debe ejecutar uno o todos los casos contra el método de la sesión y ofrecer la ejecución de `main` por separado.
- FR-2. Cada resultado debe pertenecer al caso y al código usados en la ejecución. La cancelación, el guardado o un cambio de sesión deben respetar esa asociación.
- FR-3. El editor y la navegación deben permitir consultar y repetir un fallo con teclado en los dos tamaños de ventana definidos.
- FR-4. El identificador de sesión debe vincular la ficha, las notas y los ejemplos con su solución y versiones. Los formatos anteriores deben seguir abriendo y ejecutándose.
- FR-5. Crear, pegar, editar y probar un ejemplo debe funcionar localmente. Copiar código y abrir el enlace deben ser acciones explícitas.
- FR-6. Los casos de datos deben validarse según la firma y compartir interpretación entre ejecución individual, por lote y comparación de versiones.
- FR-7. Las colecciones se comparan en orden y las cadenas conservan sus espacios. Los adaptadores de listas, árboles y mutación deben declarar su representación y objeto de comparación.
- FR-8. Los resultados deben identificarse como locales. Los casos generados deben señalar su referencia y distinguir un esperado ausente de un resultado fallido.
- FR-9. Pegado, archivo y URL deben converger en la misma ficha editable y el mismo editor. Ninguna entrada debe modificar una sesión existente al previsualizar.
- FR-10. El formato de intercambio debe estar versionado y separar el ejercicio compartido del trabajo personal. Cada importación confirmada crea un identificador local propio.
- FR-11. Un enlace de problema debe permitir recuperar sesiones por URL canónica o crear una ficha asistida. Una URL directa al formato de intercambio debe permitir cargar el ejercicio completo.

## Non-Goals

Quedan para decisiones de producto posteriores la autenticación en LeetCode, la descarga del catálogo, el envío automático, las pruebas ocultas oficiales, los problemas interactivos y un depurador paso a paso. La cobertura inicial de comparación deja para futuras extensiones la tolerancia decimal, el orden indiferente y los jueces que admiten varias soluciones válidas. El modo OnliCode conserva su propio flujo de proyectos.

## Technical Considerations

| Entrega | Historias y dependencias | Puntos de integración |
|---|---|---|
| 1. Probar y corregir | US-001 → US-002 → US-003. Publicable con los casos actuales. | `ui/MainWindow.java`, `ui/TestCasesPanel.java`, `engine/TestRunner.java`. El índice devuelto por el motor es relativo al lote ejecutado. Asociarlo al caso capturado antes de ejecutar. |
| 2. Crear, recibir y retomar problemas | US-004 habilita US-005, US-006 y US-014. Tras US-014 se pueden hacer US-015 y US-016. US-017 reutiliza ambas. US-005 usa la acción de US-001. Las historias 014–017 pertenecen a esta entrega. | `storage/Session.java`, `storage/SessionStore.java`, `storage/Json.java`, `ui/SessionsDialog.java`, `notes/Markdown.java`. Compartir el lector de fichas entre archivo y red. Mantener separados el contrato portable y el guardado interno de sesión. |
| 3. Usar datos del enunciado | US-004 → US-007 → US-008 → US-009. | `engine/TestCase.java`, `engine/Harness.java`, `engine/TestRunner.java`, `engine/VersionComparator.java`. Mantener explícito el formato de cada caso. |
| 4. Ampliar familias | US-010 a US-013 se pueden abordar por separado después de US-009. | Adaptadores del motor, `engine/CaseGenerator.java` y `ui/GeneratorDialog.java`. Usar las representaciones de nodos también en la salida del método. |

Las rutas de la tabla son relativas a `src/codebench/`. Para Swing, reutilizar `Theme`, los controles de acción y foco existentes, y los recursos de texto en español e inglés. Mantener compilación y ejecuciones fuera del hilo de eventos.

**Contrato entre entregas.** La segunda entrega admite el nombre del método y ejemplos en la sintaxis actual, incluso con firma parcial. Al incorporar la firma tipada y los adaptadores, extender el intercambio y comprobar ida y vuelta de los nuevos campos. Una versión antigua del lector debe indicar cuándo un tipo o una regla de comparación requiere actualizar CodeBench.

**Alcance del enlace de LeetCode.** Las condiciones publicadas por LeetCode prohíben la extracción automatizada mediante scraping. En la documentación pública revisada no se identificó una integración autorizada para descargar enunciados desde CodeBench. Por eso el enlace de LeetCode identifica el problema y permite completarlo con material aportado por la persona. La descarga automática de una ficha completa se entrega para archivos de intercambio publicados expresamente por URL. [Condiciones de LeetCode](https://leetcode.com/terms/)

## Success Metrics

- **Primer hito:** desde una sesión con dos casos preparados, ejecutar el segundo, corregirlo y repetirlo con teclado. La traza debe registrar dos invocaciones del segundo caso y cero del primero.
- **Recorrido completo:** desde una sesión nueva, pegar Two Sum, obtener un primer veredicto, tomar una nota y recuperar el trabajo tras reabrir. Objetivo de aceptación: cero cambios de aplicación para consultar datos después del pegado.
- **Tres entradas, una práctica:** preparar un ejercicio propio por pegado, exportarlo y abrirlo desde archivo y desde una URL directa en espacios de trabajo vacíos. Deben coincidir título, firma, ejemplos y veredictos en los tres recorridos. En una comprobación independiente, dos variantes del enlace de LeetCode deben recuperar la misma sesión ya guardada.
- **Confianza en el veredicto:** todos los ejemplos de aceptación tipados producen el resultado especificado en ambos lenguajes. Las sesiones anteriores conservan su resultado al abrir, guardar y repetir.
- **Facilidad de uso:** observar una primera sesión y otra retomada. Registrar tiempo hasta el primer resultado y si la persona descubre «Repetir caso» sin ayuda. Comparar con el recorrido actual usando el mismo ejercicio. Son mediciones previstas.

## Open Questions

- La prueba con personas debe establecer la línea de base de tiempo antes de fijar una meta de reducción.
## Estado de implementación

**Entrega 1 (US-001 a US-003).** Implementada sobre la línea base `9c0a51f`. Comprobación headless: `LeetWorkspaceCheck` (43 comprobaciones; las 8 nuevas ejercitan `TestCasesPanel` sin ventana: resultado tardío tras editar, revertir la entrada, borrar la fila y detener), `EditorUndoCheck` (24) y `git diff --check`.

Las historias 001 a 003 comparten las mismas líneas de `TestCasesPanel` y `MainWindow`, así que se entregan en un solo commit en lugar de uno por historia.

**Pendiente de ventana** (no ejecutado: requiere ventana y teclado reales; ver la memoria de sesión que prohíbe pruebas con ventana):
- US-001: «Detener» durante una ejecución larga; Ctrl+Enter y Ctrl+Shift+Enter desde distintos focos.
- US-002: el detalle se lee bajo el editor a 1140 × 720 y se puede copiar con un arreglo largo; «Repetir caso» con teclado; volver al editor con teclado tras una ejecución.
- US-003: distribución a 1140 × 720 y 820 × 540; plegado del detalle sin solapes; la navegación conserva selección y cursor entre casos, consola y rendimiento.
- Riesgo principal: a 820 × 540 la barra de acciones (Probar caso, Probar todos, Ejecutar main, Copiar solución, Comparar) puede solaparse. Revisar `MainWindow`, barra `runGroup`.
- Observación: el registro de texto `results` ya no tiene panel visible. El resumen queda en la franja de la tabla y los errores de compilación van también a Consola.

**Entrega 2 (US-004 a US-006 y US-014 a US-017).** Verificada headless: `LeetWorkspaceCheck` (57 comprobaciones; las 14 nuevas cubren sesiones con el mismo título, formato anterior de sesión, orden de ejemplos, escritura fallida sin perder el archivo previo y descarga contra un servidor local: ficha, HTML, HTTP 404, versión incompatible, red caída y cancelación), `EditorUndoCheck` (24) y `git diff --check`.

**Pendiente de ventana o de decisión:**
- US-005: a 820 px la alternancia Enunciado/Código no está implementada. El enunciado vive en la columna izquierda. Comprobar la distribución a 1140 px y decidir la alternancia.
- US-006: cambiar rápido entre dos sesiones con el autoguardado activo; error de escritura (carpeta de solo lectura) y reintento con Ctrl+S.
- US-014 y US-016: foco en el editor tras «Crear y abrir» y tras abrir una sesión; doble clic en «Crear y abrir»; lista de sesiones existentes para un enlace.
- US-017: botones «Reintentar», «Abrir archivo» y «Pegar texto» tras un fallo real de red; «Detener» durante la carga; respuesta tardía tras editar.
- Defecto pendiente de Entrega 1: los mensajes de `TypedData` y `ProblemFiles` siguen bilingües y fijos, sin pasar por `Texts`.

**Entrega 3 (US-007 a US-009).** Verificada headless: `LeetWorkspaceCheck` (84 comprobaciones: campos por nombre, errores que nombran el campo, huérfanos en árboles, `[1,0]` falla por orden, versiones comparadas con la misma regla por caso, cadenas con espacios en Java y Kotlin), `EditorUndoCheck` (24) y `git diff --check`. Incluye también las comprobaciones de listas y árboles de la Entrega 4 (US-010 y US-011) que ya cubre el motor.

Código sin verificar en ventana: un campo por parámetro sincronizado con el texto pegado, «Revisar» en los casos al cambiar la firma, y «Probar» bloqueado antes de compilar si un caso de datos no encaja.

**Pendiente en Entrega 3:**
- US-007: «nombre del método» no está en la ficha; vive en el campo de la pestaña de pruebas.
- US-008: sin prueba de cadena vacía; «alta de un ejemplo completo crea un solo caso» sin verificar.
- US-009: sin prueba de comillas, barras ni saltos de línea; un fallo de tipo de resultado tiene estado ERROR, pero sin mensaje propio.

**Entrega 4 (US-010 a US-013).** Verificada headless en `LeetWorkspaceCheck`: lista y árbol como parámetro y retorno en Java y Kotlin, lista vacía, huérfanos y `[]` en árboles, `[4,2,7,null,3]` invertido, `[0,1,0,3,12]` comparado como argumento (`void` y `Unit`), y el generador por firma (misma semilla y límites dan los mismos datos, procedencia con semilla y huella de la revisión, y el mismo resultado en Java y Kotlin).

Código sin verificar en ventana: «sin esperado» (el caso no se ejecuta ni cuenta y la referencia rellena los que sí tienen resultado), y el aviso al generar con una firma no admitida.

**Pendiente en Entrega 4:**
- US-010: un ciclo da error, pero no se comprueba que el diagnóstico sea legible.
- US-011: marcadores nulos finales equivalentes sin prueba explícita.
- US-012: la ficha ofrece «Comparar retorno» y «Comparar argumento» solo como línea `observe` en el texto; falta la elección en la interfaz y el aviso del argumento en el detalle.
- US-013: el botón «Generar» debería quedar deshabilitado con su motivo en la etiqueta, no solo avisar al pulsarlo.

[/PRD]
