# PRD: Optimización Rust — comandos IPC de Leet y del juez (Tauri)

## Overview
Cubre `app/src-tauri/src/commands/leet.rs` (745 líneas) y `app/src-tauri/src/commands/judge.rs` (423). Son los comandos que la interfaz de Leet llama por IPC: importar problemas, comprobar casos, generar casos, ejecutar, enviar y gestionar el juez de cada sesión.

El núcleo de estos comandos está en `crates/core` (ver PRD de juez, motor y persistencia). Este PRD trata solo la capa Tauri: errores que se convierten en vacíos, ciclos entre módulos, I/O bajo bloqueo y límites de lectura.

El P2 SCR-01 (guardia de `Mutex` en `leet.rs`) ya está corregido.

Hallazgos pendientes: TAU-04, TAU-07, TAU-08 (parte de `leet.rs`), TAU-09, TAU-10, TAU-15, ENG-16 (consumidor), y las decisiones que afectan a `lock()` (TAU-05). Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Un juez o una sesión dañados se devuelven como error con clave, no como lista vacía.
- Ningún comando lee un fichero de tamaño ilimitado.
- El juez de una sesión no se descarta al decidir sobre otra.
- Los módulos `judge` y `leet` dejan de depender uno del otro.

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
- Si una historia cambia la forma de un comando IPC (tipo de retorno o de error), se actualiza la interfaz en el mismo cambio (`app/ui/src/lib/ipc.ts` y sus pruebas de `app/ui/src/*.test.ts`), y se pasa `npm test`.
- Si toca `app/i18n/` o `crates/core/tests/fixtures/`: regenerar con `tools/GoldenDump.java` y revisar el diff.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## Resultado (29-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | Responder por otra sesión no descarta el juez pendiente. Tampoco se pierde si falla el guardado |
| US-002 | Hecha, con otro tope | 128 MB para un archivo del disco. 4 MB, el de las descargas, rechazaría fichas que la propia app exporta |
| US-003 | Hecha | `check_cases`, `check_generator`, `generate_cases` y `judge_info` devuelven un error con clave, y la interfaz lo enseña |
| US-004 | Hecha | `parse_signature` devuelve un `Problem` |
| US-005 | Hecha | `commands/common.rs`; `judge.rs` ya no importa de `leet.rs` |
| US-006 | Hecha con el motor | `Verdict::name` |
| US-007 | Hecha | Los ajustes se escriben sin tenerlos bloqueados (`App::save_settings`), y también los casos juez que llegan con una ficha |
| US-008 | Hecha con la persistencia | `list_sessions` mantiene su firma |
| US-009 | Pendiente | Se decide al medir `panic = "abort"` en `tasks/prd-rust-opt-calidad-transversal.md`, US-012 |

En la interfaz, seis sitios no capturaban el error de un comando o lo enseñaban como `[object Object]`. Cada uno tiene su prueba, que fallaba antes del cambio. El texto de un fallo sale de una sola función, `failure` en `app/ui/src/lib/ipc.ts`.

## User Stories

### US-001: `keep_judge` no descarta el juez de otra sesión (TAU-04)
**Description:** As a mantenedor, I want `keep_judge` to leave a pending judge alone when the session id does not match so that a judge is never lost silently.

**Acceptance Criteria:**
- [x] Confirmar en `judge.rs` (`pub fn keep_judge`, ~234) que `lock(&app.unsaved_judge).take()` vacía el valor antes de comprobar el dueño.
- [x] El valor solo se toma, bajo el bloqueo, si su dueño coincide con `id` (`Option::take_if`).
- [x] La decisión está en `settle`, que recibe cómo guardar y se prueba sin la app. No es la función `keep_decision` prevista: separada del bloqueo no probaría que el valor se conserva.
- [x] Prueba roja→verde: con un juez pendiente de la sesión A, `keep_judge(B, true)` no lo elimina.

### US-002: Límite de tamaño antes de leer un problema importado (TAU-07)
**Description:** As a mantenedor, I want `import_problem` to refuse oversized files before reading them so that a large file cannot exhaust memory.

**Acceptance Criteria:**
- [x] Confirmar en `leet.rs` (~201, `std::fs::read_to_string`) que no hay tope antes de leer.
- [x] **No se reutiliza `MAX_DOWNLOAD`.** Los casos juez pueden ocupar 64 MB (`engine::build`), y el doble al escribirse dentro de la ficha. Cinco casos grandes ya pasan de 4 MB, y una ficha normal lleva 145.
- [x] `metadata().len()` del archivo ya abierto se compara con el tope (`problem_file::read`). El aviso es `leet.fileTooLarge`.
- [x] Prueba: un byte más que el tope da el error; el tamaño exacto se lee. Otra exporta una ficha de más de 4 MB y la vuelve a abrir.

### US-003: Errores de datos con clave, no listas vacías (TAU-09)
**Description:** As a mantenedor, I want a corrupt session to return an error with a key so that the interface can say what is wrong.

**Acceptance Criteria:**
- [x] Confirmar en `leet.rs`: `check_cases` (~279–281, `return Vec::new()`), `check_generator` (~612) y `generate_cases` (~636), y en `judge.rs` `session_of(…).ok()?` y `message("")`.
- [x] Cada uno devuelve `Result<_, Problem>` con una clave de `app/i18n/`. No se usa `message("")`.
- [x] Prueba: una sesión corrupta devuelve un `Problem` con clave, no una lista vacía.
- [x] Los comandos solo cambian al fallar. Se actualizan `ipc.ts`, las pantallas de `ui/src/screens/leet/` y sus pruebas (`Leet.test.ts`, `NewProblem.test.ts`).

### US-004: `parse_signature` con error tipado (TAU-15)
**Description:** As a mantenedor, I want `parse_signature` to return a keyed error instead of a `String` so that its message can be translated.

**Acceptance Criteria:**
- [x] Confirmar en `leet.rs` (~272) que devuelve `Result<Option<String>, String>`.
- [x] Devuelve `Problem` con la clave `error.message` y el texto de siempre como argumento. Ese texto es el de la app Java, que no está en `app/i18n/`.
- [x] Prueba: una firma inválida devuelve la clave esperada.

### US-005: Ciclo entre `judge` y `leet` eliminado (TAU-10)
**Description:** As a mantenedor, I want `judge.rs` not to import from `leet.rs` so that the two command modules can change independently.

**Acceptance Criteria:**
- [x] Confirmar en `judge.rs` (~23): `use super::leet::{MAIN_CLASS, Tools, engine, message, problem, record, session_of, work};`.
- [x] Mover esos helpers a `commands/common.rs` (nuevo), y registrar el módulo en `commands/mod.rs`. Coordinar con el PRD de puente-tauri, que toca `mod.rs`.
- [x] Criterio de aceptación verificable: `grep "super::leet" app/src-tauri/src/commands/judge.rs` no devuelve nada.
- [x] Los comandos IPC tienen los mismos nombres y el mismo comportamiento.

### US-006: Nombre de veredicto en la persistencia (consumidor de ENG-16)
**Description:** As a mantenedor, I want `judge.rs` to use the single verdict-name source once it exists in the engine.

**Acceptance Criteria:**
- [x] Solo tras cerrar `tasks/prd-rust-opt-motor.md`, US-003.
- [x] Sustituir la llamada al nombre duplicado por la fuente única.
- [x] El texto guardado en disco no cambia.

### US-007: Carpeta de JDK sin escritura bajo bloqueo (TAU-08, `add_jdk_folder`)
**Description:** As a mantenedor, I want `add_jdk_folder` to release its lock before writing to disk so that other commands are not blocked.

**Acceptance Criteria:**
- [x] Confirmar en `leet.rs` (`pub async fn add_jdk_folder`, ~375) que la escritura de configuración ocurre con el bloqueo tomado, y que bloquea un worker del runtime.
- [x] Se copian los ajustes y se escribe sin su bloqueo. Un turno aparte (`App::saving`) mantiene el orden: el que escribe después lleva lo más nuevo.
- [x] Inspección: `save_settings` suelta `settings` antes de escribir; lo que se mantiene es el turno, que ningún otro comando espera.

### US-008: Lista de sesiones (TAU-12) — movida a persistencia
**Description:** As a mantenedor, I want the ownership of this finding to be clear.

**Acceptance Criteria:**
- [x] TAU-12 (`list_sessions` → `store.list()`) se implementa en `tasks/prd-rust-opt-persistencia-leet.md`, US-009. Este PRD no la toca.
- [x] `list_sessions` mantiene su firma y su tipo `Summary` para la interfaz.

### US-009: Guardas de `lock()` y `panic = "abort"` (TAU-05, BLOQUEADA por decisión)
**Description:** As a mantenedor, I want the poisoning and join-error code either active or removed, depending on the decision.

**Acceptance Criteria:**
- [ ] No empezar hasta decidir TAU-05 (`panic = "abort"` en `app/Cargo.toml`, línea 47): ver `tasks/prd-rust-opt-calidad-transversal.md`.
- [ ] Cuando se decida: el código de recuperación de `lock()` y de `JoinError` en `leet.rs` se mantiene o se elimina según la decisión, con la nota en el código.

## Functional Requirements
- FR-1: Los comandos IPC de Leet tienen el mismo nombre y devuelven la misma información para casos válidos.
- FR-2: Un fichero de problema mayor que el tope (128 MB) se rechaza con un mensaje, no se lee.
- FR-3: Un juez de otra sesión nunca se descarta al decidir sobre una sesión distinta.

## Non-Goals
- Cambiar nombres de comandos IPC ni rediseñar la interfaz de Leet.
- Cambiar textos de `app/i18n/` a mano.
- Añadir permisos por comando (TAU-03 es del PRD de puente-tauri).

## Technical Considerations
- Capítulo 4 (errores): un `Problem` con clave es el contrato con la interfaz.
- Capítulo 8 (documentación): los comandos IPC no tienen `# Errors`; la documentación va en el módulo `common.rs`.
- Capítulo 3 (medir antes de cambiar) para US-007 y US-008.
- Coordinar: `Verdict` y `Language` (motor), juez (`judge.rs`/`judge_cases.rs`), persistencia (`store.rs`).

## Success Metrics
- Ningún `Vec::new()` ni `message("")` en un camino de error de los comandos.
- `grep "super::leet"` en `judge.rs`: cero resultados.
- `npm test` y `cargo test` verdes con las pruebas nuevas.

## Open Questions
- Resuelta (TAU-09): no lo mostraba. `Cases.svelte`, `Generator.svelte`, `Leet.svelte` y `NewProblem.svelte` no capturaban el error.
- Resuelta (TAU-12): medida en `tasks/prd-rust-opt-persistencia-leet.md`.
