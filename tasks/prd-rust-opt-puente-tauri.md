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

## Resultado (29-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | Los 63 comandos tienen su permiso en `capabilities/default.json`. Uno sin permiso se rechaza |
| US-002 | Sin cambio | La app Java también guarda el cursor en 0 |
| US-003 | Hecha | El aviso mientras se escribe un nombre hace la misma comprobación que crear o renombrar |
| US-004 | Hecha de otra forma | `PanelPrefs` viaja a la interfaz tal cual: ya no hay nada que copiar |
| US-005 | Hecha, salvo `process::exit` | Sin `windows[0]` ni `.replace`. `process::exit(1)` se queda, explicado en el código |
| US-006 | Hecha | El estado y los ajustes se escriben sin tenerlos bloqueados |
| US-007 | Hecha con el módulo del proyecto | `notes.rs` y `onli.rs` comprueban el destino de los enlaces |

Alcance de los permisos: la app solo tiene la ventana `main`, que necesita todos los comandos. Lo que se gana es que otra ventana, o un comando nuevo, no tenga acceso hasta que alguien lo escriba en la lista. No limita lo que puede hacer un código que ya corra dentro de `main`.

## User Stories

### US-001: `AppManifest` y permisos por comando (TAU-03)
**Description:** As a mantenedor, I want each IPC command to be allowed only where it is needed so that code running in the WebView cannot reach every command.

**Acceptance Criteria:**
- [x] Decidido: permisos por comando. `open_project` sigue admitiendo cualquier carpeta, como la app Java.
- [x] Confirmar en `app/src-tauri/build.rs` que `tauri_build::build()` se llama sin `AppManifest`.
- [x] `AppManifest::commands` con permisos por comando en `capabilities/default.json`. `build.rs` lee la lista de ahí, para no escribirla dos veces. Una prueba la compara con `generate_handler!`.
- [x] Verificación manual en un `.exe` compilado sin el permiso de `task_box`: la ventana recibe `Command task_box not allowed by ACL`, y `boot` y `render_markdown` responden.

### US-002: Cursor de OnliCode conservado en el guardado (TAU-11)
**Description:** As a mantenedor, I want `cursorPosition` kept across saves, as the Java app does, so that a user does not lose the cursor position.

**Acceptance Criteria:**
- [x] Comparado leyendo el código de Java, no ejecutándolo: la única llamada a `setCursorPosition` es `state.setCursorPosition(0)`, en `OnliCodeWindow.java:232`.
- [x] Confirmar en `commands/onli.rs` (`pub fn save_project_state`, ~145) que cada guardado pone `cursor_position = 0`, y que la interfaz no envía el cursor.
- [x] No aplica: Java no lo conserva.
- [x] No aplica: Java no lo conserva.
- [x] No aplica: el fichero en disco no cambia.

### US-003: Nombres nuevos y renombrados validados dentro de la carpeta (TAU-16)
**Description:** As a mantenedor, I want new and renamed entries checked against the project folder so that an empty or escaping name is refused.

**Acceptance Criteria:**
- [x] Confirmar en `commands/onli.rs` (`pub fn check_new_entry` ~203 y `pub fn check_rename` ~213) que no se comprueba que la ruta quede dentro de la carpeta (`inside()`).
- [x] Ya lo hacía: un nombre vacío da `name.ending`.
- [x] Ya lo hacía. Lo que faltaba era la carpeta: con una de fuera del proyecto, el aviso decía si un archivo existía. Ahora da `onlicode.openFailed` sin consultarlo.
- [x] Prueba sobre `project::new_target` y `project::renamed_target`, que son las que usan los dos comandos y también crear y renombrar.

### US-004: Preferencias copiadas con `From` (TAU-17)
**Description:** As a mantenedor, I want the field-by-field copy between `Prefs` and `PanelPrefs` replaced with conversions so that a new field cannot be forgotten.

**Acceptance Criteria:**
- [x] Confirmar la copia campo a campo en `commands/onli.rs` (~150): `Prefs` (línea ~29) a `PanelPrefs` (`crates/core/src/onli_state.rs`, ~23).
- [x] En vez de dos `From`, `PanelPrefs` se serializa directamente y `Prefs` desaparece: un campo nuevo no se puede olvidar porque no hay copia.
- [x] Prueba: ida y vuelta conserva todos los campos.

### US-005: Arranque sin índices ni `process::exit` en `setup` (TAU-14, `main.rs`)
**Description:** As a mantenedor, I want the startup code to report errors through Tauri's error path so that the app can show them.

**Acceptance Criteria:**
- [x] Confirmar en `main.rs`: `app.config().app.windows[0]` (~63), `std::process::exit(1)` dentro de `setup` (~83) y `.replace("{0}", …)` (~57).
- [x] `windows.first()` y, si no hubiera ninguna, la ventana por defecto de Tauri.
- [ ] **No se cambia.** En Tauri 2.13.1, un `Err` en `setup` provoca un pánico (`Failed to setup app`, `app.rs`) y `run` no llega a devolverlo: la app se cerraría sin avisar, contra FR-4.
- [x] `.replace("{0}", …)` se sustituye por el formateo de `texts` que ya usa el resto del arranque. El texto que ve la persona usuaria no cambia.
- [x] El `expect` de la línea ~164 está dentro de `#[cfg(test)]`: no se cambia.

### US-006: Escritura de ajustes y notas sin bloqueo durante el disco (TAU-08, `notes.rs`, `shell.rs`, `onli.rs`)
**Description:** As a mantenedor, I want disk writes to happen outside the state lock so that other commands are not blocked by a slow disk.

**Acceptance Criteria:**
- [x] Medido: un guardado de 2 KB tarda entre 3,4 y 29 ms según el día, casi todo en `sync_all`, y era tiempo con el bloqueo tomado.
- [x] Se copia el estado y se escribe fuera. Un turno aparte mantiene el orden: la copia se hace ya con el turno, así que el que escribe después lleva lo más nuevo. Prueba que falla si la copia se hace antes.
- [x] Ninguna escritura de disco ocurre con el bloqueo de `App` tomado sin esa justificación.

### US-007: Llamadas de rutas tras la decisión TAU-01 (consumidor)
**Description:** As a mantenedor, I want the commands that read links to use the new `ensure_inside` behaviour once decided.

**Acceptance Criteria:**
- [x] Solo tras cerrar TAU-01 en `tasks/prd-rust-opt-proyecto-onlicode.md`, US-001.
- [x] `notes.rs` y `onli.rs` que llaman a `ensure_inside` se ajustan a la decisión, sin cambiar sus mensajes.

## Functional Requirements
- FR-1: Un comando IPC sin permiso (cuando se decida TAU-03) devuelve error desde la interfaz.
- FR-2: `cursorPosition` se guarda en 0, como en la app Java.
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
- `windows[0]` no aparece en el arranque de `main.rs`. `process::exit` aparece una vez, con su motivo.
- Preferencias ida y vuelta sin pérdida de campos (US-004).
- `cursorPosition` = 0 tras guardar, como en Java (US-002).

## Open Questions
- Resuelta (TAU-03): permisos por comando.
- Resuelta (TAU-11): no lo conserva.
- Resuelta (TAU-14): el mismo texto, `app.startFailed`.
