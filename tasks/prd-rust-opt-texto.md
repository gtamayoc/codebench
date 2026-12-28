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

## User Stories

### US-001: Errores de sintaxis en `extra.*.json` detectados (UTL-03)
**Description:** As a mantenedor, I want a broken translation file to fail a test and log an error so that raw keys are not shown to the user without warning.

**Acceptance Criteria:**
- [ ] Confirmar en `i18n.rs` (`if let Ok(json::Value::Object(map)) = json::parse(file)`, ~85) que un error de parseo se descarta.
- [ ] Prueba: se parsean los cuatro ficheros `app/i18n/en.json`, `es.json`, `extra.en.json` y `extra.es.json`; la prueba falla si alguno no es un objeto válido.
- [ ] `load` registra el error de parseo con `Log` (fichero y mensaje) y sigue con los textos válidos.
- [ ] Ningún texto cambia.

### US-002: Renderizado de Markdown medido y, si hace falta, lineal (UTL-05)
**Description:** As a mantenedor, I want the Markdown inline renderer measured on pathological input so that a long note cannot freeze the editor.

**Acceptance Criteria:**
- [ ] Medir con `--release` el tiempo de renderizar 100 KB de `[` sin cierre, 100 KB de `*` sin cierre y el doble de cada uno. Anotar los tiempos.
- [ ] Si el tiempo crece de forma cuadrática (el doble de entrada tarda más de 3 veces más), precalcular el siguiente cierre en `find` de cierre (`markdown.rs`).
- [ ] Tras el cambio: el doble de entrada tarda como mucho 2,5 veces más.
- [ ] `fixtures/markdown.json` pasa sin cambios (salida byte a byte).
- [ ] Si no crece de forma cuadrática, cerrar la historia con la medición en el informe.

### US-003: Formato sin asignaciones intermedias en Markdown (UTL-10, parte de `markdown.rs`)
**Description:** As a mantenedor, I want Markdown output built with `write!` so that clippy's `format_push_string` stops reporting it.

**Acceptance Criteria:**
- [ ] Sustituir los nueve `push_str(&format!(…))` de `markdown.rs` por `write!` (`std::fmt::Write`).
- [ ] `clippy::format_push_string` sin avisos en `markdown.rs`.
- [ ] `fixtures/markdown.json` pasa sin cambios.

### US-004: Búsqueda de claves en objetos JSON medida (UTL-07)
**Description:** As a mantenedor, I want the linear key lookup in `json::Object` measured so that a large object is not parsed in quadratic time.

**Acceptance Criteria:**
- [ ] Medir el tiempo de parsear un objeto con 10.000 claves, con `--release`.
- [ ] Si es cuadrático de forma medible, indexar las claves con un `HashMap` manteniendo el orden de inserción.
- [ ] La salida de `write` es idéntica byte a byte en todos los fixtures JSON.
- [ ] Si no es medible, cerrar la historia con la cifra.

### US-005: Error de JSON con tipo (UTL-04, parte de `json.rs`, BLOQUEADA por DOM-01)
**Description:** As a mantenedor, I want the JSON error to be a type, not a `String`.

**Acceptance Criteria:**
- [ ] No empezar hasta decidir DOM-01 (`docs/RUST_AUDIT_REPORT.md`, sección 5, punto 3).
- [ ] Cuando se desbloquee: `json::Error` como enum; el `Display` es idéntico al actual (los tests comparan mensajes con Java).

### US-006: Exponer escritura de arrays para `typed.rs` (UTL-09, parte de `json.rs`)
**Description:** As a mantenedor, I want `json::write_array(&[Value])` so that `typed.rs` does not clone its input.

**Acceptance Criteria:**
- [ ] Añadir `json::write_array(&[Value]) -> String` con la misma salida que el camino actual.
- [ ] Prueba: la salida es idéntica a la de la serialización actual para `fixtures/typed.json`.
- [ ] `typed.rs` usa la nueva función (historia en `tasks/prd-rust-opt-casos-medicion.md`, US-004).

### US-007: Codificadores JSON sin doble viaje (DOM-14, solo si se toca)
**Description:** As a mantenedor, I want to know whether the double JSON round trip in `problem_file` and `submissions` matters.

**Acceptance Criteria:**
- [ ] Sin impacto medible hoy (informe, sección 17.3). No se ejecuta salvo que otro cambio toque estos ficheros.
- [ ] Si se ejecuta: la salida es idéntica byte a byte; se mide antes y después.

### US-008: `# Errors` en la API JSON (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of the JSON and i18n API documented.

**Acceptance Criteria:**
- [ ] Sección `# Errors` en `json::parse` y en las funciones públicas de `json.rs` que devuelven `Result`.
- [ ] `cargo doc --workspace --no-deps --locked` sin avisos.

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
- ¿El límite de 2,5 veces de US-002 es adecuado para la experiencia de edición, o se quiere un límite absoluto (p. ej. < 50 ms para 100 KB)?
- ¿DOM-14 se elimina del plan si no hay motivo? Por defecto, sí.
