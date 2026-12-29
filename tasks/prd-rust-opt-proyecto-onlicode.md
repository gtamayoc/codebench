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

## Resultado (29-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | `ensure_target_inside` comprueba el destino de un enlace al leer, abrir o ejecutar. Una nota de una carpeta `notes/` enlazada fuera ya no se lee. Borrar un enlace borra solo el enlace |
| US-002 | Hecha | Cada `config.json` dañado se guarda en `.corrupt`, `.corrupt-2`… sin sustituir ninguno ni repetir uno igual, hasta 20 |
| US-003 | Hecha | Un disco lleno, un archivo en uso o la red caída ya no cambian la carpeta de datos |
| US-004 | Hecha | Los recientes se comparan con `project_key`, al añadir y al cargar |
| US-005 | Hecha | `create` valida el nombre y la carpeta. Antes, `../fuera` creaba el archivo fuera de `notes/` |
| US-006 | Hecha, con una mejora mayor | Al llegar al tope no se listan más carpetas. El tiempo estaba en consultar el disco por cada archivo, y ya no se hace |
| US-007 | Bloqueo sin cambio, por análisis | El bloqueo protege el orden de dos guardados del mismo archivo. Lo que ya está escrito no se vuelve a escribir |
| US-008 | Hecha | Documentada la E/S de las cuatro funciones |
| US-009 | Hecha | `testing::Folder`, que se borra sola |
| US-010 | Hecha | `# Errors` en todo el núcleo: `clippy::missing_errors_doc` sin avisos |

Mediciones (`release`, frente a `422ffc9`):

| | Antes | Ahora |
| --- | --- | --- |
| Árbol de 30 000 entradas (tope de 20 000) | 1 390 ms | 155 ms |
| Árbol de 3 300 entradas | 133 ms | 25 ms |
| Guardar una sesión pequeña y su estado | 11,7 ms | 7,0 ms |

El árbol sale igual que antes, entrada por entrada, en los dos casos.

Diferencias con la app Java, a propósito:
- Java, al borrar un enlace a una carpeta, borra también lo que hay en su destino. Rust borra solo el enlace.
- Java lee a través de un enlace que sale del proyecto. Rust da un error.
- Java repite un proyecto en recientes si su ruta se escribe de otra forma. Rust no.

## User Stories

### US-001: Enlaces dentro de un proyecto (TAU-01)
**Description:** As a mantenedor, I want `ensure_inside` to check the real target of a link so that a link inside the project cannot read a file outside it.

**Acceptance Criteria:**
- [x] Decidido TAU-01: borrar un enlace borra el enlace, y leer fuera del proyecto a través de él es un error (`tasks/rust-optimizacion-indice.md`, sección 3).
- [x] Confirmar en `project.rs` (`ensure_inside`, ~67) que `ancestors().skip(1)` no canoniza el último componente.
- [x] `read_text` y `open_file` de un enlace a un archivo externo devuelven error. También ejecutar, `find_source` y el último archivo abierto.
- [x] Borrar un enlace dentro del proyecto sigue funcionando.
- [x] Prueba con una unión de carpetas, que no necesita privilegios. La de `symlink_file` está con `#[ignore]` y su motivo: aparece como ignorada, no como pasada. **No se ha ejecutado:** esta cuenta de Windows no puede crear enlaces simbólicos.

### US-002: Copia de configuración dañada con retención (DOM-17)
**Description:** As a mantenedor, I want a second corrupt `config.json` not to overwrite the first backup.

**Acceptance Criteria:**
- [x] Decidido: numeración, sin repetir contenido y con límite de 20.
- [x] Confirmar en `config.rs` (~55) que `std::fs::copy(&file, file.with_extension("json.corrupt"))` sobrescribe el destino sin comprobar.
- [x] Prueba: dos cargas de `config.json` dañados distintos dejan dos copias con contenido distinto.
- [x] `config.json` válido no genera copias.

### US-003: Error transitorio no cambia la carpeta de datos (DOM-05)
**Description:** As a mantenedor, I want only a permission error to move data to `%LOCALAPPDATA%` so that a transient failure does not hide the user's sessions.

**Acceptance Criteria:**
- [x] Confirmar en `data_dir.rs` (`fn can_write`, ~58) que cualquier error se trata como falta de permiso.
- [x] Solo activan el respaldo el acceso denegado, el disco protegido contra escritura y el error 2 de Windows («archivo no encontrado») al crear un archivo en una carpeta que existe. Hay usuarios que describen ese error con el «acceso controlado a carpetas»; Microsoft no lo documenta.
- [x] La decisión se separa en una función pura (`is_read_only`) y se prueba con varios errores de Windows. Recibe el error y no su `ErrorKind`, porque Rust da `NotFound` también con la red caída.
- [x] El comportamiento con permisos reales no cambia.

### US-004: Identidad de proyecto en recientes (DOM-06)
**Description:** As a mantenedor, I want the recent project list to use the same identity as the rest of the code so that the same folder is not listed twice.

**Acceptance Criteria:**
- [x] Confirmar en `onli_state.rs` (`add_recent_project`) que compara el texto literal, y en `project.rs` (`project_key`) que usa otra identidad.
- [x] `add_recent_project` y la carga deduplican con `project_key`.
- [x] Prueba: `add("C:\\P")` y `add("c:\\p\\")` dejan un solo reciente.
- [x] El orden de los recientes se conserva.

### US-005: Creación de notas validada dentro de `create` (DOM-03)
**Description:** As a mantenedor, I want `notes_store::create` to validate its own input so that a future caller cannot escape `notes/`.

**Acceptance Criteria:**
- [x] Confirmar en `notes_store.rs` (`pub fn create`, ~77) que no valida el nombre ni la ruta final.
- [x] `create` valida que la ruta queda dentro de `notes/` y que el nombre es válido.
- [x] Si `write_all` falla, el fichero recién creado se borra. Por inspección: no hay una forma fiable de provocar ese fallo en una prueba.
- [x] Prueba: `create(root, "../fuera", "")` falla y no crea nada.

### US-006: Recorrido de árbol con tope correcto (DOM-12)
**Description:** As a mantenedor, I want the capped project tree to stop when the cap is reached so that no extra folders are read.

**Acceptance Criteria:**
- [x] Confirmar en `project.rs` (`fn tree_capped`, ~157–183) que el `while let` sigue sacando carpetas de la cola cuando `remaining == 0`.
- [x] Prueba roja→verde: un árbol con más carpetas que el tope no lee carpetas después de agotarlo (contar las carpetas leídas con un contador de prueba o con el número de nodos devueltos).
- [x] Corregir con `while remaining > 0` o con un `break` etiquetado, según quede más claro.

### US-007: Escritura atómica sin bloqueo global innecesario (DOM-09)
**Description:** As a mantenedor, I want `write_atomic` to lock only what needs it, and its comment to be true.

**Acceptance Criteria:**
- [x] Confirmar en `files.rs` el `Mutex` global de `write_atomic` y el comentario que dice que el nombre temporal no es único.
- [x] Los nombres temporales ya son únicos. El bloqueo protege otra cosa: que de dos guardados del mismo archivo quede el último en llegar, y no el que antes termine de escribir.
- [x] `sync_all` se queda dentro del bloqueo: es casi todo el tiempo del guardado, y sacarlo perdería ese orden. Se ahorra de otra forma: no se escribe lo que ya está escrito.
- [x] El comentario se corrige para describir lo que hace el código.
- [x] Prueba: escrituras concurrentes sobre ficheros distintos terminan sin error.

### US-008: Funciones con nombre de cálculo que hacen E/S (DOM-13, P3)
**Description:** As a mantenedor, I want functions whose names suggest a pure computation to document their I/O.

**Acceptance Criteria:**
- [x] Lista de funciones confirmadas: `root_file`, `project_key` (usa `current_dir`), `resolve` (`data_dir.rs`) y `config::normalized`.
- [x] Cada una documenta sus efectos en la doc comment (`///`), o se separa la E/S en otra función si la lógica lo permite.
- [x] Ningún cambio de comportamiento.

### US-009: Carpetas temporales de las pruebas con guarda (TST-10)
**Description:** As a mantenedor, I want the inline tests of `files.rs` and `project.rs` to clean their temporary folders on drop.

**Acceptance Criteria:**
- [x] Confirmar en `files.rs` (~65, `cb-files-…`) y `project.rs` que la carpeta temporal no tiene guarda y usa `unwrap` sin mensaje.
- [x] Usar un guard con `Drop` (o el helper `Temp` si cabe en el módulo) que borra la carpeta.
- [x] Ningún `unwrap` sin mensaje en estas pruebas.

### US-010: `# Errors` en la API de proyectos, notas y configuración (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of these APIs documented.

**Acceptance Criteria:**
- [x] Sección `# Errors` en las funciones públicas de `project.rs`, `notes_store.rs`, `config.rs` y `data_dir.rs` que devuelven `Result`.
- [x] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: La estructura del árbol de proyecto, los nombres de notas y las rutas de la carpeta de datos no cambian para ningún caso válido.
- FR-2: Ninguna copia de configuración dañada se sobrescribe.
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
- Resuelta (TAU-01): borrar un enlace borra el enlace.
- Resuelta (DOM-17): numeración con límite.
- Resuelta (DOM-09): el bloqueo protege el orden de los guardados del mismo archivo.
