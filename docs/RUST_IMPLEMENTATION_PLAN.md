# Plan de implementación — Rust Best Practices

**Última actualización:** 28 de diciembre de 2026
**Referencias:** [PRD](PRD_RUST_BEST_PRACTICES.md) (hallazgos, prioridades y criterios) · [Informe de auditoría](RUST_AUDIT_REPORT.md) (medidas, verificación y decisiones pendientes)

Este documento se actualiza al cerrar cada tarea. Un hallazgo pasa a «Hecho» solo con su verificación registrada. Los estados son: **Hecho**, **Parcial**, **Pendiente**, **Pendiente de decisión** (requiere a la persona responsable) y **Pendiente, medir** (requiere una medición antes de cambiar nada).

---

## 1. Fases

| Fase | Contenido | Estado | Notas |
| --- | --- | --- | --- |
| F0 | Dependencias declaradas (`tools\restore-lib.ps1`) y línea base | Hecho | 119 pruebas pasan tras restaurar `lib/` |
| F1 | Auditoría con `rust-best-practices`: cinco lotes de lectura y verificación manual de P0 y P1 | Hecho | 78 hallazgos; ningún P0 |
| F2 | PRD e informe de auditoría inicial | Hecho | `PRD_RUST_BEST_PRACTICES.md`, `RUST_AUDIT_REPORT.md` (sección 1) |
| F3 | Política de lints, `#[expect]` y P1 de comportamiento con pruebas | Hecho | 7 P1 implementados (DOM-02 solo en parte); 5 pruebas nuevas de regresión y 1 de control |
| F4 | Decisiones: TAU-01, TAU-03, DOM-01, DOM-17 y las de la sección 5 del informe | **Pendiente de decisión** | Bloquea los P1 pendientes |
| F5 | P2 y P3 | **Pendiente** | 39 P2 y 33 P3 pendientes |
| F6 | Revisión final con `rust-best-practices` y actualización de documentos | Hecho | Encontró DOM-17 y un registro de error que faltaba (corregido) |

---

## 2. Tareas

### 2.1 P1

| ID | Tarea | Estado | Verificación | Siguiente paso |
| --- | --- | --- | --- | --- |
| CFG-01 | Política de lints del workspace (`[workspace.lints]`, `clippy.toml`) | Hecho | `clippy -D warnings` pasa | — |
| TAU-02 | Arranque sin `expect`; aviso del sistema si no hay carpeta de datos | Hecho | Inspección | Prueba manual con el `.exe` en una carpeta sin escritura |
| TAU-01 | Validación de enlaces en `ensure_inside` | **Pendiente de decisión** | — | Decidir cómo tratar `delete` de uniones (informe, sección 5, punto 1) |
| TAU-03 | `AppManifest` y permisos por comando | **Pendiente de decisión** | — | Definir el modelo de amenazas (informe, sección 5, punto 2) |
| DOM-01 | Modelo de errores unificado con `thiserror` | **Pendiente de decisión** | Goldens de textos | Planificar por módulos: `problem_file` primero |
| DOM-02 | Lectura tolerante de `onli_state` y copia de `config.json` | Parcial | 2 pruebas roja→verde; registro de errores añadido | Pendiente: `store.rs` (`clean_exit`), y DOM-17 |
| ENG-01 | Datos tipados sin «Error interno» | Hecho | Prueba roja→verde | Texto fijo «Complete signature» a i18n (deuda) |
| UTL-01 | Medianas no finitas fuera de los veredictos | Hecho | Prueba roja→verde | — |
| UTL-02 | Límites sin desbordamiento de `i128` | Hecho | Prueba roja→verde (+ control) | — |
| TST-01 | El test de Python falla si falta Python | Hecho | Inspección | Ejecutar en un equipo sin Python |

### 2.2 P2

| ID | Tarea | Estado | Notas |
| --- | --- | --- | --- |
| CFG-02 | `#[allow]` → `#[expect]` con motivo en tres sitios | Hecho | — |
| CFG-03 | `#![expect(dead_code)]` en `tests/common` | Parcial | Falta dividir el módulo común (TST-05) |
| CFG-04 | `#![allow]` con motivo en las pruebas de integración | Hecho | 18 ficheros |
| CFG-05 | `#![expect(expect_used)]` en los build scripts | Hecho | — |
| CFG-06 | CI y `rust-toolchain` | **Pendiente de decisión** | Runner Windows; versión 1.100.1 |
| SCR-01 | Soltar el `Mutex` antes de llamar a `cancel()` | Hecho | Inspección |
| TAU-04 | `keep_judge` descarta el juez de otra sesión | Pendiente | Confianza media; extraer la decisión a una función pura y probarla |
| TAU-05 | `panic = "abort"` invalida la recuperación de pánicos | **Pendiente de decisión** | Medir el `.exe` frente a 15 MB |
| TAU-07 | Lectura sin límite en `import_problem` | Pendiente | Prueba con un archivo mayor que el tope |
| TAU-08 | E/S de disco dentro de un `Mutex` | Pendiente, medir | — |
| TAU-09 | Errores de datos convertidos en valores vacíos | Pendiente | Devolver `Problem` con clave |
| TAU-10 | Dependencia circular entre `judge` y `leet` | Pendiente | Mover los helpers a `commands/common.rs` |
| TAU-11 | El cursor de OnliCode se borra en cada guardado | Pendiente, verificar | Comparar con la app Java (fixture `1234`) |
| ENG-02 | `ParamKind` como `String` | Pendiente | `enum` con `serde(rename)`; el formato no cambia |
| ENG-03 | Idioma como `String` | Pendiente | Junto con DOM-07 |
| ENG-04 | Errores aplanados a `String` | Pendiente | Depende de DOM-01 |
| ENG-05 | Frontera de UTF-8 partido sin prueba | Pendiente | Prueba de `complete_length` por longitud |
| ENG-06 | Hilos de lectura que sobreviven a un nieto | Pendiente, medir | — |
| ENG-12 | Fallbacks silenciosos | Pendiente | — |
| ENG-13 | Errores de limpieza descartados | Pendiente | Registrar con `Log` |
| ENG-16 | `Verdict::name()` duplica el mapeo de serde | Pendiente | Una sola fuente |
| ENG-17 | `class_name` sin validar | Pendiente | No alcanzable desde la UI hoy; validar igual que `method` |
| ENG-18 | `DefaultHasher` no es estable entre versiones | Pendiente | Hash fijo |
| UTL-03 | `i18n::load` ignora errores de parseo | Pendiente | Prueba que parsea los `extra.*.json` |
| UTL-04 | Errores públicos como `String` | Pendiente | Depende de DOM-01 |
| UTL-05 | Markdown con búsqueda lineal de cierre (O(n²)) | Pendiente, medir | 100 KB de `[` y de `*` |
| UTL-06 | `validate()` indexa `types[i]` sin comprobar | Pendiente | Devolver error, no pánico |
| DOM-03 | `notes_store::create` sin validación interna | Pendiente | Validar y borrar si la escritura falla |
| DOM-04 | Sesiones leídas con `from_utf8_lossy` y reescritas | **Pendiente de decisión** | Informe, sección 5, punto 5 |
| DOM-05 | `can_write` trata cualquier error como falta de permiso | Pendiente | Solo `PermissionDenied` |
| DOM-06 | Identidad de proyecto inconsistente | Pendiente | Deduplicar con `project_key` |
| DOM-07 | Idioma de proyecto como `String` | Pendiente | Junto con ENG-03 |
| DOM-08 | `submissions::add` sin bloqueo | Pendiente | Prueba con N hilos |
| DOM-17 | La copia `config.json.corrupt` sobrescribe la anterior | **Pendiente de decisión** | Nuevo en la revisión final; informe, sección 5, punto 6 |
| TST-02 | ACL de `icacls` sin guarda de restauración | Pendiente | Guarda con `Drop` |
| TST-03 | Dependencias de entorno no declaradas | Pendiente | `require_jdk()` con mensaje; `cfg(windows)` en el crate |
| TST-04 | Ruta de arranque de producción sin prueba | Pendiente | Comparar con `current_exe` |
| TST-05 | El módulo común de pruebas compila en cada binario | Pendiente | Dividir en `temp`, `java`, `fixtures` |
| TST-06 | Prueba «como en Java» sin ejecutar `javac` | Pendiente | Usar `java_env(&jdk())` |
| TST-07 | Pruebas con tiempos fijos | Pendiente | Esperar por condición con plazo |
| TST-08 | Pruebas con varios comportamientos | Pendiente | Separar por comportamiento |
| TST-10 | Carpetas temporales sin guarda | Pendiente | Usar `Temp` |
| TST-11 | FFI sin pruebas | Pendiente | Aislar la parte pura (`is_web_url`, validaciones) |
| DOC-01 | `# Errors` en las APIs con contrato (incluye DOM-15) | Pendiente | Criterio: `cargo doc` sin avisos |

### 2.3 P3

| IDs | Tarea | Estado |
| --- | --- | --- |
| ENG-07, ENG-10, ENG-11, ENG-14, ENG-15, ENG-19 | Validar `time_limit_ms`; evitar clones por nodo; `Copy` en `Metrics` y `Suite`; `SAFETY:` por bloque; indexación sin `get()`; `# Errors` | Pendiente |
| ENG-09 | Clon doble de `stdout` por caso | Pendiente, medir |
| UTL-07, UTL-08, UTL-09 | `json::Object` lineal; `limits::detect` duplicado; slice clonado para serializar | Pendiente, medir (UTL-07) |
| UTL-10 | `push_str(&format!(…))` → `write!` | Pendiente (mecánico) |
| UTL-11, UTL-12, UTL-13, UTL-14 | Errores de `json`/`browser`/`generator`; reducir visibilidad de `lib.rs`; registrar el código de `ShellExecuteW`; ruta de `build.rs` | Pendiente |
| TAU-12 | `list()` deserializa sesiones completas | Pendiente, medir |
| TAU-14, TAU-15, TAU-16, TAU-17 | `windows[0]`; errores `String` en `parse_signature`; `Some("")` en nuevas entradas; copia campo a campo entre `Prefs` y `PanelPrefs` | Pendiente |
| DOM-09, DOM-10, DOM-11, DOM-12, DOM-13, DOM-14, DOM-16 | Mutex global de `write_atomic` con comentario obsoleto; palabras reservadas como parámetros; `observed` fuera de rango; `while let` de carpetas; funciones con nombre de cálculo que hacen E/S; doble codificador JSON; `id` sin comprobar | Pendiente |
| TST-09, TST-12 (misc) | Números mágicos; `println!` de depuración; `let _ =` en limpieza | Pendiente |
| CFG-07, CFG-08, CFG-09 | `rust-version` (MSRV); `pedantic`/`nursery` por lint; `missing_docs` no impuesto | Pendiente (decisiones de estilo) |
| — | Fixtures sin lector en Rust (`problem.codebench.json`, `note-editing.json`) | Pendiente |

---

## 3. Orden propuesto

1. **Decisiones** (bloquean P1 y varios P2): TAU-01, TAU-03, DOM-01, TAU-05, DOM-04, DOM-17, CFG-06 y TAU-11. TAU-11 necesita ejecutar la referencia Java.
2. **Bajo riesgo, con prueba:** UTL-06, DOM-03, ENG-16, ENG-17, ENG-18, UTL-03, TST-02, TST-04, TST-06, TAU-07, DOM-05, DOM-06, TAU-04, UTL-10 (mecánico).
3. **Refactor con decisión previa:** DOM-01 → ENG-04, UTL-04, ENG-02, ENG-03 y DOM-07, TAU-09, TAU-15. TST-05 → TST-08.
4. **Medir antes de tocar:** TAU-08, UTL-05, ENG-06, ENG-09, UTL-07, TAU-12.

---

## 4. Registro de progreso

| Fecha | Hito | Resultado |
| --- | --- | --- |
| 28/12/2026 | F0: restaurar `lib/` | `tools\restore-lib.ps1` correcto; 119 pruebas pasan |
| 28/12/2026 | F1: auditoría | 78 hallazgos en cinco lotes; ningún P0 |
| 28/12/2026 | F3: política de lints | `clippy -D warnings` pasa en ambas configuraciones |
| 28/12/2026 | F3: P1 con pruebas | Roja→verde en UTL-01, UTL-02, ENG-01 y DOM-02 (una prueba de config y otra de recientes) |
| 28/12/2026 | F3: TAU-02, TST-01, SCR-01 | Verificados por inspección |
| 28/12/2026 | F6: revisión final | DOM-17 nuevo; registro de errores añadido en `onli_state`; `fmt` corregido |
| 28/12/2026 | Verificación final | `fmt`, clippy (×2), `test` 125/0/1, `check`, `doc`, `npm check`, `npm test`, `npm build` pasan |
| — | `tools\e2e.ps1` | **Pendiente:** escritorio aparte sin ratón ni teclado |
| — | `npm run build:exe` | **Pendiente:** antes de entregar el `.exe` |

---

## 5. Comandos de verificación

Desde `app/`, en este orden:

```powershell
cargo fmt --all -- --check
cargo clippy --workspace --all-targets --all-features --locked -- -D warnings
cargo clippy --workspace --all-targets --locked -- -D warnings      # configuración de AGENTS.md
cargo test --workspace --all-features --locked --no-fail-fast
cargo check --workspace --all-targets --all-features --locked
cargo doc --workspace --no-deps --locked
npm run check
npm test
npm run build
```

Antes de entregar el `.exe`, además: `npm run build:exe` y `tools\e2e.ps1`, en un escritorio aparte sin ratón ni teclado.

Prerrequisitos: `lib/` restaurado con `tools\restore-lib.ps1`; JDK 11 para `javac --release 11`; `node_modules` con `npm ci`.

---

## 6. Commits

No se ha hecho ningún commit ni push. Cuando se haga:

- Separar por hito: (1) política de lints y `#[expect]`; (2) correcciones P1 con pruebas, una por commit si es posible; (3) documentación.
- Cada mensaje de commit termina con `Co-Authored-By: Claude Haiku 5.5 <noreply@anthropic.com>`.
- Los gates de AGENTS.md para commit ya pasan en el árbol actual.
- No se debe entregar el `.exe` hasta ejecutar `npm run build:exe` y `tools\e2e.ps1`.

---

## 7. Riesgos abiertos

- **Sin CI**, la política depende de que alguien ejecute la puerta a mano (CFG-06).
- **P2 y P3 sin verificar línea a línea.** Ver el informe, sección 6.
- **Paridad con Java** en el caso dañado de OnliCode: sin verificar (informe, sección 3.3).
- **Textos fijos en español** (`NO_DATA_DIR`, «Complete signature») fuera de i18n.
- **`e2e` sin ejecutar:** la aceptación del `.exe` es la última comprobación pendiente.
