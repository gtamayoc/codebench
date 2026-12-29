# PRD: Optimización Rust — persistencia de problemas y sesiones (Leet)

## Overview
Cubre `app/crates/core/src/problem.rs` (226 líneas), `problem_file.rs` (307), `session.rs` (202), `store.rs` (151) y `history.rs` (115). Gestionan los problemas Leet (enunciado, firma, casos), su archivo en disco, las sesiones de trabajo y el almacén de sesiones.

Este módulo es el primero de la decisión DOM-01 (modelo de errores): el informe propone empezar por `problem_file.rs` (`docs/PRD_RUST_BEST_PRACTICES.md`, sección 17.1, DOM-01). Por eso las historias de errores tipados de este PRD son las primeras que se desbloquean cuando se decida DOM-01.

Hallazgos pendientes: DOM-02 (parte de `store.rs`, `clean_exit`), DOM-04 (decisión), DOM-07 (en `problem.rs`, `problem_file.rs`, `session.rs`), DOM-10, DOM-14 (solo si se toca), DOM-16 y DOC-01 de este módulo. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Un cierre que no fue limpio se puede detectar en el siguiente arranque.
- Una sesión con un `id` que no coincide con su nombre de archivo no se acepta en silencio.
- Los nombres de parámetro que el compilador no aceptaría no impiden compilar.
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

## Resultado (28-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha, sin cambiar el flujo | Ya se distinguía: `open_session` y `save_session` escriben `cleanExit = false`, `close_session` escribe `true` y `leet_start` lo lee. Se añade la prueba |
| US-002 | Hecha | Una sesión con el `id` de otra se omite y queda en el registro. El archivo no se toca |
| US-003 | Cerrada sin cambio | El nombre de un parámetro no llega al código que se compila: una solución con parámetros `class`, `int` y `public` se acepta. Rechazarlos dejaría sin abrir sesiones que la app Java acepta |
| US-004 | Hecha | Antes de sustituir un archivo que no era UTF-8, el original se guarda en `<archivo>.corrupt`. Vale para todos los datos: sesiones, estado, jueces, envíos, ajustes y proyectos |
| US-005 | Hecha con el motor | `Language` en problemas, sesiones y fichas |
| US-006 | Cerrada sin cambio | Sin impacto medible |
| US-007 | Hecha con los casos | `problem_file::Error` y `FetchError` |
| US-008 | Hecha | `# Errors` en `problem.rs`, `problem_file.rs`, `session.rs` y `store.rs` |
| US-009 | Hecha de otra forma | No hay tipo resumen: listaría sesiones dañadas que hoy se omiten. El tiempo se iba en el lector de JSON, que ahora lee por tramos |

Mediciones de US-009 (`release`, frente a `422ffc9`):

| | Antes | Ahora |
| --- | --- | --- |
| Leer el JSON de una sesión de 1 MB | 11,7 ms | 1,5 ms |
| Escribirlo | 4,8 ms | 1,6 ms |
| Listar 20 sesiones de 1 MB | 273 ms | 72 ms |
| Listar 100 sesiones de 56 KB | 75 ms | 30 ms |

El lector nuevo da el mismo resultado y los mismos mensajes que el anterior en 30 585 000 textos al azar, 7 051 943 de ellos válidos.

## User Stories

### US-001: Cierre no limpio detectable (DOM-02, parte de `store.rs`)
**Description:** As a mantenedor, I want an unclean shutdown to be detectable so that the app can tell a crash from a normal exit.

**Acceptance Criteria:**
- [x] Confirmar en `store.rs` (`clean_exit`, ~16 y ~79) que el valor por defecto es `true` y quién lo pone a `false`.
- [x] Documentar el flujo: se marca `false` al abrir o guardar una sesión y `true` al cerrarla. Documentado en `State::clean_exit`.
- [x] El flujo ya lo permite. Prueba: guardar con `clean_exit = false`, recargar, y comprobar que sale `false`.
- [x] Ningún formato en disco cambia (`cleanExit` sigue siendo el mismo campo).

### US-002: `id` de sesión coherente con su archivo (DOM-16)
**Description:** As a mantenedor, I want a session file whose `id` does not match its name to be rejected so that one session cannot overwrite another.

**Acceptance Criteria:**
- [x] Confirmar en `store.rs` (`save` escribe en `<id>.json`) y en `read` que no se comprueba que el `id` del contenido coincida con el nombre.
- [x] Prueba roja→verde: un archivo `A.json` con `id` = `B` se registra y se omite.
- [x] `files.rs` ya valida el `id` al construir la ruta (`id de sesión no válido`); reutilizar esa validación.

### US-003: Palabras reservadas rechazadas como parámetros (DOM-10)
**Description:** As a mantenedor, I want reserved words rejected as parameter names so that a problem cannot be saved that will never compile.

**Acceptance Criteria:**
- [x] Localizar `is_identifier` en `problem.rs`. El generador no escapa los nombres porque no los usa en el código: son etiquetas de los datos.
- [ ] ~~Si no escapa, añadir la lista de palabras reservadas y rechazar esos nombres.~~ No aplica: no llegan al compilador.
- [ ] ~~Prueba: `class`, `int` y `public` como nombre de parámetro devuelven error de validación.~~ No aplica.
- [x] Cerrar la historia con la prueba que lo demuestra: `un_parametro_con_nombre_de_palabra_reservada_no_impide_compilar`.

### US-004: Contenido no UTF-8 en sesiones (DOM-04)
**Description:** As a mantenedor, I want invalid UTF-8 in a session not to be silently rewritten (DOM-04).

**Acceptance Criteria:**
- [x] Decidido: la lectura sigue siendo tolerante, como en Java, y se conserva un respaldo del original (`tasks/rust-optimizacion-indice.md`, sección 3).
- [x] `files::write_data` lo cumple para todo lo que se lee con `files::read_text`, con prueba.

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
- [x] Sin impacto medible hoy (informe, sección 17.3). No se ejecuta.
- [ ] Si se ejecuta: la salida es idéntica byte a byte (`fixtures/problem.codebench.json`).

### US-007: Errores tipados de `problem_file` (DOM-01)
**Description:** As a mantenedor, I want the problem file errors typed, starting with `problem_file.rs` as the informe proposes (DOM-01).

**Acceptance Criteria:**
- [x] Decidido DOM-01: errores con tipo por módulo (índice, sección 3).
- [x] Un enum con `thiserror` para `problem_file`; el `Display` es idéntico al texto anterior; los goldens de textos pasan sin cambios.
- [x] Es el primer módulo del orden propuesto por DOM-01. `engine` va después; `onli_run` no lo necesita, porque `Runner::run` no devuelve errores.

### US-009: Lista de sesiones sin deserializar sesiones completas (TAU-12)
**Description:** As a mantenedor, I want the session list to read only the fields it shows so that a large session is not parsed just to list it.

**Acceptance Criteria:**
- [x] Confirmar que `list_sessions` (`src-tauri/src/commands/leet.rs`, ~111) llama a `store.list()` (`store.rs`, ~36), que deserializa sesiones completas.
- [x] Medir con sesiones de 1 MB antes de cambiar nada.
- [x] Es medible. En vez de un tipo resumen, que cambiaría qué sesiones se listan, se acelera el lector de JSON.
- [x] La forma de `Summary` que ve la interfaz no cambia. `list_sessions` en `src-tauri` mantiene su firma; el PRD de Leet y juez lo registra en su US-008.

### US-008: `# Errors` en la API de problemas y sesiones (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of problem, session and store APIs documented.

**Acceptance Criteria:**
- [x] Sección `# Errors` en las funciones públicas de `problem_file.rs`, `store.rs` (`save`, `load`) y `problem.rs` que devuelven `Result`.
- [x] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: Un problema o una sesión guardados antes de este PRD se leen igual.
- FR-2: Un `id` que no coincide con su archivo no sobrescribe a otra sesión.
- FR-3: Un nombre de parámetro que el compilador rechazaría no impide compilar ni ejecutar la solución.

## Non-Goals
- Cambiar el formato de problemas o sesiones, ni la forma de los identificadores.
- Evaluar de nuevo el type state para el flujo de sesiones: el informe lo descartó (PRD de referencia, sección 9).
- Sustituir `history` (SQLite) ni su formato.

## Technical Considerations
- Capítulo 4 (errores): `thiserror` solo tras la decisión DOM-01.
- Capítulo 9: `store.rs` escribe bajo un `Mutex` cuando procede; no añadir bloqueo nuevo sin medir.
- `files.rs` (escritura atómica) pertenece a `tasks/prd-rust-opt-proyecto-onlicode.md`: cualquier cambio allí se coordina.
- DOM-04 y DOM-01 son decisiones: están en `tasks/rust-optimizacion-indice.md`, sección 3.

## Success Metrics
- Ningún archivo de sesión con `id` incoherente se acepta.
- Todos los fixtures de problema y de sesión sin cambios.
- Decisiones DOM-01 y DOM-04 tomadas o marcadas como bloqueo explícito en el índice.

## Open Questions
- Resuelta (DOM-04): respaldo del original, sin rechazar la lectura.
- Resuelta (DOM-16): un `id` incoherente se registra y se omite, como cualquier sesión dañada.
- Resuelta (DOM-01): `problem_file` → `engine`.
