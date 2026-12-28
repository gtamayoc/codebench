# PRD: Optimización Rust — proyectos OnliCode, configuración y datos del workspace

## Overview
Cubre `app/crates/core/src/project.rs` (349 líneas), `onli_state.rs` (268), `onli_run.rs` (219), `notes_store.rs` (99), `outbox.rs` (82), `files.rs` (81), `config.rs` (155) y `data_dir.rs` (67). Gestionan la carpeta de datos (`workspace/`), los proyectos OnliCode (árbol, rutas, recientes), las notas, la configuración y la escritura atómica de ficheros.

El P1 de `config.rs` y `onli_state.rs` (DOM-02, lectura tolerante) está corregido en parte con prueba. Quedan pendientes dos decisiones (TAU-01 y DOM-17) y varios hallazgos P2/P3 que este PRD cubre.

Hallazgos de este módulo: TAU-01 (decisión), DOM-03, DOM-05, DOM-06, DOM-09, DOM-12, DOM-13, DOM-17 (decisión), TST-10 (pruebas en línea), DOC-01 de estos ficheros. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Ninguna ruta de proyecto escapa de su carpeta sin una decisión explícita (TAU-01).
- Un error transitorio al comprobar escritura no cambia la carpeta de datos.
- Un mismo proyecto no aparece dos veces en recientes por diferencias de escritura.
- Las funciones con nombre de cálculo que hacen E/S quedan documentadas o separadas.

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
- Las pruebas con enlaces simbólicos necesitan privilegio de creación de enlaces en Windows. Si falta, la prueba debe fallar con mensaje, no pasar en silencio.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## User Stories

### US-001: Enlaces dentro de un proyecto (TAU-01, BLOQUEADA por decisión)
**Description:** As a mantenedor, I want `ensure_inside` to check the real target of a link so that a link inside the project cannot read a file outside it.

**Acceptance Criteria:**
- [ ] No empezar hasta decidir TAU-01 (`docs/RUST_AUDIT_REPORT.md`, sección 5, punto 1): ¿borrar un enlace significa borrar el enlace o su destino?
- [ ] Confirmar en `project.rs` (`ensure_inside`, ~67) que `ancestors().skip(1)` no canoniza el último componente.
- [ ] Cuando se decida: `read_text` y `open_file` de un enlace a un archivo externo devuelven error.
- [ ] Borrar un enlace dentro del proyecto sigue funcionando.
- [ ] Pruebas con `std::os::windows::fs::symlink_file`; si el equipo no tiene el privilegio, la prueba falla con mensaje (ver Quality Gates).

### US-002: Copia de configuración dañada con retención (DOM-17, BLOQUEADA por decisión)
**Description:** As a mantenedor, I want a second corrupt `config.json` not to overwrite the first backup.

**Acceptance Criteria:**
- [ ] No empezar hasta decidir la política de retención (`docs/RUST_AUDIT_REPORT.md`, sección 5, punto 6): marca de tiempo, numeración o límite.
- [ ] Confirmar en `config.rs` (~55) que `std::fs::copy(&file, file.with_extension("json.corrupt"))` sobrescribe el destino sin comprobar.
- [ ] Prueba: dos cargas de `config.json` dañados distintos dejan dos copias con contenido distinto.
- [ ] `config.json` válido no genera copias.

### US-003: Error transitorio no cambia la carpeta de datos (DOM-05)
**Description:** As a mantenedor, I want only a permission error to move data to `%LOCALAPPDATA%` so that a transient failure does not hide the user's sessions.

**Acceptance Criteria:**
- [ ] Confirmar en `data_dir.rs` (`fn can_write`, ~58) que cualquier error se trata como falta de permiso.
- [ ] Solo `io::ErrorKind::PermissionDenied` (o el equivalente de solo lectura de Windows) activa el respaldo.
- [ ] La decisión se separa en una función pura (`fn fallback_for(kind: io::ErrorKind) -> bool`) y se prueba con varios tipos de error.
- [ ] El comportamiento con permisos reales no cambia.

### US-004: Identidad de proyecto en recientes (DOM-06)
**Description:** As a mantenedor, I want the recent project list to use the same identity as the rest of the code so that the same folder is not listed twice.

**Acceptance Criteria:**
- [ ] Confirmar en `onli_state.rs` (`add_recent_project`) que compara el texto literal, y en `project.rs` (`project_key`) que usa otra identidad.
- [ ] `add_recent_project` y la carga deduplican con `project_key`.
- [ ] Prueba: `add("C:\\P")` y `add("c:\\p\\")` dejan un solo reciente.
- [ ] El orden de los recientes se conserva.

### US-005: Creación de notas validada dentro de `create` (DOM-03)
**Description:** As a mantenedor, I want `notes_store::create` to validate its own input so that a future caller cannot escape `notes/`.

**Acceptance Criteria:**
- [ ] Confirmar en `notes_store.rs` (`pub fn create`, ~77) que no valida el nombre ni la ruta final.
- [ ] `create` valida que la ruta queda dentro de `notes/` y que el nombre es válido.
- [ ] Si `write_all` falla, el fichero recién creado se borra.
- [ ] Prueba: `create(root, "../fuera", "")` falla y no crea nada.

### US-006: Recorrido de árbol con tope correcto (DOM-12)
**Description:** As a mantenedor, I want the capped project tree to stop when the cap is reached so that no extra folders are read.

**Acceptance Criteria:**
- [ ] Confirmar en `project.rs` (`fn tree_capped`, ~157–183) que el `while let` sigue sacando carpetas de la cola cuando `remaining == 0`.
- [ ] Prueba roja→verde: un árbol con más carpetas que el tope no lee carpetas después de agotarlo (contar las carpetas leídas con un contador de prueba o con el número de nodos devueltos).
- [ ] Corregir con `while remaining > 0` o con un `break` etiquetado, según quede más claro.

### US-007: Escritura atómica sin bloqueo global innecesario (DOM-09)
**Description:** As a mantenedor, I want `write_atomic` to lock only what needs it, and its comment to be true.

**Acceptance Criteria:**
- [ ] Confirmar en `files.rs` el `Mutex` global de `write_atomic` y el comentario que dice que el nombre temporal no es único.
- [ ] Decidir: si los nombres temporales ya son únicos por UUID, el bloqueo solo protege la sustitución del destino. Anotar la conclusión.
- [ ] `sync_all` se hace fuera del bloqueo si no protege nada.
- [ ] El comentario se corrige para describir lo que hace el código.
- [ ] Prueba: escrituras concurrentes sobre ficheros distintos terminan sin error.

### US-008: Funciones con nombre de cálculo que hacen E/S (DOM-13, P3)
**Description:** As a mantenedor, I want functions whose names suggest a pure computation to document their I/O.

**Acceptance Criteria:**
- [ ] Lista de funciones confirmadas: `root_file`, `project_key` (usa `current_dir`), `resolve` (`data_dir.rs`) y `config::normalized`.
- [ ] Cada una documenta sus efectos en la doc comment (`///`), o se separa la E/S en otra función si la lógica lo permite.
- [ ] Ningún cambio de comportamiento.

### US-009: Carpetas temporales de las pruebas con guarda (TST-10)
**Description:** As a mantenedor, I want the inline tests of `files.rs` and `project.rs` to clean their temporary folders on drop.

**Acceptance Criteria:**
- [ ] Confirmar en `files.rs` (~65, `cb-files-…`) y `project.rs` que la carpeta temporal no tiene guarda y usa `unwrap` sin mensaje.
- [ ] Usar un guard con `Drop` (o el helper `Temp` si cabe en el módulo) que borra la carpeta.
- [ ] Ningún `unwrap` sin mensaje en estas pruebas.

### US-010: `# Errors` en la API de proyectos, notas y configuración (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of these APIs documented.

**Acceptance Criteria:**
- [ ] Sección `# Errors` en las funciones públicas de `project.rs`, `notes_store.rs`, `config.rs` y `data_dir.rs` que devuelven `Result`.
- [ ] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: La estructura del árbol de proyecto, los nombres de notas y las rutas de la carpeta de datos no cambian para ningún caso válido.
- FR-2: Ninguna copia de configuración dañada se sobrescribe sin aviso (hasta que se decida DOM-17, se conserva la copia actual).
- FR-3: Un error transitorio al comprobar escritura no mueve la carpeta de datos.

## Non-Goals
- Cambiar la política de rutas de la aplicación más allá de TAU-01 decidido.
- Cambiar las claves de `config.json` ni el formato de `onli-state.json`.
- Cambiar la lógica de los recientes más allá de la identidad (DOM-06).

## Technical Considerations
- Capítulo 4 (errores) y capítulo 9 (`Mutex`): el bloqueo global de US-007 se elimina solo si el análisis lo permite.
- `project_key` se usa en `commands/onli.rs` y en `notes.rs`: cualquier cambio se coordina con `tasks/prd-rust-opt-puente-tauri.md`.
- TAU-11 (cursor de OnliCode): el campo se lee y escribe aquí, pero el bug está en `save_project_state` (`commands/onli.rs`). Ver el PRD de puente-tauri.
- Las rutas de Windows (`C:\`, mayúsculas) se prueban con casos explícitos.

## Success Metrics
- Recientes sin duplicados para variantes de la misma carpeta (prueba de US-004).
- Ningún `unwrap` sin mensaje en las pruebas de `files.rs` y `project.rs`.
- Decisiones TAU-01 y DOM-17 tomadas o marcadas como bloqueo explícito en el índice.

## Open Questions
- TAU-01: ¿borrar un enlace borra el enlace o su destino?
- DOM-17: ¿marca de tiempo, numeración o límite de copias?
- DOM-09: ¿el bloqueo global protege algo que no protege el UUID del nombre temporal?
