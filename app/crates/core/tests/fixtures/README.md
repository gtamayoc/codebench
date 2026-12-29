# Fixtures de referencia

Datos de referencia congelados. Los escribió la app Java, de la que viene CodeBench, y fijan el comportamiento y los
formatos que hay que conservar: por ejemplo, los archivos que ya tienen los usuarios.

## Cambiar un fixture

No hay generador: se editan a mano, y solo cuando cambia a propósito lo que fijan. El commit dice por qué.

- `help.json` guarda el texto de las páginas de `ayuda/`. Al cambiar una página, se actualiza también aquí.
- Se comparan byte a byte: el editor no debe cambiar los finales de línea ni los espacios.

El generador original y la app Java están en la etiqueta `java-final`.

## Contenido

| Archivo | Qué fija | Historia |
| --- | --- | --- |
| `data/` | Sesiones, `state.json`, `config.json`, `onlicode-state.json` y la ficha exportada `problem.codebench.json` | US-004, US-005, US-006 |
| `compatibility.json` | Entradas antiguas o dañadas y lo que Java reescribe | US-004, US-005 |
| `onlicode.json` | Claves de proyecto y los 50 paneles que se recuerdan | US-005 |
| `history.json` | Esquema, modo WAL y filas de `history.db` | US-005 |
| `problems.json` | Importar fichas y normalizar enlaces de LeetCode | US-006 |
| `harness.json` | Harness Java y Kotlin, imports, nodos y archivos `case-N.json` | US-009, US-010 |
| `diagnostics.json` | Errores del compilador por línea | US-009 |
| `typed.json` | Datos tipados, comparación de resultados, firmas y JSON | US-006, US-010 |
| `random.json`, `generator.json` | `java.util.Random` y el generador de casos | US-011 |
| `stats.json` | Estadísticas, redondeo y veredictos | US-011 |
| `markdown.json` | HTML, casillas y contadores de notas | US-018 |
| `note-editing.json` | Formato de cada fragmento de una nota y lo que escribe cada botón. Solo lo lee la interfaz (`ui/src/lib/notes/notes.test.ts`) | US-018 |
| `help.json` | Texto de las páginas, búsqueda y plegado de acentos. Solo lo lee la interfaz (`ui/src/lib/help.test.ts`) | US-024 |
| `format.json` | `Texts.format` con sus argumentos | US-014 |

## Comportamientos de Java que se conservan

- En las expresiones regulares, `\s` y `\d` solo cubren ASCII; en la `regex` de Rust cubren Unicode. `.` tampoco casa
  con `U+0085`, `U+2028` ni `U+2029`.
- `String.trim` solo quita hasta `U+0020`; `str::trim` de Rust quita también espacios Unicode.
- Las posiciones y longitudes (`utf16Offset`, `chars`, fragmentos de la ayuda) cuentan unidades UTF-16.
- `String.format("%.2f", x)` redondea hacia arriba la escritura decimal (`1.005` da `1.01`); `format!` no.
- `MessageFormat` escribe los números con separador de millares (`5,000 ms`), también en español.
- `onlicode-state.json` conserva un `lastMode` desconocido.
- El generador acepta `-2147483648` como mínimo aunque pase del límite (`Math.abs` se desborda).
