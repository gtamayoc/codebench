# Sistema de diseño

Cómo se ve y se comporta la interfaz de CodeBench. Los valores exactos están en el código, que es lo que manda:

| Qué | Dónde |
|---|---|
| Colores, tipografía, botones y campos | `app/ui/src/app.css` |
| Colores del código | `app/ui/src/components/CodeEditor.svelte` |
| Colores de las notas, en oscuro y en claro | `app/ui/src/components/notes/NotesPanel.svelte` |
| Tamaño de cada ventana y su mínimo | `layout_of`, en `app/src-tauri/src/commands/shell.rs` |

## Idea general

Un editor oscuro para sesiones largas. El fondo casi negro deja el protagonismo al código y a los resultados, y los colores son apagados: solo destaca lo que pide atención.

- **Profundidad con bordes, no con sombras.** Líneas de 1 px (`--outline`) y cambios de tono entre superficies.
- **Un solo tema, oscuro.** El fondo claro existe solo para el contenido de las notas.
- **Cada dato aparece una vez.** Lo que se oculta sigue teniendo un camino para llegar a él.

## Colores

| Variable | Uso |
|---|---|
| `--background` | Marco, barra lateral, barra de título, barra inferior y campos de texto |
| `--surface` | Editor, paneles y pestañas |
| `--surface-high` | Pestaña activa, avisos, menús y listas desplegables |
| `--surface-hover`, `--surface-pressed` | Cursor encima y botón pulsado |
| `--outline`, `--control-border` | Separadores y borde de los campos |
| `--text`, `--text-muted` | Texto principal y secundario |
| `--disabled-text`, `--disabled-fill` | Controles desactivados |
| `--accent` | Foco, cursor y marca de lo activo |
| `--accent-fill`, `--on-accent` | Botón principal y su texto |
| `--accent-text` | Enlaces y títulos pequeños |
| `--success`, `--error`, `--warning` | Estado. `--success-fill` y `--error-fill` son sus fondos |
| `--selection` | Texto y filas seleccionadas |

El texto que se lee debe llegar a un contraste de 4,5:1 sobre su fondo. Hoy lo cumplen el texto principal, el secundario, los de estado y los del código sobre las tres superficies. `--disabled-text` baja a 4,1:1 sobre `--surface-high`: no se usa para texto que haya que leer.

El color nunca va solo: cada estado lleva también un icono o una palabra.

## Tipografía

- **Interfaz:** CodeBench Sans, en `assets/fonts/`, con 13 px de base, 12 px para lo secundario, 14 px para el nombre de la ventana y 16 px para el título de los diálogos.
- **Código, datos y consola:** JetBrains Mono si está instalada; si no, Consolas.

## Medidas

- Separaciones en múltiplos de 2 px, con 4, 6, 8 y 10 como las más usadas.
- Botones de 32 px de alto; los pequeños, de 24. Radio de 3 o 4 px.
- Barra lateral de 48 px, con botones de 34 y una marca de 2 px en el activo.
- Todo cabe sin recortes en el tamaño mínimo de cada ventana: 820×540 en Leet y 780×500 en OnliCode.

## Componentes

- **Botón principal:** uno por zona (Enviar en Leet, Ejecutar en OnliCode). Los demás son transparentes.
- **Ejecutar y Detener:** el botón que empieza una ejecución pasa a ser Detener en el mismo sitio.
- **Menú ⋯:** las acciones menos usadas de cada zona, con su atajo al lado.
- **Indicador de ejecución:** icono y estado breve. El detalle está en la pestaña Resultado.
- **Avisos:** abajo a la derecha, de uno en uno, para lo que no pide una decisión. Pueden llevar una acción, como Deshacer.
- **Diálogos:** para lo que sí la pide. En una confirmación que borra, el foco empieza en Cancelar.
- **Consola:** conserva las últimas 2000 líneas. Un texto como `Archivo.java:6` lleva a esa línea.
- **Divisores:** se arrastran, y también se pueden enfocar con el teclado.

## Comportamiento

- Al abrir un proyecto de OnliCode por primera vez solo se ven el Explorador y el Editor. Cada proyecto recuerda sus paneles.
- El punto junto al nombre del archivo indica cambios sin guardar. «Guardado» dura dos segundos; «Error al guardar» se queda hasta resolverlo.
- El Explorador oculta `*.class`, `*.pyc` y `__pycache__`, pero no los borra. Al eliminar una carpeta dice cuántos se irán con ella.
- Un control que no se puede usar se desactiva; no desaparece.
- Todo control tiene nombre accesible y foco visible, y se alcanza con el teclado, salvo los botones de la ventana.
- Si Windows pide menos movimiento, no hay animaciones.
- Compilar, ejecutar y leer el disco se hacen fuera del hilo de la ventana.
- Todo texto nuevo va en `app/i18n/`, en español y en inglés.
