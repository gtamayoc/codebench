# PRD: Paleta y tipografía de CodeBench Desktop

## Overview

Dar a CodeBench una apariencia oscura y serena con superficies carbón, azul pizarra para las acciones y una fuente original para la interfaz. **CodeBench Sans** es el nombre provisional de la familia. Se diseñará desde cero y se distribuirá gratuitamente bajo **SIL Open Font License 1.1**. El alcance visual abarca Lanzador, Leet, OnliCode, Notas y sus diálogos. [Guía de la licencia OFL para diseñar fuentes](https://openfontlicense.org/how-to-apply-the-ofl/)

## Goals

- Dar prioridad al código mediante superficies neutras y acentos apagados, reservando el color para acciones, foco y resultados.
- Crear una sans serif de proporciones abiertas, trazos sencillos y buena lectura a 12 y 13 pt. Aplicarla a menús, botones, títulos, pestañas y etiquetas.
- Alcanzar 4,5:1 para texto activo y 3:1 para foco y bordes necesarios para identificar controles. [Referencia de contraste del W3C](https://www.w3.org/TR/WCAG22/#contrast-minimum)

## Quality Gates

Estos comandos deben pasar en cada historia desde la raíz del repositorio.

- `javac --release 11 -encoding UTF-8 -cp "lib/*" -d out -sourcepath src src/codebench/Main.java tools/EditorUndoCheck.java`
- `java "-Djava.awt.headless=true" -cp "out;lib/*" EditorUndoCheck`

En historias visuales, abrir Swing con `.\CodeBench.bat` y revisar con teclado y ratón al **100 % y 150 %** de escala de Windows. Usar los tamaños mínimos lógicos de Leet (**820 × 540**) y OnliCode (**780 × 500**) y una ventana de **1140 × 720** en una pantalla que admita esas dimensiones. Revisar las etiquetas y el foco en español e inglés.

Al integrar la fuente, generar el portable con `.\CodeBench.bat export` como parte de la comprobación de empaquetado.

## User Stories

### US-001: Aplicar la paleta oscura

**Description:** Como usuario, quiero distinguir las acciones y los resultados con colores discretos para mantener la atención en el código.

**Acceptance Criteria:**

- [ ] `Theme.java` define los colores del PRD. El lanzador, los paneles y los diálogos reutilizan los mismos roles de superficie, texto, foco y selección.
- [ ] El botón principal alcanza al menos 4,5:1 en reposo, al pasar el puntero y al pulsar. El contorno de foco de 2 unidades lógicas se distingue del relleno y de la selección.
- [ ] Cada resultado existente se identifica mediante su icono o etiqueta además del color. Las categorías del resaltado Java y Kotlin conservan su significado y su contraste sobre el editor, incluida la selección.

### US-002: Diseñar la cara Regular de CodeBench Sans

**Description:** Como usuario, quiero una letra propia que se lea con facilidad en etiquetas pequeñas.

**Acceptance Criteria:**

- [ ] Los contornos y el espaciado se crean en un archivo fuente editable. Una muestra al tamaño real usa «Ejecutar», «Casos de prueba», «Configuración» y «Execution results».
- [ ] Las letras tienen aperturas amplias en `a`, `c` y `e`. Un corte ligeramente inclinado en las terminaciones de `c` y `e` da continuidad al diseño. Se distinguen `0/O` y `1/l/I` a 12 pt.
- [ ] El TTF estático Regular cubre el alfabeto, cifras, acentos y signos de los textos de interfaz en español e inglés. Se verifican `áéíóúüñÁÉÍÓÚÜÑ¿¡` y la puntuación presente en ambas traducciones.

### US-003: Completar el peso Bold y la distribución de la familia

**Description:** Como usuario, quiero encabezados que se distingan con claridad y una fuente libre que pueda reutilizar.

**Acceptance Criteria:**

- [ ] Bold tiene contornos propios y comparte proporciones, línea base y altura de línea con Regular.
- [ ] Ambos TTF se pueden regenerar mediante un procedimiento documentado a partir de los archivos editables.
- [ ] La distribución incluye Regular, Bold, el aviso de autoría y el texto de OFL 1.1 con los datos del titular correspondiente.

### US-004: Integrar la tipografía en Swing

**Description:** Como usuario, quiero ver la misma interfaz al abrir el proyecto o utilizar el ejecutable portable.

**Acceptance Criteria:**

- [ ] El arranque local y el portable cargan ambos pesos en un equipo sin la fuente instalada y sin conexión. El portable se comprueba desde otra carpeta.
- [ ] Regular se usa a 13 pt en controles y a 12 pt en ayudas. Bold se usa a 13 pt en encabezados de panel y a 16 pt en títulos de diálogo. Si falla un recurso, la interfaz abre con Inter, Segoe UI o `SansSerif`, en ese orden de disponibilidad.
- [ ] Los controles principales caben en los tamaños de revisión. **Ejecutar** y **Detener** ocupan el mismo espacio. Los divisores mantienen su ajuste con el ratón y los controles actuales de los paneles siguen disponibles.
- [ ] El código, la consola y las cifras de métricas conservan su tratamiento monoespaciado. Las fuentes de edición y lectura elegidas en Notas siguen aplicándose al reabrir.

## Functional Requirements

1. **FR-1.** Aplicar la paleta por función. Usar el borde interactivo solo cuando el contorno sea necesario para identificar el control.

   | Función | Colores |
   |---|---|
   | Ventana / panel / superficie elevada | `#191A1C` / `#202225` / `#282B2F` |
   | Texto principal / secundario / enlace | `#DADDE1` / `#A8B0B9` / `#A4B7CB` |
   | Separador tenue / borde interactivo / foco | `#363A3F` / `#828C97` / `#8A9FB6` |
   | Superficie al pasar el puntero / al pulsar | `#303439` / `#373C42` |
   | Acción principal normal / puntero / pulsada | `#415973` / `#4A627D` / `#384E65`, texto `#EEF0F2` |
   | Selección / deshabilitado | `#334052` / fondo `#222428` y texto `#838B94` |
   | Éxito / aviso / error | `#95B39D` / `#BAA47E` / `#CB9797` |
   | Fondo de éxito / fondo de error | `#25312B` / `#32282B` |

2. **FR-2.** Usar azul grisáceo `#9FB2CA` para palabras clave, arena `#C0AC90` para tipos y números, salvia `#9BB2A3` para cadenas, gris `#A7AFB8` para comentarios y malva `#B5A5C1` para anotaciones. Usar `#272A30` para la línea actual y `#383229` / `#443E32` para coincidencias de búsqueda y coincidencia activa. Comprobar el contraste sobre los fondos que se dibujen en el editor.
3. **FR-3.** Usar unidades lógicas de Swing. Dar a botones y campos una altura objetivo de 32, ajustable a las métricas de fuente. Mantener paneles rectos, bordes de 1, radio de 4 en botones pintados y margen interior de 12 en tarjetas de ajustes.
4. **FR-4.** Cargar Regular y Bold desde recursos locales. Hacer que la nueva familia se aplique de forma predeterminada a la interfaz y que los símbolos de los iconos conserven su fuente o dibujo actual.

## Non-Goals

- Animaciones nuevas, tema claro global y ampliación de las preferencias de densidad o tamaño.
- Cambios de compilación, ejecución de soluciones, comparación, sesiones, edición o persistencia de datos.

## Technical Considerations

- Reusar `Theme`, `ActionButton`, `FocusRing` y `Card`. Cargar los TTF antes de resolver las fuentes de `Theme`. Incluirlos con su licencia en `CodeBench.bat` y `tools/build-export.ps1`. Este trabajo requiere modificar la inicialización visual y el empaquetado. [API Font de Java 11](https://docs.oracle.com/en/java/javase/11/docs/api/java.desktop/java/awt/Font.html)
- El tamaño de editor se guarda en Ajustes. Conectar ese valor con el renderizado de código es un cambio de comportamiento aparte.

## Success Metrics

- Los tres estados del botón principal alcanzan **5,51:1** o más según el cálculo de la paleta. El texto secundario alcanza **6,48:1** sobre la superficie elevada.
- Regular y Bold se cargan en ambos arranques. La interfaz conserva sus acciones y etiquetas completas en la matriz de tamaños y escalas acordada.

## Open Questions

- Confirmar el nombre definitivo de la familia al revisar su primera muestra.
