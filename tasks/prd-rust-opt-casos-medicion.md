# PRD: Optimización Rust — límites, comparación, generación y muestras

## Overview
Cubre `app/crates/core/src/limits.rs` (751 líneas), `compare.rs` (237), `generator.rs` (292), `sample.rs` (110) y `typed.rs` (178). Son las utilidades que interpretan los límites del enunciado (`n ≤ 10^5`, etc.), comparan versiones por rendimiento, generan casos aleatorios, crean la muestra del problema y serializan datos tipados.

El P1 de este módulo (UTL-02, desbordamiento en `limits::number`) y el de `compare.rs` (UTL-01, medianas `NaN`) ya están corregidos con prueba roja→verde.

Hallazgos pendientes: ENG-02, UTL-04 (parte de `typed.rs` y `generator.rs`), UTL-06, UTL-08, UTL-09, UTL-11 (parte de `generator.rs`, `limits.rs`, `typed.rs`), DOM-11 y DOC-01 de estas APIs. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Ninguna indexación fuera de rango en la validación de límites.
- Un tipo cerrado para los tipos de parámetro, con `match` exhaustivo.
- Ningún cálculo duplicado en la creación de muestras.
- Una decisión documentada, con la app Java, sobre los valores fuera de rango del resultado observado (DOM-11).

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
- Si toca `app/i18n/` o `crates/core/tests/fixtures/`: regenerar con `tools/GoldenDump.java` y revisar el diff.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## Resultado (28-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | `limits::validate` compara las tres longitudes antes de recorrer. La prueba nueva fallaba con `index out of bounds: the len is 1 but the index is 1` |
| US-002 | Hecha | `ParamKind` en `problem.rs`, y la propia `Signature` guarda ese tipo (`returns` es `None` si es `void`): un tipo desconocido solo puede fallar al leer la firma. Con una variante de más, el núcleo deja de compilar en 6 sitios |
| US-003 | Hecha | Una sola llamada a `limits::detect` |
| US-004 | Hecha | `json::write_array` con el tramo del árbol, sin copia |
| US-005 | Paridad con Java | `ProblemSignature.validate` da «Return / retorno» para un retorno desconocido y para un argumento observado que no existe. Comentario en `Signature::validate` y prueba |
| US-006 | Hecha | `ValueError` e `InputError` en `typed.rs`, `generator::Error`, y `limits::Reason` dentro de `Invalid`. Como se propagan con `?`, también `SignatureError` y `DataError` en `problem.rs` y `Error` y `LinkError` en `problem_file.rs` (US-007 de `prd-rust-opt-persistencia-leet.md`) |
| US-007 | Hecha | `# Errors` en todas las funciones públicas con `Result` de estos archivos |

La salida se comparó con la del commit `422ffc9` en el mismo proceso: 672 754 entradas de casos juez (1 283 semillas, 9 firmas con todos los tipos), 1 785 674 firmas y 6 146 380 entradas tipadas al azar, con el mismo valor o el mismo mensaje de error, y el problema de ejemplo completo.

Cambia un mensaje: en una ficha con casos juez cuyo `limits` trae un tipo desconocido, el error es el de `serde_json` (`judge: unknown variant…`) y no `judge: limits (nombre)`. La ficha se rechaza igual.

Diferencia con Java encontrada y no tocada, porque ninguna historia la pide: en la ficha, una firma sin la línea `->` vale en Java como si devolviera `int` y en Rust es un error («Return / retorno»).

## User Stories

### US-001: Validación de límites sin indexar fuera de rango (UTL-06)
**Description:** As a mantenedor, I want `limits::validate` to return an error when the signature lists fewer types than names so that it cannot panic.

**Acceptance Criteria:**
- [x] Confirmar en `limits.rs` (`fn validate`, ~131–140) que `signature.types[i]` se indexa sin comprobar `types.len()`.
- [x] Prueba roja→verde: una firma con dos nombres y un tipo devuelve `Invalid`, sin pánico.
- [ ] Alternativa aceptable: llamar a `signature.validate()` al inicio, si cubre el mismo caso. No hizo falta.

### US-002: Tipos de parámetro como `enum` (ENG-02)
**Description:** As a mantenedor, I want parameter types as an enum so that adding a type without updating the builder is a compile error.

**Acceptance Criteria:**
- [x] Antes de empezar, localizar todas las comparaciones de tipo como cadena (`limits.rs`, `judge_cases.rs`, `problem.rs`, con `grep` de los nombres de tipo).
- [x] `enum ParamKind` con `#[serde(rename = …)]` que mantiene el formato en disco.
- [x] El `_` que trata un tipo desconocido como arreglo desaparece: `match` exhaustivo.
- [x] Prueba: cada variante se guarda con su nombre y se lee con él. `TYPES` ya no existe: el `enum` es la única lista, así que no hay dos que comparar.
- [x] Los fixtures de problemas y de límites pasan sin cambios.

### US-003: Límites calculados una sola vez en la muestra (UTL-08)
**Description:** As a mantenedor, I want `sample.rs` to call `limits::detect` once so that the sample is built from one computation.

**Acceptance Criteria:**
- [x] Confirmar en `sample.rs` (~43 y ~50) que `limits::detect(&signature, CONSTRAINTS)` se llama dos veces.
- [x] Una sola llamada; el resultado se reutiliza.
- [x] El problema de ejemplo es idéntico al de `422ffc9`. No existe `fixtures/sample.json`, que este PRD citaba por error: se comparó en el mismo proceso.

### US-004: `typed.rs` sin clonar el slice para serializar (UTL-09)
**Description:** As a mantenedor, I want typed values serialized without copying the whole slice so that serialization does not allocate for nothing.

**Acceptance Criteria:**
- [x] Confirmar en `typed.rs` que el slice se clona solo para serializarlo.
- [x] Exponer `json::write_array(&[Value])` en `json.rs`. Este cambio es del módulo de texto: coordinar con `tasks/prd-rust-opt-texto.md`.
- [x] Ningún `clone` ni `to_vec` en la serialización de `typed.rs`.
- [x] `fixtures/typed.json` pasa sin cambios (salida byte a byte).

### US-005: Valor observado fuera de rango (DOM-11)
**Description:** As a mantenedor, I want to know whether an out-of-range observed argument is reported like the Java app so that the message is correct on purpose, not by accident.

**Acceptance Criteria:**
- [x] Confirmar en `typed.rs` (`observed_argument`, ~111) que un índice fuera de rango se informa como «Return / retorno».
- [x] Comparar con la app Java (`src/codebench/engine/` y `src/codebench/storage/`) el mismo caso de entrada.
- [x] Si Java hace lo mismo, documentar la paridad con un comentario `//` y una prueba. Si no, corregir el mensaje de Rust y añadir prueba roja→verde.
- [x] La decisión queda en el mensaje del commit.

### US-006: Errores tipados en `typed.rs`, `generator.rs` y `limits.rs` (BLOQUEADA por DOM-01)
**Description:** As a mantenedor, I want these modules to return typed errors instead of `String` (UTL-04, UTL-11).

**Acceptance Criteria:**
- [x] DOM-01 decidida: errores con tipo por módulo, con `thiserror` y el mismo texto (índice, sección 3).
- [x] Un enum por módulo; el `Display` es idéntico al texto actual (los goldens comparan los mensajes con Java). `generator::Error` e `Invalid` no usan `thiserror`: su texto es una clave de `app/i18n` que ya da `text_key()`, y repetirla en atributos serían dos listas.

### US-007: `# Errors` en la API de casos y medición (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of these APIs documented.

**Acceptance Criteria:**
- [x] Sección `# Errors` en `limits::validate`, `generator` y `typed` donde haya `Result` público. `limits::detect` no devuelve `Result`.
- [x] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: Los límites detectados, la validación y la muestra generada no cambian para ningún fixture.
- FR-2: La comparación de versiones (`compare.rs`) mantiene los veredictos ya corregidos en UTL-01 y UTL-02.
- FR-3: Un tipo de parámetro desconocido es un error, no un arreglo.

## Non-Goals
- Cambiar la gramática de las restricciones (`CONSTRAINTS`) ni la semántica numérica de `i128`.
- Sustituir `serde_json` por el parser propio (es decisión de formato).
- Cambiar el comparador de versiones de rendimiento más allá de los P1 ya cerrados.

## Technical Considerations
- Capítulo 1: enum en lugar de cadenas. Capítulo 4: errores tipados (bloqueados por DOM-01).
- `ParamKind` se serializa en disco: el `serde(rename)` debe reproducir exactamente las cadenas actuales.
- Las funciones de `limits` son muy usadas desde `problem.rs` y `judge_cases.rs`: las firmas públicas no cambian sin necesidad.

## Success Metrics
- Ningún `types[i]` ni `names[i]` sin comprobar en `limits.rs`.
- Cero comparaciones de tipo como cadena en `limits.rs` (`grep`).
- `typed.json` y `generator.json` sin cambios, y la muestra igual que en `422ffc9`.

## Open Questions
Resueltas:
- Los tipos también se comparaban como texto en `typed.rs`, `generator.rs`, `engine/mod.rs` y `engine/program.rs`. Todos usan ya `ParamKind`.
- US-005: sí, Java devuelve el mismo mensaje.
