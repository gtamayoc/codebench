# PRD: Optimización de la UI (segunda pasada, Java Swing + UI Taste)

## Overview
Completar la primera pasada de UI Taste (commit 4a56167) en CodeBench Desktop. Es un ajuste
de la interfaz existente, no un rediseño: se conserva la paleta, el tema oscuro y la
identidad actual. Se corrigen la barra superior, la densidad, las tablas en ventanas
estrechas, los estados vacíos, los atajos de teclado y el resaltado de Kotlin.

## Goals
- Textos de la interfaz en español con las etiquetas acordadas (Ejecutar, Ejecutar todos, Comparar).
- Barra superior legible a 820 px sin solapamientos.
- Tablas de casos y de comparación usables a 820 px, con la columna de veredicto visible.
- Estados vacíos que expliquen qué hacer.
- Atajos de teclado: Ctrl+Enter, Ctrl+Shift+Enter, Ctrl+Shift+C.
- Resaltado de sintaxis separado por lenguaje (Java y Kotlin).

## Quality Gates
These commands must pass for every user story:
- `javac -encoding UTF-8 -cp "lib/*" -d out -sourcepath src src/codebench/Main.java` - compila sin errores
- Verificación de render: capturas de la ventana a 820x540 y 1140x720, con todos los paneles visibles

Para historias visuales, la captura debe revisarse a ojo; compilar no es prueba visual.

## User Stories

### US-001: Etiquetas en español
**Description:** As a user, I want the main actions named in Spanish so that the interface is consistent.

**Acceptance Criteria:**
- [x] "Run" pasa a "Ejecutar", "Run All" a "Ejecutar todos" y "Compare" a "Comparar", con sus tooltips.
- [ ] Idioma dinámico con selector en configuración (pendiente de decisión, ver Open Questions).

### US-002: Barra superior sin solapamientos
**Description:** As a user, I want the top bar to fit small windows so that no control covers another.

**Acceptance Criteria:**
- [x] Tres filas: título y ventana, acciones de ejecución y sesión, paneles.
- [x] Ajustes y lenguaje de la solución en el centro de la primera fila (el selector de idioma de la interfaz pasó a Ajustes).
- [x] JDK y "+ JDK" pasan a una segunda fila de la barra del editor, debajo de Versión (a 820 px, en la cabecera se cortaban).
- [x] A 820 px no hay solapamiento (verificado por captura).

### US-003: Tablas usables a 820 px
**Description:** As a user, I want the test and comparison tables readable in narrow windows.

**Acceptance Criteria:**
- [x] Columnas con ancho mínimo y reparto del ancho disponible.
- [x] El panel lateral se desplaza en ventanas bajas.
- [x] Panel lateral con divisor ajustable (JSplitPane, commit 28f1ac1): a 1140 px la tabla de casos muestra la columna Estado completa.
- [ ] Columna Veredicto de Comparar visible a 820 px: no verificada en captura en esta pasada (la tabla de casos a 820 px se desplaza en horizontal).

### US-004: Estados vacíos con acción
**Description:** As a user, I want empty states to tell me what to do next.

**Acceptance Criteria:**
- [x] Tabla de casos sin filas: "Sin casos de prueba. Pulsa Añadir para crear el primero."
- [x] Resultados antes de ejecutar: indica Ctrl+Enter y Ctrl+Shift+Enter.
- [x] Diálogo de sesiones vacío (ya implementado en 4a56167).

### US-005: Atajos de teclado
**Description:** As a user, I want keyboard shortcuts for the main actions.

**Acceptance Criteria:**
- [x] Ctrl+Enter ejecuta la solución.
- [x] Ctrl+Shift+Enter ejecuta todos los casos.
- [x] Ctrl+Shift+C abre Comparar.
- [x] Los atajos funcionan con el foco en el editor (mapa de la ventana).
- [x] Los botones de ventana reciben foco con Tab y se pulsan con Enter o Espacio.
- [x] Ajustes muestra la lista de atajos y el acceso a Privacidad.

### US-006: Resaltado por lenguaje
**Description:** As a Kotlin user, I want Kotlin keywords highlighted correctly.

**Acceptance Criteria:**
- [x] `fun`, `val`, `var`, `when`, `object`, `data`, `override` se resaltan en Kotlin.
- [x] En Java, `fun` no se resalta y el resaltado Java no cambia.
- [x] Al cambiar de lenguaje, el editor vuelve a resaltar.

### US-007: Comparar como modal
**Description:** As a user, I want Compare to stay a modal window with a clear behavior.

**Acceptance Criteria:**
- [x] Comparar sigue siendo modal (decisión del usuario).
- [x] Comportamiento revisado y documentado (ver "Comparar: comportamiento modal").

## Functional Requirements
- FR-1: Ctrl+Enter, Ctrl+Shift+Enter y Ctrl+Shift+C ejecutan sus acciones desde cualquier foco de la ventana.
- FR-2: Los botones de ventana tienen nombre accesible y se pulsan con teclado.
- FR-3: Los cambios visuales no modifican la lógica de ejecución, persistencia ni comparación.
- FR-4: El resaltado de Java y el de Kotlin son reglas separadas.

## Non-Goals
- No se cambia la paleta de colores ni el tema oscuro actual.
- No se copia el estilo iOS ni Material de forma literal.
- No se añaden animaciones.
- No se convierte Comparar en panel.

## Technical Considerations
- Swing no redondea campos de texto ni tablas: limitación documentada.
- El panel lateral usa un contenedor con altura preferida calculada desde sus tarjetas.
- Implementado: JSplitPane horizontal entre editor y panel lateral (divisor arrastrable, panel lateral entre 380 y 520 px según la ventana, editor a todo el ancho si no hay paneles laterales abiertos).
- Limitación: el ajuste del divisor se verifica con capturas offscreen; el arrastre con ratón no se ha probado de forma interactiva.

## Success Metrics
- Ninguna captura muestra solapamientos a 820 px.
- Atajos verificados en el mapa de entrada.
- Resaltado Kotlin distinto del Java en palabras clave.

## Open Questions
- Modo claro: pendiente para una iteración posterior (decisión del usuario: solo oscuro por ahora).
- Columna Veredicto de Comparar a 820 px: pendiente de verificación visual.
- Idioma de la interfaz: el cambio se aplica al reiniciar la aplicación (no en caliente).

## Resueltas en esta iteración
- Idioma dinámico: selector de idioma (Español/English) en Ajustes; los textos salen de Messages.java y Messages_en.java con las mismas 173 claves.
- Estilo: se adopta un estilo tipo IDE con los colores de macOS en modo oscuro; no se copia iOS.
- Configuración, atajos y privacidad: ventana Ajustes (idioma, lista de atajos y acceso a Privacidad).

## Decisiones confirmadas (segunda iteración)

- Idioma: los textos salen del código a codebench.i18n (Messages.java en español, Messages_en.java en inglés). El selector de idioma está en Ajustes.
- Modo: solo oscuro por ahora, con paleta inspirada en los colores de sistema de macOS (modo oscuro). Modo claro en una iteración posterior.
- Estilo: macOS. Controles de ventana como círculos de color a la izquierda (cerrar, minimizar, maximizar).
- Privacidad: todo es local. No hay llamadas de red en el código (comprobado). Ventana Privacidad con qué se guarda, dónde y cómo borrarlo. Se accede solo desde Ajustes (el botón de la barra se quitó para reducir controles).

## Comparar: comportamiento modal
- Comparar es una ventana modal: mientras está abierta, la ventana principal no recibe entrada. Es la decisión del usuario, para no cambiar la navegación.
- Inconveniente real: durante la comparación (5 repeticiones por versión) no se puede editar el código. Se mantiene por ahora; si molesta, la alternativa es ejecutar la comparación sin modal.
- Cerrar la ventana durante una comparación en curso se documenta como pendiente de revisión.
