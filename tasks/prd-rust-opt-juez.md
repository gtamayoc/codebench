# PRD: Optimización Rust — juez (casos ocultos y envíos)

## Overview
Cubre `app/crates/core/src/judge.rs` (134 líneas), `judge_cases.rs` (527) y `submissions.rs` (88). Gestiona el juez de cada problema (casos ocultos, huella, límite de tiempo), la generación determinista de casos y el registro de envíos.

El lado de Tauri de los mismos datos (`keep_judge`, `build_judge`) está en `tasks/prd-rust-opt-ipc-leet-juez.md`; aquí solo se cambia el núcleo.

Hallazgos pendientes: ENG-07, ENG-10, ENG-12 (parte de `judge.rs`), ENG-18, DOM-08. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Un juez guardado con datos imposibles (p. ej. `timeLimitMs: 0`) no pasa en silencio.
- La deduplicación de casos generados es reproducible entre versiones del compilador.
- Ningún envío concurrente se pierde.
- Clones innecesarios eliminados, solo donde la medición o la inspección lo justifican.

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

## User Stories

### US-001: Tiempo límite validado al cargar (ENG-07)
**Description:** As a mantenedor, I want `JudgeStore::load` to reject impossible time limits so that a `0` does not turn every submission into TIME_LIMIT without warning.

**Acceptance Criteria:**
- [ ] Confirmar en `judge.rs` (campo `time_limit_ms`, ~44) y en `JudgeStore::load` qué ocurre hoy con `0` o con valores fuera de rango.
- [ ] Reutilizar los límites ya definidos en `engine/build.rs` (`MIN_TIME_LIMIT_MS`, `MAX_TIME_LIMIT_MS`) en lugar de duplicarlos.
- [ ] Prueba roja→verde: un juez guardado con `time_limit_ms` = 0 se rechaza con error o se ajusta al valor por defecto, con registro en el log. La decisión se anota en el mensaje del commit.

### US-002: Huella sin fallback silencioso (ENG-12, parte de `judge.rs`)
**Description:** As a mantenedor, I want a failed digest to be visible so that `is_outdated` cannot miss a change.

**Acceptance Criteria:**
- [ ] Confirmar que la huella usa `unwrap_or_default` (~74 en `judge.rs`, `.take(8)` sobre el digest).
- [ ] Si la huella no se puede calcular, el juez se marca como no fiable o el error se propaga. No se devuelve una huella vacía que coincida con cualquier otra.
- [ ] Prueba: `is_outdated` detecta un cambio de caso cuando la huella falla.

### US-003: Hash estable para deduplicar casos (ENG-18)
**Description:** As a mantenedor, I want the case deduplication hash fixed so that generated cases do not change when the Rust compiler changes.

**Acceptance Criteria:**
- [ ] Confirmar en `judge_cases.rs` (`DefaultHasher`, ~6 y ~134) que el algoritmo no está garantizado entre versiones de Rust.
- [ ] Sustituir por un hash fijo (p. ej. FNV-1a de 64 bits, implementado en pocas líneas) o por `HashSet<String>`, según el caso de uso.
- [ ] Prueba con vectores fijos: un conjunto de entradas conocidas produce siempre los mismos valores.
- [ ] Los casos ya guardados no cambian (los juegos existentes no se regeneran). La generación nueva puede cambiar solo si se documenta.
- [ ] Los fixtures de generación (`crates/core/tests/fixtures/generator.json`) sin diferencias. Si dependen del hash, se regeneran con `GoldenDump` y se explica en el commit.

### US-004: `tree()` sin clonar cada nodo (ENG-10, P3)
**Description:** As a mantenedor, I want the case tree built without cloning every node so that the allocation count drops.

**Acceptance Criteria:**
- [ ] Confirmar en `judge_cases.rs` (`fn tree`, ~492) que cada nodo se clona.
- [ ] Cambiar a consumo (`into_iter`) donde el valor original no se usa después.
- [ ] Las pruebas de `judge_cases` pasan sin cambios.
- [ ] Antes de cambiar, medir el número de clones con un contador temporal o con `cargo clippy -W clippy::redundant_clone`. Si no hay clones medibles, cerrar la historia con la cifra.

### US-005: Registro de envíos sin pérdidas concurrentes (DOM-08)
**Description:** As a mantenedor, I want `submissions::add` to be atomic per problem so that two concurrent submissions cannot drop one entry.

**Acceptance Criteria:**
- [ ] Confirmar en `submissions.rs` (`fn add`, ~52) que la secuencia leer–modificar–escribir no tiene bloqueo; solo lo tiene la escritura.
- [ ] Bloqueo por almacén alrededor de la secuencia completa.
- [ ] Prueba: N hilos (p. ej. 8) añaden 10 entradas cada uno sobre el mismo id; el resultado tiene 80 entradas.
- [ ] Decisión abierta (no se resuelve aquí): un archivo de envíos dañado bloquea los envíos futuros. Se documenta el comportamiento actual.

### US-006: `# Errors` en la API del juez (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of the judge API documented.

**Acceptance Criteria:**
- [ ] Sección `# Errors` en las funciones públicas de `judge.rs`, `judge_cases.rs` y `submissions.rs` que devuelven `Result`.
- [ ] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: Un juez válido produce el mismo veredicto y el mismo tiempo límite que hoy.
- FR-2: Los juegos de casos guardados se leen igual; el formato en disco no cambia.
- FR-3: Un envío concurrente no se pierde.
- FR-4: Un dato imposible del juez se detecta y se registra; no se acepta en silencio.

## Non-Goals
- Cambiar el formato de los casos juez ni de los envíos.
- Cambiar la lógica de veredictos (`engine/submit.rs`).
- Regenerar los juegos de casos de problemas existentes.
- Migrar `submissions` a una base de datos.

## Technical Considerations
- Capítulo 3 (hash, clones): medir antes de cambiar. Capítulo 9 (concurrencia): el bloqueo por almacén evita un `Mutex` global innecesario.
- `judge.rs` y `judge_cases.rs` son usados por `src-tauri/src/commands/judge.rs` y `leet.rs`: cualquier cambio de firma exige tocar ese PRD en el mismo cambio.
- `Verdict` y `Language` se importan desde `engine/`: coordinar con `tasks/prd-rust-opt-motor.md`.

## Success Metrics
- Juez con `time_limit_ms` inválido: 0 casos silenciosos.
- Pruebas de concurrencia de `submissions::add` pasan de forma repetida (p. ej. 20 ejecuciones seguidas).
- Vectores del hash fijos y documentados.

## Open Questions
- ¿Qué debe ocurrir con un archivo de envíos dañado: copia de seguridad, reinicio o error visible? Es una decisión de producto, no de Rust.
- ¿El hash de ENG-18 debe ser igual al de la app Java para los casos generados? Confirmar con `src/codebench/engine/CaseGenerator.java`.
