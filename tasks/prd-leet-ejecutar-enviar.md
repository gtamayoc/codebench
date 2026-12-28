[PRD]
# PRD: Leet con «Ejecutar» y «Enviar», como en LeetCode

## Overview

Hoy el modo Leet tiene una sola lista de casos. «Probar caso» lanza uno y «Probar todos» los lanza todos, pero nada dice si el algoritmo sirve para el problema completo. La pantalla mezcla además la ficha, el generador, las versiones, el comparador y el rendimiento.

Este cambio separa dos acciones, como en LeetCode:

- **Ejecutar** lanza solo **mis casos**, los que se ven y se editan.
- **Enviar** lanza los **casos juez**: cientos de casos ocultos, algunos muy grandes, con límite de tiempo. Devuelve un veredicto, por ejemplo «Respuesta incorrecta · 87 de 145 casos aprobados».

LeetCode no publica sus casos ocultos. Aquí se generan en el equipo a partir de la firma y los límites del problema, con una **solución de referencia** que calcula lo esperado, o llegan ya hechos en una ficha compartida.

El alcance es la versión Rust (`app/`). La interfaz Java no cambia.

### Decisiones del usuario

| Tema | Decisión |
| --- | --- |
| Origen de los casos juez | Generados con una referencia e importados en la ficha |
| Eficiencia | Límite de tiempo por caso, ajustable por problema |
| Pantalla | Rediseño estilo LeetCode; las funciones secundarias pasan al menú ⋯ |
| Calidad | Comprobaciones de `AGENTS.md` por historia; `.exe` y `e2e.ps1` al final |

## Goals

- Separar «mis casos» de los casos juez en los datos, en la ejecución y en la pantalla.
- Enviar 145 casos con una sola compilación y un solo proceso Java, en lugar de un proceso por caso.
- Dar uno de estos veredictos: Aceptado, Respuesta incorrecta, Tiempo límite excedido, Límite de memoria excedido, Error de ejecución o Error de compilación.
- Dejar en la barra superior tres controles: «Ejecutar», «Enviar» y ⋯.
- Conservar las sesiones, versiones, notas y fichas actuales, y que la app Java las siga leyendo.

## Quality Gates

Estos comandos deben terminar con código 0 en cada historia, desde `app/`:

- `cargo fmt --all -- --check`
- `cargo clippy --workspace --all-targets -- -D warnings`
- `cargo test --workspace`
- `npm run check`
- `npm test`
- `npm run build`

En las historias de interfaz, revisar además capturas de `node tools\capture.mjs` a 820 × 540 y 1140 × 720. No usan el ratón ni el teclado.

Solo en la última historia: `npm run build:exe` y `tools\e2e.ps1`, que corre en un escritorio aparte.

## User Stories

### US-001: Guardar los datos del juez aparte de la sesión

**Description:** Como usuario, quiero que cada problema recuerde su juez sin que el autoguardado se vuelva lento.

**Acceptance Criteria:**
- [ ] Un módulo nuevo `app/crates/core/src/judge.rs` define `Judge`: versión del formato, límite de tiempo (2000 ms por defecto), límites por parámetro, semilla, referencia (lenguaje y código), huella de los datos con que se generó y lista de casos.
- [ ] Cada caso juez guarda entrada, esperado y si es «solo de tiempo» (sin esperado).
- [ ] Se guarda en `workspace/judge/<id de sesión>.json` con `write_atomic` y la misma validación de id que `SessionStore`. El JSON de la sesión no cambia.
- [ ] Una sesión sin archivo de juez se abre con normalidad. Un archivo dañado se registra en el log, se conserva en disco y la sesión se abre sin juez.
- [ ] Borrar una sesión borra también su archivo de juez.
- [ ] Hay pruebas de ida y vuelta, archivo ausente, archivo dañado, id no válido y borrado.

### US-002: Ejecutar muchos casos en un solo proceso Java

**Description:** Como usuario, quiero que enviar 145 casos no arranque 145 máquinas virtuales.

**Acceptance Criteria:**
- [ ] `src/codebench/engine/JudgeRuntime.java` ejecuta en orden una lista de casos tipados y reutiliza las conversiones de `TypedRuntime`. Se añade a `SOURCES` en `app/crates/core/build.rs` y compila con `--release 11`.
- [ ] Crea una instancia de `Solution` por caso. Los campos estáticos se conservan entre casos, igual que en un solo proceso de LeetCode, y la ayuda lo explica.
- [ ] Escribe cada resultado en un archivo propio en cuanto termina el caso. Lo que imprima la solución no puede confundirse con un resultado.
- [ ] El límite se aplica a cada llamada al método; no cuenta la lectura de datos, el arranque ni la compilación. Un bucle infinito termina el proceso al superar el límite.
- [ ] Distingue tiempo excedido, `OutOfMemoryError` y cualquier otra excepción, con su mensaje y el índice del caso.
- [ ] El proceso no recibe los valores esperados.
- [ ] Hay pruebas en Java y Kotlin, incluidos `ListNode`, `TreeNode` y un método que modifica su argumento. `run_all` y sus fixtures no cambian.

### US-003: Dar un veredicto en el núcleo

**Description:** Como usuario, quiero saber si mi solución cumple y, si no, qué caso falló.

**Acceptance Criteria:**
- [ ] `Engine::submit` compila una vez, ejecuta los casos juez con US-002 y compara con `typed::equal`.
- [ ] Se detiene en el primer fallo y termina el proceso en curso. Informa de los casos aprobados antes del fallo y del total.
- [ ] Un caso «solo de tiempo» se supera si termina dentro del límite y sin excepción. El resultado indica cuántos hubo de ese tipo.
- [ ] El resultado incluye veredicto, aprobados, total, tiempo del caso más lento, tiempo total, memoria máxima medida y, si falló, entrada, esperado y obtenido.
- [ ] Informa del progreso, por ejemplo «Caso 40 de 145». Detener cancela el proceso y no produce veredicto.
- [ ] Hay una prueba por cada veredicto, una de cancelación y otra que comprueba con 145 casos que solo se lanza un proceso de ejecución.

### US-004: Definir los límites de cada parámetro

**Description:** Como usuario, quiero que la app proponga los límites a partir de las restricciones para no escribirlos dos veces.

**Acceptance Criteria:**
- [ ] Hay límites por parámetro según su tipo: rango para `int`; tamaño y rango de valores para `int[]`, `ListNode` y `TreeNode`; longitud y alfabeto para `String`; tamaño para `boolean[]`; tamaño, longitud y alfabeto para `String[]`.
- [ ] Los arreglos de enteros admiten las opciones «ordenado» y «sin repetidos».
- [ ] Se reconocen en el texto de restricciones formas como `1 <= nums.length <= 10^4`, `-10^9 <= nums[i] <= 10^9`, `1 <= k <= 100` y `0 <= s.length <= 5 * 10^4`, también con `≤` y separadores de miles.
- [ ] Lo que no se reconoce recibe un valor por defecto marcado como «sin confirmar». Nunca se descarta en silencio.
- [ ] Se rechazan límites invertidos, fuera del rango de `int`, tamaños mayores de 100 000 y «sin repetidos» con menos valores que elementos.
- [ ] Hay pruebas de cada tipo, de cada forma reconocida y de cada error.

### US-005: Generar los casos juez

**Description:** Como usuario, quiero que los casos cubran lo habitual, los bordes y los tamaños grandes para poner a prueba el algoritmo.

**Acceptance Criteria:**
- [ ] Genera 145 casos por defecto, ajustable de 20 a 500, repartidos en unos 60 % pequeños, 30 % de borde y 10 % de tamaño máximo.
- [ ] Los de borde incluyen, si los límites lo permiten, tamaño mínimo, valores extremos, todos iguales, ordenado, invertido y negativos con positivos.
- [ ] Admite todos los tipos de la firma: `int`, `boolean`, `String`, sus arreglos, `ListNode` y `TreeNode`.
- [ ] La misma semilla, firma y límites producen las mismas entradas. No hay entradas repetidas salvo que el dominio sea menor que la cantidad pedida; en ese caso se generan menos y se indica.
- [ ] Los casos van de menor a mayor tamaño, para que un fallo aparezca primero con una entrada legible.
- [ ] Usa un módulo aparte: `generator.rs` y sus fixtures de Java no cambian.
- [ ] El archivo de juez no supera 64 MB. Si se alcanza el tope, se reducen los casos grandes y se avisa.

### US-006: Calcular lo esperado con la referencia

**Description:** Como usuario, quiero aportar una solución correcta, aunque sea lenta, para que el juez sepa la respuesta.

**Acceptance Criteria:**
- [ ] La referencia puede ser el editor, una versión guardada o código pegado, en Java o Kotlin. Se guarda una copia que no cambia al editar la solución.
- [ ] Antes de generar, la referencia se prueba contra los casos propios que tengan esperado. Si falla alguno, se muestra cuál y no se crea el juez.
- [ ] Si la referencia lanza `IllegalArgumentException`, la entrada se considera no válida y se sustituye por otra, con un máximo de 10 intentos por caso. Sirve para condiciones como «hay exactamente una solución».
- [ ] La referencia dispone de 10 s por caso. Si los supera, el caso queda como «solo de tiempo».
- [ ] Cualquier otra excepción detiene la generación y muestra la entrada que la causó.
- [ ] Si menos del 80 % de los casos tiene esperado, se avisa antes de guardar.
- [ ] Cancelar o fallar conserva el juez anterior completo.

### US-007: Preparar el juez desde un solo diálogo

**Description:** Como usuario, quiero dejar listo el juez de un problema sin recorrer varios paneles.

**Acceptance Criteria:**
- [ ] «Preparar juez» muestra en un diálogo los límites detectados, la referencia, el límite de tiempo (de 500 a 15 000 ms) y el botón «Crear casos». Cantidad y semilla quedan en «Avanzado», plegado.
- [ ] Los límites sin confirmar se distinguen con texto, no solo con color.
- [ ] Muestra el progreso y se puede detener. Al terminar indica el total, los que son solo de tiempo y los descartados.
- [ ] Sin firma, el diálogo lo explica y ofrece ir a completarla.
- [ ] Si después cambian la firma o los límites, el juez se marca «desactualizado» y Enviar pide regenerarlo. Cambiar solo el límite de tiempo no obliga a regenerar.
- [ ] Sustituye al diálogo «Generar casos» para el juez. Añadir casos generados a los propios sigue disponible en el menú ⋯.

### US-008: Rediseñar la pantalla de Leet

**Description:** Como usuario, quiero ver solo el enunciado, el código y los casos, como en LeetCode.

**Acceptance Criteria:**
- [ ] La barra superior tiene exactamente «Ejecutar», «Enviar» y ⋯. Mientras algo corre, el botón que lo inició pasa a ser «Detener».
- [ ] A la izquierda hay dos pestañas: «Enunciado» y «Envíos». El enunciado y las restricciones se ven con formato y se editan con un botón «Editar». Notas y firma siguen accesibles desde ese panel.
- [ ] A la derecha está el editor. Debajo hay dos pestañas: «Casos de prueba» y «Resultado».
- [ ] El menú ⋯ contiene Preparar juez, Versiones, Comparar versiones, Generar casos propios, Rendimiento, Consola, Ejecutar main, Copiar solución, Exportar problema, Abrir original y Ayuda.
- [ ] Se retiran la lista de ejemplos y «Probar ejemplo» del panel izquierdo; los ejemplos aparecen marcados en «Casos de prueba».
- [ ] A 820 × 540, el panel izquierdo se puede ocultar y ningún control se solapa ni queda fuera de la ventana.
- [ ] Se cuentan los controles visibles al abrir la misma sesión antes y después. El recuento nuevo es menor y queda anotado en este PRD.
- [ ] `Leet.svelte` (1052 líneas) se divide: la ejecución y el envío pasan a un módulo propio con pruebas.

### US-009: Ejecutar solo mis casos

**Description:** Como usuario, quiero que «Ejecutar» lance mis casos y me muestre la diferencia con lo esperado.

**Acceptance Criteria:**
- [ ] «Casos de prueba» muestra una pestaña por caso («Caso 1», «Caso 2», +) con un campo por parámetro cuando hay firma. Permite añadir, duplicar, renombrar y borrar.
- [ ] «Ejecutar» lanza todos los casos propios y nunca los del juez. «Probar solo este» está en el menú de cada caso.
- [ ] «Resultado» muestra el estado general y, por caso, entrada, esperado, obtenido y lo que imprimió la solución.
- [ ] Un caso tipado sin esperado usa la respuesta de la referencia, rotulada «Esperado según la referencia», sin guardarla como dato del usuario. Sin referencia se muestra lo obtenido como «Sin esperado» y no cuenta como fallo.
- [ ] Un error de compilación muestra el mensaje y permite ir a la línea.
- [ ] Los casos antiguos escritos como expresión Java o Kotlin se siguen pudiendo ejecutar y editar.

### US-010: Enviar la solución

**Description:** Como usuario, quiero enviar mi solución y saber si es correcta y suficientemente rápida.

**Acceptance Criteria:**
- [ ] «Enviar» ejecuta los casos juez y muestra el veredicto en «Resultado» con «X de Y casos aprobados», el tiempo del caso más lento, el límite y la memoria.
- [ ] Si no hay juez, «Enviar» abre «Preparar juez» y explica por qué. No muestra un veredicto basado en los casos propios.
- [ ] Durante el envío se ve el avance y se puede detener.
- [ ] Un fallo muestra entrada, esperado y obtenido del primer caso fallido. Los valores de más de 2000 caracteres se recortan con «Copiar completo».
- [ ] «Añadir a mis casos» copia ese caso a los propios una sola vez. Si la entrada supera 100 KB, la opción se desactiva y explica el motivo.
- [ ] Si se edita el código después de enviar, el veredicto se marca como anterior.
- [ ] «Aceptado» aclara que se refiere a los casos locales y, si los hay, cuántos fueron solo de tiempo.

### US-011: Consultar mis envíos

**Description:** Como usuario, quiero revisar mis intentos y recuperar el código de uno anterior.

**Acceptance Criteria:**
- [ ] Cada envío terminado se guarda en `workspace/submissions/<id de sesión>.json` con fecha, lenguaje, veredicto, aprobados, total, tiempo, memoria y código. Los detenidos no se guardan.
- [ ] Se conservan los 50 más recientes por problema. Borrar la sesión los borra.
- [ ] La pestaña «Envíos» los lista del más reciente al más antiguo y permite ver el código de cada uno.
- [ ] «Cargar en el editor» sustituye el código y ofrece Deshacer, igual que al cargar una versión. Si el lenguaje es distinto, también cambia el de la sesión, y Deshacer restaura ambos.
- [ ] El envío se registra además en `history.db` con tipo `submit`, sin cambiar su esquema.

### US-012: Compartir una ficha con sus casos juez

**Description:** Como persona que prepara ejercicios, quiero compartirlos con su juez para que otra persona solo tenga que resolverlos.

**Acceptance Criteria:**
- [ ] Al exportar se puede marcar «Incluir casos juez». Se añaden en una clave opcional `judge` con casos, límites y límite de tiempo; `formatVersion` sigue en 1.
- [ ] La referencia, las notas, las versiones y los envíos nunca se exportan. El diálogo lo indica.
- [ ] Al importar una ficha con `judge` se validan todos sus casos contra la firma. Si alguno no es válido, se rechaza la ficha completa e indica cuál.
- [ ] Un juez importado permite enviar sin referencia.
- [ ] Una ficha sin `judge` se importa como hoy, y una con `judge` se abre en la app Java, que ignora esa clave. Ambas cosas tienen prueba.
- [ ] La descarga por URL mantiene su tope de 4 MB y, al superarlo, el mensaje sugiere importar el archivo.

### US-013: Traer el ejemplo listo para enviar

**Description:** Como usuario nuevo, quiero probar «Ejecutar» y «Enviar» sin preparar nada.

**Acceptance Criteria:**
- [ ] La sesión de ejemplo nueva incluye firma y un juez ya creado, en Java y en Kotlin.
- [ ] El código de ejemplo es aceptado. Una prueba con una variante incorrecta da «Respuesta incorrecta».
- [ ] Las sesiones de ejemplo ya guardadas no se modifican, y los fixtures de `Session::sample` generados desde Java siguen pasando.

### US-014: Ajustar atajos, textos y ayuda

**Description:** Como usuario, quiero que los atajos y la ayuda correspondan a las acciones nuevas.

**Acceptance Criteria:**
- [ ] Ctrl+Enter ejecuta mis casos y Ctrl+Shift+Enter envía. Ctrl+F2 detiene. El resto de atajos no cambia.
- [ ] `AGENTS.md` se actualiza: su regla actual dice que Ctrl+Enter prueba el caso seleccionado.
- [ ] Los textos nuevos están en `app/i18n/extra.es.json` y `extra.en.json`, con las mismas claves en ambos. Los archivos generados desde Java no se editan a mano.
- [ ] `ayuda/leet.html` y `ayuda/atajos.html` explican Ejecutar, Enviar, los veredictos, la referencia, los casos solo de tiempo y los campos estáticos.
- [ ] El texto de privacidad menciona las carpetas `workspace\judge` y `workspace\submissions`.

### US-015: Validar el recorrido completo

**Description:** Como usuario, quiero recibir un `.exe` comprobado de principio a fin.

**Acceptance Criteria:**
- [x] `tools\e2e.mjs` cubre crear un problema, ejecutar mis casos, preparar el juez, enviar y recibir Aceptado, Respuesta incorrecta y Tiempo límite excedido, añadir el caso fallido, cargar un envío y reabrir la sesión.
- [x] El recorrido se hace en Java. En Kotlin se comprueban al menos Ejecutar y Enviar.
- [x] Se abre una sesión guardada antes del cambio y conserva código, casos, versiones y notas. La app Java la vuelve a leer después.
- [x] Se comprueba que OnliCode abre y ejecuta un proyecto.
- [x] Se registran en este PRD los tiempos de un envío de 145 casos y el recuento de controles.

**Resultados (28 de diciembre de 2026, `tools\e2e.ps1`, JDK 11).** Problema con `arr: int[]` de hasta 100 000 elementos y límite de 2 s por caso. «Juzgado» va del primer caso al veredicto, sin la compilación.

| Envío de 145 casos | Veredicto | Juzgado | Caso más lento | Memoria |
| --- | --- | --- | --- | --- |
| Java, O(n log n) | Aceptado, 145 de 145 | 0,8 s | 44 ms | 171,2 MB |
| Kotlin, O(n log n) | Aceptado, 145 de 145 | 0,9 s | 51 ms | 172,2 MB |
| Java, `return false` | Respuesta incorrecta en el primer caso | — | 0,00 ms | 1,5 MB |
| Java, O(n²) | Tiempo límite excedido, 131 de 145 | 2,2 s | 2001 ms | 3,0 MB |

Preparar el juez de 145 casos tardó 3,4 s y enviar la solución aceptada en Java, con compilación, 2,7 s.

**Controles visibles.** Sobre la misma sesión, 43 antes del rediseño y 27 después (US-008). En un problema recién creado con dos casos, el recorrido cuenta 24.


## Functional Requirements

- FR-1: «Ejecutar» usa solo los casos propios. «Enviar» usa solo los casos juez.
- FR-2: Los casos juez no aparecen en la lista de casos propios. Solo se revela el primero que falla.
- FR-3: Un envío compila una vez, usa un único proceso de ejecución y se detiene en el primer fallo.
- FR-4: «Aceptado» exige superar todos los casos juez dentro del límite.
- FR-5: Sin juez, o con el juez desactualizado, no se emite ningún veredicto.
- FR-6: Las respuestas esperadas proceden de la referencia o de una ficha importada. La app no las inventa ni las descarga de LeetCode.
- FR-7: La generación del juez es reproducible y no deja un juez a medias.
- FR-8: Solo hay una ejecución activa a la vez, sea ejecutar, enviar, generar o comparar.
- FR-9: Todas las funciones actuales conservan un acceso desde la interfaz.
- FR-10: Todo texto y nombre accesible existe en español e inglés.

## Non-Goals

- Descargar enunciados o casos de leetcode.com, ni enviar soluciones a su servidor.
- Incluir un catálogo de problemas; solo se incluye el ejemplo.
- Estimar la complejidad O(n) del algoritmo.
- Tipos nuevos en la firma, como `int[][]`, `long`, `double`, `char` o `List<Integer>`.
- Problemas con varias respuestas válidas o en cualquier orden, y problemas de diseño de clases como `LRUCache`.
- Comparar con otros usuarios («más rápido que el 90 %»).
- Aislar el código por seguridad. Como hoy, se ejecuta con los permisos del usuario.
- Cambiar la interfaz Java u OnliCode.

## Technical Considerations

**Orden sugerido.** US-001 a US-003 (base), US-004 a US-007 (creación del juez), US-008 a US-011 (pantalla y envío), US-012 a US-015 (compartir, ejemplo y cierre). US-008 solo depende de US-007 para el acceso a «Preparar juez».

**Código que se reutiliza.**

- `app/crates/core/src/engine/mod.rs`: `compile`, `Workdir`, `prepare`, `node_sources`.
- `app/crates/core/src/typed.rs`: `validate`, `arguments`, `equal`.
- `app/crates/core/src/process.rs`: `Cancel`, `Spec`.
- `app/src-tauri/src/commands/leet.rs`: `work`, `Tools`, `record`.
- `app/ui/src/screens/leet/Leet.svelte`: `replaceCode` y su Deshacer.

**Parar en el primer fallo.** El proceso no conoce lo esperado, así que el núcleo lee los resultados a medida que se escriben y termina el proceso cuando uno no coincide. Hay que distinguir esa parada de la que pide el usuario.

**Por qué un archivo aparte.** La sesión completa se envía y se guarda 700 ms después de cada edición. Con cientos de casos grandes, eso haría lento escribir. Además, la app Java perdería al guardar cualquier clave de la sesión que no conozca.

**Límite de tiempo.** Depende del equipo y del arranque en frío de la JVM. Se debe medir cada llamada dentro del proceso y calentar con un caso pequeño que no cuente. El mismo límite puede dar veredictos distintos en equipos distintos.

**Fiabilidad.** Un juez vale lo que valga su referencia. Por eso se comprueba antes contra los casos propios.

**Documentación.** Antes de cambiar APIs de terceros, consultar Context7, como pide `AGENTS.md`.

## Success Metrics

- Un envío de 145 casos con una solución O(n) tarda menos de 10 s en Java, sin contar la compilación, en el equipo del usuario. Es un objetivo; se mide en US-015.
- En un problema con tamaño máximo de 100 000, una solución O(n²) recibe «Tiempo límite excedido» y una O(n) recibe «Aceptado», ambas con 2 s por caso.
- La barra superior tiene 3 controles y el total visible es menor que el de la medición previa.
- El 100 % de las sesiones y fichas anteriores probadas se abre sin pérdida de datos.
- Crear el juez de un problema con firma y restricciones reconocibles requiere como máximo elegir la referencia y pulsar «Crear casos».

## Open Questions

- ¿Conviene un PRD posterior para `int[][]`, `long`, `double` y `List<...>`? Muchos problemas de LeetCode los usan y con la firma actual no se pueden enviar.
- ¿Conviene añadir después la comparación «en cualquier orden»? Hoy un problema que la admita podría dar un falso «Respuesta incorrecta».
[/PRD]
