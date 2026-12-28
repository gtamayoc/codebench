# PRD: Optimización Rust — persistencia de problemas y sesiones (Leet)

## Overview
Cubre `app/crates/core/src/problem.rs` (226 líneas), `problem_file.rs` (307), `session.rs` (202), `store.rs` (151) y `history.rs` (115). Gestionan los problemas Leet (enunciado, firma, casos), su archivo en disco, las sesiones de trabajo y el almacén de sesiones.

Este módulo es el primero de la decisión DOM-01 (modelo de errores): el informe propone empezar por `problem_file.rs` (`docs/PRD_RUST_BEST_PRACTICES.md`, sección 17.1, DOM-01). Por eso las historias de errores tipados de este PRD son las primeras que se desbloquean cuando se decida DOM-01.

Hallazgos pendientes: DOM-02 (parte de `store.rs`, `clean_exit`), DOM-04 (decisión), DOM-07 (en `problem.rs`, `problem_file.rs`, `session.rs`), DOM-10, DOM-14 (solo si se toca), DOM-16 y DOC-01 de este módulo. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Un cierre que no fue limpio se puede detectar en el siguiente arranque.
- Una sesión con un `id` que no coincide con su nombre de archivo no se acepta en silencio.
- Los nombres de parámetro que el compilador no acepta se rechazan antes de compilar.
- Los formatos en disco de problemas y sesiones no cambian.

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

### US-001: Cierre no limpio detectable (DOM-02, parte de `store.rs`)
**Description:** As a mantenedor, I want an unclean shutdown to be detectable so that the app can tell a crash from a normal exit.

**Acceptance Criteria:**
- [ ] Confirmar en `store.rs` (`clean_exit`, ~16 y ~79) que el valor por defecto es `true` y quién lo pone a `false`.
- [ ] Documentar el flujo: se marca `false` al empezar la sesión y `true` al cerrar, o no se hace así. Anotar la conclusión antes de cambiar nada.
- [ ] Si el flujo no permite distinguir un cierre incorrecto, corregirlo con prueba: guardar con `clean_exit = false`, recargar, y comprobar que sale `false`.
- [ ] Ningún formato en disco cambia (`cleanExit` sigue siendo el mismo campo).

### US-002: `id` de sesión coherente con su archivo (DOM-16)
**Description:** As a mantenedor, I want a session file whose `id` does not match its name to be rejected so that one session cannot overwrite another.

**Acceptance Criteria:**
- [ ] Confirmar en `store.rs` (`save` escribe en `<id>.json`) y en `read` que no se comprueba que el `id` del contenido coincida con el nombre.
- [ ] Prueba roja→verde: un archivo `A.json` con `id` = `B` se rechaza (error o registro y omisión, según decida el PRD).
- [ ] `files.rs` ya valida el `id` al construir la ruta (`id de sesión no válido`); reutilizar esa validación.

### US-003: Palabras reservadas rechazadas como parámetros (DOM-10)
**Description:** As a mantenedor, I want reserved words rejected as parameter names so that a problem cannot be saved that will never compile.

**Acceptance Criteria:**
- [ ] Localizar `is_identifier` en `problem.rs` (~124). Confianza baja en el informe: comprobar si el generador ya escapa los nombres.
- [ ] Si no escapa, añadir la lista de palabras reservadas de Java (y Kotlin si aplica) y rechazar esos nombres.
- [ ] Prueba: `class`, `int` y `public` como nombre de parámetro devuelven error de validación.
- [ ] Si el generador ya los escapa, cerrar la historia con la prueba que lo demuestra.

### US-004: Contenido no UTF-8 en sesiones (DOM-04, BLOQUEADA por decisión)
**Description:** As a mantenedor, I want invalid UTF-8 in a session not to be silently rewritten (DOM-04).

**Acceptance Criteria:**
- [ ] No empezar hasta decidir DOM-04 (`docs/RUST_AUDIT_REPORT.md`, sección 5, punto 5): conservar un respaldo del original, o rechazar la lectura como hace `project::read_text`.
- [ ] Cuando se decida: `store.rs` (`save`) y la lectura de `files.rs` (`from_utf8_lossy`) cumplen la opción elegida, con prueba.

### US-005: Idioma como tipo cerrado en problemas y sesiones (DOM-07)
**Description:** As a mantenedor, I want the problem and session language to be the same closed type as in the engine so that the two cannot disagree.

**Acceptance Criteria:**
- [x] Usar el tipo `Language` definido en `motor` (`tasks/prd-rust-opt-motor.md`, US-005). No se crea un segundo tipo.
- [x] `problem.rs`, `problem_file.rs` y `session.rs` dejan de comparar el idioma como `String`.
- [x] Los ficheros de problema y de sesión existentes (fixtures) se leen igual.
- [x] Este cambio no se hace antes que US-005 del motor (se hizo en el mismo commit).

### US-006: Codificador JSON de `problem_file` sin doble viaje (DOM-14, solo si se toca)
**Description:** As a mantenedor, I want to know if the serde-to-`json` round trip in `problem_file` costs anything.

**Acceptance Criteria:**
- [ ] Sin impacto medible hoy (informe, sección 17.3). No se ejecuta salvo que otro cambio toque el fichero.
- [ ] Si se ejecuta: la salida es idéntica byte a byte (`fixtures/problem.codebench.json`).

### US-007: Errores tipados de `problem_file` (BLOQUEADA por DOM-01)
**Description:** As a mantenedor, I want the problem file errors typed, starting with `problem_file.rs` as the informe proposes (DOM-01).

**Acceptance Criteria:**
- [ ] No empezar hasta decidir DOM-01 (`docs/RUST_AUDIT_REPORT.md`, sección 5, punto 3).
- [ ] Cuando se desbloquee: un enum con `thiserror` para `problem_file`; el `Display` es idéntico al texto actual; los goldens de textos pasan sin cambios.
- [ ] Es el primer módulo del orden propuesto por DOM-01; los demás (`onli_run`, `engine`) van después.

### US-009: Lista de sesiones sin deserializar sesiones completas (TAU-12)
**Description:** As a mantenedor, I want the session list to read only the fields it shows so that a large session is not parsed just to list it.

**Acceptance Criteria:**
- [ ] Confirmar que `list_sessions` (`src-tauri/src/commands/leet.rs`, ~111) llama a `store.list()` (`store.rs`, ~36), que deserializa sesiones completas.
- [ ] Medir con sesiones de 1 MB antes de cambiar nada.
- [ ] Si es medible: un tipo resumen con `serde` que omite los campos grandes, usado por `list()`. Si no, cerrar la historia con la cifra.
- [ ] La forma de `Summary` que ve la interfaz no cambia. `list_sessions` en `src-tauri` mantiene su firma; el PRD de Leet y juez lo registra en su US-008.

### US-008: `# Errors` en la API de problemas y sesiones (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of problem, session and store APIs documented.

**Acceptance Criteria:**
- [ ] Sección `# Errors` en las funciones públicas de `problem_file.rs`, `store.rs` (`save`, `load`) y `problem.rs` que devuelven `Result`.
- [ ] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: Un problema o una sesión guardados antes de este PRD se leen igual.
- FR-2: Un `id` que no coincide con su archivo no sobrescribe a otra sesión.
- FR-3: Un nombre de parámetro que el compilador rechaza se detecta antes de guardar el problema.

## Non-Goals
- Cambiar el formato de problemas o sesiones, ni la forma de los identificadores.
- Evaluar de nuevo el type state para el flujo de sesiones: el informe lo descartó (PRD de referencia, sección 9).
- Sustituir `history` (SQLite) ni su formato.

## Technical Considerations
- Capítulo 4 (errores): `thiserror` solo tras la decisión DOM-01.
- Capítulo 9: `store.rs` escribe bajo un `Mutex` cuando procede; no añadir bloqueo nuevo sin medir.
- `files.rs` (escritura atómica) pertenece a `tasks/prd-rust-opt-proyecto-onlicode.md`: cualquier cambio allí se coordina.
- DOM-04 y DOM-01 son decisiones: no se resuelven en la implementación.

## Success Metrics
- Ningún archivo de sesión con `id` incoherente se acepta.
- Todos los fixtures de problema y de sesión sin cambios.
- Decisiones DOM-01 y DOM-04 tomadas o marcadas como bloqueo explícito en el índice.

## Open Questions
- DOM-04: ¿respaldo del original o rechazo de la lectura, como `project::read_text`?
- DOM-16: ¿un `id` incoherente se rechaza con error o se registra y se omite?
- DOM-01: ¿se aprueba el orden `problem_file` → `onli_run` → `engine` del informe?
