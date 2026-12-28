# PRD: Optimización Rust — puente Tauri (arranque, estado, OnliCode y notas)

## Overview
Cubre `app/src-tauri/src/main.rs` (170 líneas), `state.rs` (66), `commands/mod.rs` (5), `commands/onli.rs` (369), `commands/notes.rs` (180) y `commands/shell.rs` (147), más la configuración de permisos de Tauri (`app/src-tauri/build.rs` y `app/src-tauri/capabilities/default.json`).

Este módulo es la frontera con la interfaz: arranque, estado compartido, comandos de OnliCode y notas, y permisos IPC. Los comandos de Leet y del juez están en `tasks/prd-rust-opt-ipc-leet-juez.md`.

Ya corregidos: TAU-02 (arranque sin `expect`) y SCR-01 (guardia de `Mutex` en `onli.rs`).

Hallazgos pendientes: TAU-01 (consumidor, decisión en el PRD de proyecto), TAU-03 (decisión), TAU-08 (parte de `notes.rs`, `shell.rs`, `onli.rs`), TAU-11, TAU-14, TAU-16, TAU-17. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- La configuración de permisos IPC refleja un modelo de amenazas decidido.
- El cursor de OnliCode no se borra en cada guardado si la app Java lo conserva.
- Las rutas que llegan de la interfaz se validan antes de crear o renombrar.
- El arranque no tiene índices ni `process::exit` dentro de `setup`.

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
- Si cambia la forma de un comando IPC, se actualiza `app/ui/src/lib/ipc.ts` y sus pruebas en el mismo cambio.
- Si una historia cambia el estado guardado en disco (p. ej. `cursorPosition`), se regenera con `tools/GoldenDump.java` y se compara con la app Java.
- Historias de permisos y arranque: verificación manual con la app en marcha (invocar un comando sin permiso desde la consola de WebView2). No basta con compilar.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## User Stories

### US-001: `AppManifest` y permisos por comando (TAU-03, BLOQUEADA por decisión)
**Description:** As a mantenedor, I want each IPC command to be allowed only where it is needed so that code running in the WebView cannot reach every command.

**Acceptance Criteria:**
- [ ] No empezar hasta decidir el modelo de amenazas (`docs/RUST_AUDIT_REPORT.md`, sección 5, punto 2): permisos por comando y `open_project` limitado a carpetas elegidas, o aceptar el riesgo con la CSP actual.
- [ ] Confirmar en `app/src-tauri/build.rs` que `tauri_build::build()` se llama sin `AppManifest`.
- [ ] Cuando se decida: `AppManifest::commands` con permisos por comando en `capabilities/default.json`.
- [ ] Verificación manual: un comando no listado devuelve error desde el WebView. Registrar el resultado.

### US-002: Cursor de OnliCode conservado en el guardado (TAU-11, BLOQUEADA hasta comparar con Java)
**Description:** As a mantenedor, I want `cursorPosition` kept across saves, as the Java app does, so that a user does not lose the cursor position.

**Acceptance Criteria:**
- [ ] Antes de cambiar, comparar con la app Java: cargar la fixture (`cursorPosition: 1234`), guardar preferencias y comprobar si Java conserva el valor. Registrar la prueba.
- [ ] Confirmar en `commands/onli.rs` (`pub fn save_project_state`, ~145) que cada guardado pone `cursor_position = 0`, y que la interfaz no envía el cursor.
- [ ] Si Java lo conserva: no escribir ese campo desde `save_project_state`, o pasarlo desde la interfaz.
- [ ] Prueba: cargar la fixture, guardar, y comprobar que `cursorPosition` sigue en 1234.
- [ ] Cualquier cambio del fichero en disco pasa por `tools/GoldenDump.java`.

### US-003: Nombres nuevos y renombrados validados dentro de la carpeta (TAU-16)
**Description:** As a mantenedor, I want new and renamed entries checked against the project folder so that an empty or escaping name is refused.

**Acceptance Criteria:**
- [ ] Confirmar en `commands/onli.rs` (`pub fn check_new_entry` ~203 y `pub fn check_rename` ~213) que no se comprueba que la ruta quede dentro de la carpeta (`inside()`).
- [ ] Un nombre vacío (`Some("")`) devuelve un `Problem` con clave.
- [ ] Un nombre con `..` o separadores devuelve error.
- [ ] Prueba: `check_new_entry(folder, "")` y `check_new_entry(folder, "..\\x")` devuelven error.

### US-004: Preferencias copiadas con `From` (TAU-17)
**Description:** As a mantenedor, I want the field-by-field copy between `Prefs` and `PanelPrefs` replaced with conversions so that a new field cannot be forgotten.

**Acceptance Criteria:**
- [ ] Confirmar la copia campo a campo en `commands/onli.rs` (~150): `Prefs` (línea ~29) a `PanelPrefs` (`crates/core/src/onli_state.rs`, ~23).
- [ ] Implementar `From` en ambos sentidos. El código de la copia se sustituye por la conversión.
- [ ] Prueba: ida y vuelta conserva todos los campos.

### US-005: Arranque sin índices ni `process::exit` en `setup` (TAU-14, `main.rs`)
**Description:** As a mantenedor, I want the startup code to report errors through Tauri's error path so that the app can show them.

**Acceptance Criteria:**
- [ ] Confirmar en `main.rs`: `app.config().app.windows[0]` (~63), `std::process::exit(1)` dentro de `setup` (~83) y `.replace("{0}", …)` (~57).
- [ ] `windows[0]` se sustituye por una búsqueda segura o un valor por defecto documentado.
- [ ] `process::exit(1)` dentro de `setup` se sustituye por devolver `Err`, de forma que Tauri lo gestione.
- [ ] `.replace("{0}", …)` se sustituye por el formateo de `texts` que ya usa el resto del arranque. El texto que ve la persona usuaria no cambia.
- [ ] El `expect` de la línea ~164 está dentro de `#[cfg(test)]`: no se cambia.

### US-006: Escritura de ajustes y notas sin bloqueo durante el disco (TAU-08, `notes.rs`, `shell.rs`, `onli.rs`)
**Description:** As a mantenedor, I want disk writes to happen outside the state lock so that other commands are not blocked by a slow disk.

**Acceptance Criteria:**
- [ ] Medir antes de cambiar: el tiempo que el bloqueo está tomado durante un guardado en `notes.rs`, `shell.rs` y `save_project_state` (con `--release`).
- [ ] Si es medible: clonar los datos, soltar el bloqueo y escribir fuera. Si el bloqueo evita escrituras cruzadas, documentarlo con un comentario `//`.
- [ ] Ninguna escritura de disco ocurre con el bloqueo de `App` tomado sin esa justificación.

### US-007: Llamadas de rutas tras la decisión TAU-01 (consumidor)
**Description:** As a mantenedor, I want the commands that read links to use the new `ensure_inside` behaviour once decided.

**Acceptance Criteria:**
- [ ] Solo tras cerrar TAU-01 en `tasks/prd-rust-opt-proyecto-onlicode.md`, US-001.
- [ ] `notes.rs` y `onli.rs` que llaman a `ensure_inside` se ajustan a la decisión, sin cambiar sus mensajes.

## Functional Requirements
- FR-1: Un comando IPC sin permiso (cuando se decida TAU-03) devuelve error desde la interfaz.
- FR-2: `cursorPosition` no se pierde en un guardado normal (cuando se decida TAU-11).
- FR-3: Un nombre vacío o que escapa de la carpeta no se crea ni se renombra.
- FR-4: Un fallo de arranque no cierra la app sin aviso.

## Non-Goals
- Cambiar la CSP o la configuración de ventanas (`tauri.conf.json`), salvo lo que decida TAU-03.
- Rediseñar la interfaz de OnliCode.
- Cambiar nombres de comandos IPC.

## Technical Considerations
- Capítulo 4 (errores): `Problem` con clave hacia la interfaz; `setup` devuelve `Err`.
- Capítulo 9 (punteros y concurrencia): el bloqueo de `App` no se mantiene durante E/S (US-006).
- `commands/mod.rs` se toca también desde `tasks/prd-rust-opt-ipc-leet-juez.md` (US-005, `common.rs`): coordinar.
- La decisión TAU-03 necesita una prueba manual con la app en marcha; no es automatizable en CI.

## Success Metrics
- `grep "windows\[0\]\|process::exit"` en `main.rs`: cero resultados.
- Preferencias ida y vuelta sin pérdida de campos (US-004).
- `cursorPosition` = 1234 tras guardar, si se confirma la conducta de Java (US-002).

## Open Questions
- TAU-03: ¿permisos por comando o aceptar el riesgo con la CSP actual?
- TAU-11: ¿la app Java conserva `cursorPosition` tras guardar?
- TAU-14: ¿qué texto muestra el arranque cuando falla? Se mantiene el actual.
