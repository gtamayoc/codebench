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

## Resultado (28-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | Un límite fuera de 500–15 000 ms se cambia por el predeterminado (2 000 ms) y queda en el registro. Antes, con 0 ms, `load` lo aceptaba y todo envío agotaba el tiempo |
| US-002 | Hecha | `fingerprint` devuelve `Result`. Si no se puede calcular, `is_outdated` da el juez por anticuado y crear o importar un juez es un error |
| US-003 | Hecha | FNV-1a de 64 bits con los vectores publicados. Cuesta unos 0,7 ms más por caso de 100 000 nodos |
| US-004 | Cerrada sin cambio, por medición | Copiar un nodo es copiar un entero: no reserva memoria. Un caso de 100 000 nodos tarda 12,3–12,4 ms con la copia y 12,5–13,4 ms sin ella |
| US-005 | Hecha | Un bloqueo del proceso alrededor de leer, cambiar y escribir. Antes, de 40 envíos simultáneos se guardaban 5 |
| US-006 | Hecha | `# Errors` en `judge.rs` y `submissions.rs`. `judge_cases.rs` no tiene funciones públicas con `Result` |

Por qué se corrige el límite y no se rechaza el juez: sin juez, la app diría «este problema aún no tiene casos juez», que no es cierto, y habría que volver a crearlos. Los casos no dependen del límite de tiempo.

817 489 entradas generadas con 1 559 semillas y 9 firmas son iguales a las del commit `422ffc9`: el cambio de huella no altera ningún juego de casos.

## User Stories

### US-001: Tiempo límite validado al cargar (ENG-07)
**Description:** As a mantenedor, I want `JudgeStore::load` to reject impossible time limits so that a `0` does not turn every submission into TIME_LIMIT without warning.

**Acceptance Criteria:**
- [x] Confirmar en `judge.rs` (campo `time_limit_ms`, ~44) y en `JudgeStore::load` qué ocurre hoy con `0` o con valores fuera de rango.
- [x] Reutilizar `MIN_TIME_LIMIT_MS` y `MAX_TIME_LIMIT_MS` en lugar de duplicarlos (están en `judge.rs`, no en `engine/build.rs`).
- [x] Prueba roja→verde: un juez guardado con `time_limit_ms` = 0 se rechaza con error o se ajusta al valor por defecto, con registro en el log. La decisión se anota en el mensaje del commit.

### US-002: Huella sin fallback silencioso (ENG-12, parte de `judge.rs`)
**Description:** As a mantenedor, I want a failed digest to be visible so that `is_outdated` cannot miss a change.

**Acceptance Criteria:**
- [x] Confirmar que la huella usa `unwrap_or_default` (~74 en `judge.rs`, `.take(8)` sobre el digest).
- [x] Si la huella no se puede calcular, el juez se marca como no fiable o el error se propaga. No se devuelve una huella vacía que coincida con cualquier otra.
- [x] Prueba: un juez sin huella siempre está anticuado. Que falle el cálculo no se puede provocar en una prueba: estos tipos siempre se pueden escribir como JSON.

### US-003: Hash estable para deduplicar casos (ENG-18)
**Description:** As a mantenedor, I want the case deduplication hash fixed so that generated cases do not change when the Rust compiler changes.

**Acceptance Criteria:**
- [x] Confirmar en `judge_cases.rs` (`DefaultHasher`, ~6 y ~134) que el algoritmo no está garantizado entre versiones de Rust.
- [x] Sustituir por un hash fijo: FNV-1a de 64 bits. `HashSet<String>` guardaría otra copia de hasta 40 MB de texto.
- [x] Prueba con vectores fijos: un conjunto de entradas conocidas produce siempre los mismos valores.
- [x] Los casos ya guardados no cambian (los juegos existentes no se regeneran). La generación nueva tampoco cambia.
- [x] Los fixtures de generación (`crates/core/tests/fixtures/generator.json`) sin diferencias.

### US-004: `tree()` sin clonar cada nodo (ENG-10, P3)
**Description:** As a mantenedor, I want the case tree built without cloning every node so that the allocation count drops.

**Acceptance Criteria:**
- [x] Confirmar en `judge_cases.rs` (`fn tree`, ~492) que cada nodo se clona.
- [ ] Cambiar a consumo (`into_iter`) donde el valor original no se usa después. Se probó y se deshizo: no gana nada.
- [x] Las pruebas de `judge_cases` pasan sin cambios.
- [x] Medir antes de decidir. Si no hay clones medibles, cerrar la historia con la cifra (tabla de arriba).

### US-005: Registro de envíos sin pérdidas concurrentes (DOM-08)
**Description:** As a mantenedor, I want `submissions::add` to be atomic per problem so that two concurrent submissions cannot drop one entry.

**Acceptance Criteria:**
- [x] Confirmar en `submissions.rs` (`fn add`, ~52) que la secuencia leer–modificar–escribir no tiene bloqueo; solo lo tiene la escritura.
- [x] Bloqueo alrededor de la secuencia completa. Es del proceso, no del almacén: cada comando de la app crea el suyo y un bloqueo por almacén no protegería nada.
- [x] Prueba: 8 hilos añaden 5 entradas cada uno sobre el mismo id; el resultado tiene las 40. No pueden ser 80 porque solo se guardan 50 (`KEPT`).
- [x] Decisión abierta (no se resuelve aquí): un archivo de envíos dañado bloquea los envíos futuros. Hoy `add` devuelve un error, el archivo se conserva, el fallo queda en el registro y el veredicto se enseña igual, pero ese envío no se guarda.

### US-006: `# Errors` en la API del juez (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of the judge API documented.

**Acceptance Criteria:**
- [x] Sección `# Errors` en las funciones públicas de `judge.rs`, `judge_cases.rs` y `submissions.rs` que devuelven `Result`.
- [x] `cargo doc --workspace --no-deps --locked` sin avisos.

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
- La prueba de concurrencia de `submissions::add` pasa 20 veces de 20.
- Vectores del hash fijos y documentados.

## Open Questions
- ¿Qué debe ocurrir con un archivo de envíos dañado: copia de seguridad, reinicio o error visible? Es una decisión de producto, no de Rust. Sigue abierta.
- Resuelta: la huella de ENG-18 no tiene que ser igual a la de Java. `CaseGenerator.java` no quita repetidos; su `MessageDigest` calcula la revisión del código (`generator::revision_of`), que ya se compara con los fixtures.
