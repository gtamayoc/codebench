# Optimización Rust por módulo — índice

**Rama:** `optimizacion/rust-por-modulo` (desde `main`, base `5cb7d36`).
**Origen:** auditoría de `rust-best-practices` del 28/12/2026: `docs/PRD_RUST_BEST_PRACTICES.md` (catálogo, sección 17), `docs/RUST_AUDIT_REPORT.md` (informe) y `docs/RUST_IMPLEMENTATION_PLAN.md` (plan).
**Estado:** solo PRD. No hay cambios de código en esta rama. La implementación empieza tras la revisión.

## 1. Línea base verificada

Antes de redactar los PRD se ejecutó la puerta de `AGENTS.md`, desde `app/`, sin cambios de código:

| Comprobación | Resultado |
| --- | --- |
| `cargo fmt --all -- --check` | pasa |
| `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings` | pasa |
| `cargo clippy --workspace --all-targets -- -D warnings` (AGENTS.md) | pasa |
| `cargo test --workspace --all-features --locked --no-fail-fast` | 0 fallos, 1 ignorada. La suma del registro es 132 pruebas pasadas; el informe dice 125. No conciliado: la diferencia no es un fallo |
| `npm run check`, `npm test`, `npm run build` | pasan |
| `npm run build:exe` y `tools\e2e.ps1` | **no ejecutados** (requieren escritorio aparte; antes de entregar el `.exe`) |

## 2. Módulos y PRD

Cada fichero de Rust pertenece a un único módulo, para que las ramas de trabajo no se pisen.

| # | Módulo | PRD | Ficheros | Hallazgos pendientes | Bloqueos |
| --- | --- | --- | --- | --- | --- |
| 1 | Motor | `tasks/prd-rust-opt-motor.md` | `crates/core/src/engine/*`, `tools.rs` | ENG-03, ENG-04, ENG-09, ENG-11, ENG-12, ENG-13, ENG-15, ENG-16, ENG-17, UTL-10 (parte), DOC-01 | DOM-01 (US-006) |
| 2 | Procesos y FFI | `tasks/prd-rust-opt-procesos-ffi.md` | `process.rs`, `alert.rs`, `browser.rs`, `clipboard.rs`, `log.rs` | ENG-05, ENG-06, ENG-13 (keep_alive), ENG-14, UTL-13, TST-11, DOC-01 | ninguno |
| 3 | Juez | `tasks/prd-rust-opt-juez.md` | `judge.rs`, `judge_cases.rs`, `submissions.rs` | ENG-07, ENG-10, ENG-12 (huella), ENG-18, DOM-08, DOC-01 | ninguno |
| 4 | Casos y medición | `tasks/prd-rust-opt-casos-medicion.md` | `limits.rs`, `compare.rs`, `generator.rs`, `sample.rs`, `typed.rs` | ENG-02, UTL-06, UTL-08, UTL-09, UTL-04/UTL-11 (parte), DOM-11, DOC-01 | DOM-01 (US-006) |
| 5 | Texto | `tasks/prd-rust-opt-texto.md` | `json.rs`, `markdown.rs`, `i18n.rs` | UTL-03, UTL-04 (json), UTL-05 (medir), UTL-07 (medir), UTL-10 (markdown), DOM-14 (opcional), DOC-01 | DOM-01 (US-005) |
| 6 | Persistencia Leet | `tasks/prd-rust-opt-persistencia-leet.md` | `problem.rs`, `problem_file.rs`, `session.rs`, `store.rs`, `history.rs` | DOM-02 (clean_exit), DOM-04, DOM-07, DOM-10, DOM-14 (opcional), DOM-16, TAU-12, DOC-01 | DOM-04 (US-004), DOM-01 (US-007) |
| 7 | Proyecto OnliCode y datos | `tasks/prd-rust-opt-proyecto-onlicode.md` | `project.rs`, `onli_state.rs`, `onli_run.rs`, `notes_store.rs`, `outbox.rs`, `files.rs`, `config.rs`, `data_dir.rs` | TAU-01, DOM-03, DOM-05, DOM-06, DOM-09, DOM-12, DOM-13, DOM-17, TST-10, DOC-01 | TAU-01 (US-001), DOM-17 (US-002) |
| 8 | IPC Leet y juez | `tasks/prd-rust-opt-ipc-leet-juez.md` | `src-tauri/src/commands/leet.rs`, `judge.rs` | TAU-04, TAU-07, TAU-08 (`add_jdk_folder`), TAU-09, TAU-10, TAU-15, ENG-16 (consumidor), TAU-05 (US-009) | TAU-05 (US-009) |
| 9 | Puente Tauri | `tasks/prd-rust-opt-puente-tauri.md` | `main.rs`, `state.rs`, `commands/onli.rs`, `notes.rs`, `shell.rs`, permisos, `build.rs` | TAU-03, TAU-08 (notes, shell, onli), TAU-11, TAU-14, TAU-16, TAU-17 | TAU-03 (US-001), TAU-11 (US-002: comparar con Java) |
| 10 | Calidad transversal | `tasks/prd-rust-opt-calidad-transversal.md` | `crates/core/tests/*`, `crates/core/build.rs`, `Cargo.toml`, `clippy.toml`, `lib.rs`, CI | CFG-03 (resto), CFG-06, CFG-07, CFG-08/09, TST-02 a TST-09, TST-12, UTL-12, UTL-14, TAU-05 | CFG-06 (US-013), TAU-05 (US-012) |

## 3. Decisiones que bloquean historias

Hay que decidir estas antes de empezar las historias marcadas. El resto se puede implementar sin ellas.

1. **TAU-01 — enlaces dentro del proyecto.** ¿Borrar un enlace borra el enlace o su destino? (proyecto, US-001)
2. **TAU-03 — permisos IPC.** ¿Permisos por comando y `open_project` limitado, o aceptar el riesgo con la CSP actual? (puente, US-001)
3. **DOM-01 — modelo de errores.** ¿Se aprueba el orden `problem_file` → `onli_run` → `engine`? (motor US-006, casos US-006, texto US-005, persistencia US-007)
4. **TAU-05 — `panic = "abort"`** (`app/Cargo.toml`, línea 47). Medir el `.exe` frente al límite de 15 MB. (calidad US-012, IPC US-009)
5. **DOM-04 — lectura lossy de sesiones.** ¿Respaldo del original o rechazo de la lectura? (persistencia US-004)
6. **DOM-17 — retención de copias `config.json.corrupt`.** ¿Marca de tiempo, numeración o límite? (proyecto US-002)
7. **CFG-06 — CI y toolchain.** ¿Runner Windows y versión fijada 1.100.1? (calidad US-013)
8. **TAU-11 — cursor de OnliCode.** Confirmar con la app Java si `cursorPosition` se conserva tras guardar. (puente US-002)

Confirmaciones que dependen de la app Java (`src/codebench/`): ENG-03 (mayúsculas del idioma en `Language.java`), DOM-11 (mensaje de índice fuera de rango) y ENG-18 (hash de la generación de casos en `CaseGenerator.java`).

## 4. Orden propuesto

Basado en el plan (sección 3), ajustado a las dependencias entre módulos:

1. **Decisiones** de la sección 3.
2. **Bajo riesgo, con prueba y sin decisión previa:** texto US-001 y US-003; casos US-001 y US-003; juez US-001, US-002 y US-005; procesos US-001 a US-004; motor US-001, US-002 y US-004; proyecto US-003 a US-006 y US-009; puente US-003 a US-005; calidad US-002 a US-005, US-010 y US-011.
3. **Cambios de firma coordinados:**
   - `Verdict` (motor US-003) → consumidor en IPC (US-006).
   - `Language` (motor US-005) → persistencia US-005 → juez.
   - `json::write_array` (texto US-006) → casos US-004.
   - `common.rs` (IPC US-005) → `commands/mod.rs` (puente).
4. **Medir antes de tocar:** motor US-008, texto US-002 y US-004, juez US-004, procesos US-002, IPC US-007, persistencia US-009, puente US-006.
5. **Documentación `# Errors` (DOC-01)** al cerrar cada módulo.

## 5. Correcciones al informe

Al verificar el código para redactar los PRD se encontraron estas diferencias con `docs/RUST_AUDIT_REPORT.md`. Los PRD usan la ruta correcta; el informe no se ha modificado en esta rama.

- **ENG-05 y ENG-06:** la ruta es `app/crates/core/src/process.rs`. `engine/process.rs` no existe.
- **TST-03:** la llamada `find_jdks(...).remove(0)` está en `app/crates/core/tests/generator.rs:209`, no en `generator.rs:203`.
- **TAU-07:** el tope existente (`MAX_DOWNLOAD`, 4 MiB) está en `app/crates/core/src/problem_file.rs:22`, no en `src-tauri`.
- **TAU-12:** `list_sessions` (`leet.rs`) llama a `store.list()` (`crates/core/src/store.rs:36`). El cuello está en el núcleo.
- **Estado de commits:** el informe dice «sin commits». El historial tiene dos commits de Rust (`cfb7649`, `5cb7d36`), y `[workspace.lints]` ya está en `app/Cargo.toml`.
- **`main.rs:164` (`expect`):** está dentro de `#[cfg(test)]`. No es un hallazgo de producción.

## 6. Qué está verificado y qué no

- **Verificados en el código** (ubicación y estado) al redactar los PRD: TAU-04, TAU-07, TAU-09, TAU-10, TAU-12, TAU-14, TAU-15, TAU-16, TAU-17, DOM-05, DOM-08, DOM-12, DOM-16, DOM-17, ENG-07, ENG-15, ENG-18, UTL-03, UTL-06, UTL-08, UTL-13, TST-02, UTL-14, TAU-05, CFG-06 (no hay `.github/workflows`), CFG-07 (no hay `rust-version`).
- **Sin verificar línea a línea:** el resto de P2 y P3. Cada historia exige confirmar el hallazgo antes de cambiar código.
- **Sin medir:** TAU-08, UTL-05, UTL-07, ENG-06, ENG-09 y TAU-12. Cada una tiene una historia de medición con `--release`.

## 7. Cómo revisar

1. Leer este índice y las decisiones de la sección 3.
2. Revisar un PRD por módulo. Cada historia tiene criterios verificables y, cuando aplica, una prueba roja→verde.
3. Responder a las decisiones (A o B, con el matiz que haga falta).
4. Cuando esté todo bien, indicar qué módulos implementar y en qué orden. Cada historia termina en su propio commit, con la línea `Co-Authored-By` de la sección 6 del plan.

Los PRD siguen el formato de `ralph-tui-prd` (historias `US-NNN`, criterios verificables, `Quality Gates` por PRD). Se pueden convertir a `prd.json` con ralph-tui cuando se apruebe la revisión.
