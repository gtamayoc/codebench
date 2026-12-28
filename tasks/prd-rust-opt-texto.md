# PRD: Optimización Rust — JSON, Markdown e internacionalización

## Overview
Cubre `app/crates/core/src/json.rs` (464 líneas), `markdown.rs` (478) e `i18n.rs` (106). `json.rs` es el lector y escritor de JSON compatible con la app Java: su salida debe ser idéntica byte a byte. `markdown.rs` renderiza las notas. `i18n.rs` carga los textos de `app/i18n/`, que se generan desde la app Java con `tools/GoldenDump.java`.

Hallazgos pendientes: UTL-03, UTL-04 (parte de `json.rs`), UTL-05 (medir), UTL-07 (medir), UTL-10 (parte de `markdown.rs`), DOM-14 (solo si se toca) y DOC-01 de `json.rs`. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Los textos de la interfaz no se pierden en silencio si un `extra.*.json` tiene un error de sintaxis.
- El renderizado Markdown no tiene un coste cuadrático medible con entradas patológicas.
- La salida JSON no cambia ni un byte.

## Quality Gates

Desde `app/`, en este orden; cada historia debe dejarlos en verde:
- `cargo fmt --all -- --check`
- `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings`
- `cargo clippy --workspace --all-targets -- -D warnings` (configuración de AGENTS.md)
- `cargo test --workspace --all-features --locked --no-fail-fast`
- `npm run check`
- `npm test`
- `npm run build`

Reglas adicionales:
- Si la historia cambia documentación de APIs públicas: `cargo doc --workspace --no-deps --locked` sin avisos.
- Si toca `app/i18n/` o `crates/core/tests/fixtures/`: regenerar con `tools/GoldenDump.java` y revisar el diff. Un texto de `app/i18n/` no se edita a mano.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## Resultado (28-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | `Texts::errors()` da los archivos que no se leen y `App::open` los registra. Tres pruebas nuevas; otra compara las claves de los dos idiomas con los textos propios |
| US-002 | Hecha | Era cuadrático: 100 KB de `[` tardaban 13 265 ms. Ahora 0,93 ms, y 200 KB 1,99 ms (2,1 veces más) |
| US-003 | Hecha | `inline` escribe directamente en la salida: sin `format!` ni cadenas intermedias |
| US-004 | Hecha | Era cuadrático: 10 000 claves 234,7 ms y 20 000 869,5 ms. Ahora 8,3 y 15,9 ms. El índice vive solo en el lector y desde 32 claves: los objetos pequeños no pagan nada |
| US-005 | Hecha | `json::Error` y `json::Syntax` con `thiserror`; mensajes comprobados uno a uno |
| US-006 | Hecha | `json::write_array` |
| US-007 | Cerrada sin cambio | Sin impacto medible y ningún otro cambio la necesita |
| US-008 | Hecha | `# Errors` en `json::parse`, la única función pública de estos archivos que devuelve `Result` |

Mediciones con el perfil `release` de la app, mediana de varias repeticiones, contra el commit `422ffc9`. La versión anterior no se midió con 200 KB (cerca de un minuto por repetición): entre 50 y 100 KB el tiempo se multiplicó por 3,8. Además, 3,8 millones de textos al azar dieron el mismo HTML en las dos versiones.

## User Stories

### US-001: Errores de sintaxis en `extra.*.json` detectados (UTL-03)
**Description:** As a mantenedor, I want a broken translation file to fail a test and log an error so that raw keys are not shown to the user without warning.

**Acceptance Criteria:**
- [x] Confirmar en `i18n.rs` (`if let Ok(json::Value::Object(map)) = json::parse(file)`, ~85) que un error de parseo se descarta.
- [x] Prueba: se parsean los cuatro ficheros `app/i18n/en.json`, `es.json`, `extra.en.json` y `extra.es.json`; la prueba falla si alguno no es un objeto válido.
- [x] `load` registra el error de parseo con `Log` (fichero y mensaje) y sigue con los textos válidos.
- [x] Ningún texto cambia.

### US-002: Renderizado de Markdown medido y, si hace falta, lineal (UTL-05)
**Description:** As a mantenedor, I want the Markdown inline renderer measured on pathological input so that a long note cannot freeze the editor.

**Acceptance Criteria:**
- [x] Medir con `--release` el tiempo de renderizar 100 KB de `[` sin cierre, 100 KB de `*` sin cierre y el doble de cada uno. Anotar los tiempos.
- [x] Si el tiempo crece de forma cuadrática (el doble de entrada tarda más de 3 veces más), precalcular el siguiente cierre en `find` de cierre (`markdown.rs`).
- [x] Tras el cambio: el doble de entrada tarda como mucho 2,5 veces más.
- [x] `fixtures/markdown.json` pasa sin cambios (salida byte a byte).
- [ ] Si no crece de forma cuadrática, cerrar la historia con la medición en el informe. (no aplica: sí crecía)

### US-003: Formato sin asignaciones intermedias en Markdown (UTL-10, parte de `markdown.rs`)
**Description:** As a mantenedor, I want Markdown output built with `write!` so that clippy's `format_push_string` stops reporting it.

**Acceptance Criteria:**
- [x] Sustituir los nueve `push_str(&format!(…))` de `markdown.rs` por `write!` (`std::fmt::Write`).
- [x] `clippy::format_push_string` sin avisos en `markdown.rs`.
- [x] `fixtures/markdown.json` pasa sin cambios.

### US-004: Búsqueda de claves en objetos JSON medida (UTL-07)
**Description:** As a mantenedor, I want the linear key lookup in `json::Object` measured so that a large object is not parsed in quadratic time.

**Acceptance Criteria:**
- [x] Medir el tiempo de parsear un objeto con 10.000 claves, con `--release`.
- [x] Si es cuadrático de forma medible, indexar las claves con un `HashMap` manteniendo el orden de inserción.
- [x] La salida de `write` es idéntica byte a byte en todos los fixtures JSON.
- [ ] Si no es medible, cerrar la historia con la cifra. (no aplica: sí crecía)

### US-005: Error de JSON con tipo (UTL-04, parte de `json.rs`)
**Description:** As a mantenedor, I want the JSON error to be a type, not a `String`.

**Acceptance Criteria:**
- [x] DOM-01 decidida: errores con tipo por módulo (`tasks/rust-optimizacion-indice.md`, sección 3).
- [x] `json::Error` como enum; el `Display` es idéntico al actual (los tests comparan mensajes con Java).

### US-006: Exponer escritura de arrays para `typed.rs` (UTL-09, parte de `json.rs`)
**Description:** As a mantenedor, I want `json::write_array(&[Value])` so that `typed.rs` does not clone its input.

**Acceptance Criteria:**
- [x] Añadir `json::write_array(&[Value]) -> String` con la misma salida que el camino actual.
- [x] Prueba: la salida es idéntica a la de la serialización actual para `fixtures/typed.json`.
- [x] `typed.rs` usa la nueva función (historia en `tasks/prd-rust-opt-casos-medicion.md`, US-004).

### US-007: Codificadores JSON sin doble viaje (DOM-14, solo si se toca)
**Description:** As a mantenedor, I want to know whether the double JSON round trip in `problem_file` and `submissions` matters.

**Acceptance Criteria:**
- [x] Sin impacto medible hoy (informe, sección 17.3). No se ejecuta salvo que otro cambio toque estos ficheros.
- [ ] Si se ejecuta: la salida es idéntica byte a byte; se mide antes y después.

### US-008: `# Errors` en la API JSON (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of the JSON and i18n API documented.

**Acceptance Criteria:**
- [x] Sección `# Errors` en `json::parse` y en las funciones públicas de `json.rs` que devuelven `Result`.
- [x] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: `json.rs` produce la misma salida byte a byte que hoy; los números se formatean igual (la notación científica de `json.rs` es parte del formato).
- FR-2: Los textos de la interfaz no cambian. Un error en `extra.*.json` se registra y no se muestra sin aviso.
- FR-3: Markdown renderiza el mismo HTML escapado que hoy (`escape_into` no cambia).

## Non-Goals
- Sustituir el parser JSON por `serde_json` (cambia el formato y los errores).
- Cambiar la sintaxis de Markdown soportada.
- Editar `app/i18n/` a mano.

## Technical Considerations
- Capítulo 3: medir antes de cambiar (`--release`). Capítulo 1: `write!` en lugar de `push_str(&format!)`.
- El formato de `json.rs` es compatible con la app Java; `GoldenDump.java` y los fixtures son la referencia.
- Las funciones de `markdown.rs` se usan desde la interfaz vía IPC (`commands/notes.rs`); no cambian firmas públicas.

## Success Metrics
- Tiempo de render de la entrada patológica de 100 KB registrado antes y después.
- Fixtures JSON y Markdown sin cambios.
- Cero avisos de `format_push_string` en `markdown.rs` y `json.rs`.

## Open Questions
- Resuelta: 100 KB sin cierres se convierten en 1 ms, muy por debajo del límite absoluto que se proponía (50 ms).
- Resuelta: DOM-14 se cierra sin cambio.
