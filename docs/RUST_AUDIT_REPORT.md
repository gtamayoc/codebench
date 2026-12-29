# Informe de auditoría Rust — CodeBench Desktop

**Fecha:** 28 de diciembre de 2026. **Segunda fase:** 29 de diciembre de 2026 (sección 7)
**Alcance:** `app/`: `codebench-core` (`app/crates/core`) y `codebench` (`app/src-tauri`), con sus pruebas, build scripts y configuración de Cargo.
**Estándar:** skill `rust-best-practices` (Apollo GraphQL), capítulos 1–9.
**Documentos relacionados:** [PRD](PRD_RUST_BEST_PRACTICES.md) · [Plan de implementación](RUST_IMPLEMENTATION_PLAN.md)

Este informe tiene tres partes: la auditoría inicial, que fija la línea base antes de cualquier cambio (sección 1); la implementación (sección 2); y la auditoría final, que vuelve a medir y a revisar con los criterios de la skill (sección 3). Las cifras de la sección 3 se midieron al cerrar la ejecución.

---

## Resumen

> **Al 29-12-2026 solo queda abierto el CI (CFG-06):** 76 hallazgos están implementados, 10 cerrados sin cambio y CFG-06 hecho en parte. Las secciones 1 a 6 cuentan la primera fase tal como se cerró el 28-12-2026; lo que allí figura como pendiente está resuelto en la sección 7.

- **Punto de partida sólido en lo básico.** `cargo fmt` y `cargo clippy` con lints por defecto estaban limpios. Los 10 bloques `unsafe` tenían `// SAFETY:`. Las 119 pruebas activas pasaban (tras restaurar `lib/`).
- **Faltaba el estándar aplicado por herramienta.** No había `[workspace.lints]`, ni `clippy.toml`, ni `rust-toolchain`, ni CI. La única regla de lint estaba en la plantilla de PR, y nada la imponía.
- **Hallazgos.** La auditoría encontró 78 hallazgos numerados en cinco lotes. Ninguno es P0. Se verificaron a mano nueve de los que pesan más, leyendo el código. Siete P1 están implementados: cuatro con prueba roja→verde (UTL-01, UTL-02, ENG-01, DOM-02), dos por inspección (TAU-02, TST-01) y la política de lints (CFG-01). Tres P1 requieren una decisión (TAU-01, TAU-03, DOM-01).
- **Auditoría final.** Encontró un problema nuevo en código que acababa de escribirse (DOM-17: la copia de seguridad de `config.json` se sobrescribe) y un fallo de mi propio cambio (la lectura tolerante descartaba el error sin registrarlo). Lo segundo se corrigió; lo primero queda como decisión pendiente.
- **Estado final.** `fmt`, `clippy` (ambas configuraciones), `test` (125 pasan, 0 fallan), `check`, `doc`, y `npm` (check, test, build) pasan. El `e2e` no se ha ejecutado: necesita un escritorio aparte sin ratón ni teclado.

---

## 1. Auditoría inicial (línea base)

### 1.1 Inventario medido

| Dato | Valor | Cómo se midió |
| --- | --- | --- |
| Líneas de Rust en `src/` (incluye pruebas en línea) | ≈10.400 | `cat … \| wc -l` sobre `crates/core/src` y `src-tauri/src` |
| Líneas de Rust en `tests/` | ≈3.700 | `cat … \| wc -l` sobre `crates/core/tests` |
| Comandos IPC de Tauri | 62 | `grep "#[tauri::command"` |
| Bloques `unsafe` | 10, en 5 ficheros (`alert`, `browser`, `clipboard`, `log`, `process`) | `grep "unsafe {"` |
| Usos de `dyn` en producción | 1 (`&dyn Display`, `problem_file.rs:266`) | `grep "dyn "` |
| Versiones clave (`Cargo.lock`) | tauri 2.13.1, tauri-build 2.8.1, rusqlite 0.44.0 (bundled), ureq 3.6.0, serde 1.0.230, serde_json 1.0.157, uuid 1.29.3, sha2 0.11.3 | `grep -A1 '^name = …'` |
| `windows-sys` en el árbol | 0.61.2 (directa), 0.45.0 y 0.101.0 (transitivas) | `Cargo.lock` |
| Toolchain | rustc/cargo/clippy/rustfmt 1.100.1, host `x86_64-pc-windows-msvc` | `rustc -vV` |
| Configuración previa de lints | ninguna: sin `[workspace.lints]`, `clippy.toml`, `rustfmt.toml`, `rust-toolchain`, `deny.toml` ni `.cargo/` | búsqueda en el repositorio |
| CI | sin workflows en `.github/` (solo plantillas, `dependabot.yml`) | `ls .github` |

### 1.2 Línea base de verificación (código sin cambios)

| Comprobación | Resultado |
| --- | --- |
| `cargo fmt --all -- --check` | pasa |
| `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings` (lints por defecto) | pasa |
| `cargo test --workspace --all-features --locked --no-fail-fast` | primera ejecución: 4 fallos de Kotlin porque faltaba `lib/`. Tras `tools\restore-lib.ps1`: 119 pasan, 1 ignorada (la que lee datos reales y exige `CODEBENCH_WORKSPACE`). |

### 1.3 Medición con lints adicionales

Con `clippy::pedantic`, `clippy::nursery` y lints extra (`unwrap_used`, `expect_used`, `panic`, `format_push_string`…), Clippy da **1.193 avisos únicos**. Los que más pesan:

| Lint | Avisos | Lectura |
| --- | --- | --- |
| `missing_docs` | 401 | No se impone en todo el workspace (ver PRD, CFG-09) |
| `unwrap_used` | 265 | Sobre todo en pruebas |
| `must_use_candidate` | 91 | `pedantic`; no adoptado |
| `cast_possible_truncation` | 49 | Numérico del juez y las medidas; no adoptado |
| `missing_errors_doc` | 47 | DOC-01 |
| `needless_pass_by_value` | 46 | `pedantic`; no adoptado |
| `use_self` | 34 | `pedantic`; no adoptado |
| `derive_partial_eq_without_eq` | 29 | Estilo |
| `missing_const_for_fn` | 25 | `nursery`; no adoptado |
| `cast_possible_wrap` / `cast_sign_loss` | 24 / 23 | `pedantic`; no adoptado |
| `expect_used` | 17 | Producción y pruebas |
| `format_push_string` | 15 | UTL-10 |
| `multiple_crate_versions` | 15 | Dependencias transitivas |
| `redundant_clone` | 1 | `tests/storage.rs`: **corregido** |
| `large_enum_variant` / `needless_collect` | 0 / 0 | Sin hallazgos |

Con la política adoptada (sección 2), los lints relevantes están en `warn` y el resultado es 0 avisos con `-D warnings`. No se adoptaron `pedantic` ni `nursery` en bloque: ver PRD, sección 8.

### 1.4 Hallazgos por lote

Cinco revisiones independientes de solo lectura, una por lote, leyeron cada fichero de su alcance. Después se verificó a mano lo que pesaba más.

| Lote | Alcance | Hallazgos |
| --- | --- | --- |
| ENG | `engine`, `process`, `tools`, `judge`, `judge_cases` | 19 (ENG-01 … ENG-19) |
| DOM | dominio y persistencia (`problem`, `session`, `store`, `config`, `onli_state`, `project`…) | 16 (DOM-01 … DOM-16) |
| UTL | utilidades (`json`, `markdown`, `i18n`, `compare`, `generator`, `limits`, `typed`, FFI, `build.rs`) | 14 (UTL-01 … UTL-14) |
| TAU | `src-tauri` | 17 (TAU-01 … TAU-17) |
| TST | pruebas y configuración | 12 (TST-01 … TST-12) |

Equivalencias al consolidar: TST-12 y TAU-06 → CFG-01 (política de lints); ENG-08 y TAU-13 → CFG-02 (`#[allow]`); DOM-15 → DOC-01 (`# Errors`, P3 en el lote). Los IDs de la tabla de 1.5 son los del PRD.

### 1.5 Verificación manual de los hallazgos de mayor peso

Se leyó el código de cada hallazgo antes de darlo por bueno. Dos cambiaron de prioridad al verificarse.

| ID | Prioridad final | Verificación | Resultado |
| --- | --- | --- | --- |
| TAU-02 | P1 | `main.rs`: `DataDir::for_current_exe().expect(…)` antes del hook y del log; `windows_subsystem = "windows"` en release y `panic = "abort"` | **Confirmado.** Un fallo cierra la app sin aviso. |
| UTL-02 | P1 | `limits.rs::number`: `total += …` sobre `i128` sin comprobar | **Confirmado.** Desborda y da la vuelta en release. Lo reproduce la prueba roja (`attempt to add with overflow` en debug). |
| UTL-01 | P1 | `compare.rs::verdicts`: `best` compara medianas `NaN` | **Confirmado.** La prueba roja muestra el veredicto desplazado de A a C por la fila sin medidas. |
| DOM-02 | P1 | `config.rs` usa valores por defecto y el siguiente guardado reemplaza el archivo; `onli_state.rs` aborta la carga por un campo mal escrito | **Confirmado.** Pruebas rojas para ambos casos. |
| ENG-01 | P1 | `engine/mod.rs`: los errores de `typed::validate` pasan por `internal()` | **Confirmado.** Prueba roja: el mensaje contiene «Error interno». |
| TST-01 | P1 | `tests/onli.rs`: `return` silencioso si falta Python | **Confirmado** por lectura. En este equipo Python está presente, así que no se reproduce. |
| TAU-01 | **P1** (el lote dijo P0) | `project.rs::ensure_inside`: `ancestors().skip(1)` nunca canoniza el último componente; `read_text` sigue enlaces | **Confirmado, rebajado.** Requiere un enlace ya dentro del proyecto. Sin camino de exfiltración en el análisis. El arreglo exige decidir cómo tratar `delete` de uniones. |
| TST-02 | P2 (el lote dijo P1) | `tests/storage.rs`: `icacls /deny` sin guarda; `/remove:d` al final | **Confirmado, rebajado.** Solo deja la ACL si hay un pánico entre ambos comandos. |
| SCR-01 | P2 | `leet.rs:462`, `onli.rs:350`: la guardia del `Mutex` vive en el cuerpo del `if let` | **Confirmado.** Sin interbloqueo, porque `cancel()` no toma `app.run`. |

---

## 2. Implementación

### 2.1 Cambios realizados

| ID | Cambio | Ficheros | Verificación |
| --- | --- | --- | --- |
| CFG-01 | Política de lints en `[workspace.lints]`; `[lints] workspace = true` en los dos paquetes; `clippy.toml` con `allow-{unwrap,expect,panic}-in-tests` | `app/Cargo.toml`, `app/clippy.toml`, `app/crates/core/Cargo.toml`, `app/src-tauri/Cargo.toml` | `clippy -D warnings` pasa |
| CFG-02 | `#[allow(clippy::too_many_arguments)]` → `#[expect(…, reason)]` en tres sitios | `crates/core/src/engine/mod.rs`, `crates/core/src/engine/submit.rs`, `src-tauri/src/commands/judge.rs` | `clippy` pasa; `expect` avisa si la excepción deja de hacer falta |
| CFG-03 | `#![allow(dead_code)]` → `#![expect(dead_code, reason)]` | `crates/core/tests/common/mod.rs` | Parcial: la división del módulo común queda en TST-05 |
| CFG-04 | `#![allow(unwrap_used, expect_used, panic, reason)]` en los 18 ficheros de prueba | `crates/core/tests/*.rs`, `tests/common/mod.rs` | `clippy` pasa. Motivo: `allow-*-in-tests` no cubre los helpers de los tests de integración |
| CFG-05 | `#![expect(clippy::expect_used, reason)]` en los build scripts | `crates/core/build.rs`, `src-tauri/build.rs` | `clippy` pasa |
| TAU-02 | Arranque sin `expect`: si no hay carpeta de datos, aviso del sistema y salida limpia | `src-tauri/src/main.rs` | Inspección. La prueba automática no es viable: el fallo ocurre antes de cualquier diálogo. Falta la prueba manual |
| UTL-02 | `checked_mul` para el signo y `checked_add` para cada término; desbordamiento → `None` | `crates/core/src/limits.rs` | Prueba roja→verde: `number_rejects_a_sum_that_does_not_fit_instead_of_wrapping`. Control: `number_reads_sums_and_products` |
| UTL-01 | `verdicts::best` solo considera filas compiladas con mediana finita | `crates/core/src/compare.rs` | Prueba roja→verde: `a_row_without_measurements_does_not_change_the_verdicts` |
| ENG-01 | Los datos tipados se validan antes de compilar y su error se muestra tal cual | `crates/core/src/engine/mod.rs` | Prueba roja→verde: `un_dato_tipado_mal_escrito_no_se_presenta_como_error_interno` |
| DOM-02 | `lastProjectPath` y los recientes se leen campo a campo: un dato malo se omite y se registra; `config.json` dañado se copia a `config.json.corrupt` antes de usar la predeterminada | `crates/core/src/onli_state.rs`, `crates/core/src/config.rs` | Roja→verde: `un_proyecto_reciente_mal_escrito_no_borra_los_demas` (onlicode). Roja→verde: `una_configuracion_danada_se_guarda_aparte_antes_de_usar_la_predeterminada` (storage). El registro de errores no tiene prueba propia |
| TST-01 | El test de Python falla si falta Python, en lugar de pasar en silencio | `crates/core/tests/onli.rs` | Inspección; la suite pasa con Python presente |
| SCR-01 | La guardia del `Mutex` se suelta antes de llamar a `cancel()` | `src-tauri/src/commands/leet.rs`, `src-tauri/src/commands/onli.rs` | Inspección; la suite pasa |

Limpieza asociada: `redundant_clone` en `tests/storage.rs`, y un `mut` que dejó de ser necesario en `engine/mod.rs` tras mover la validación fuera del cierre.

### 2.2 Cómo se comprobó que las pruebas detectan el fallo

Para cada corrección con prueba, primero se escribió la prueba y se ejecutó **sobre el código sin corregir**. Fallaba por la causa descrita; después se aplicó la corrección y pasó:

- **UTL-02, UTL-01, ENG-01, DOM-02 (onli):** rojas con el código anterior, verdes con el nuevo.
- **DOM-02 (config):** se quitó temporalmente el bloque de copia y la prueba falló con `panicked at crates\core\tests\common\mod.rs:55` (no existe `config.json.corrupt`). Después se restauró el fichero desde una copia exacta, que resultó idéntica, y la prueba pasó.
- **Control:** `number_reads_sums_and_products` pasó antes y después, para descartar que el cambio rompiera la lectura normal.

---

## 3. Auditoría final

### 3.1 Comprobaciones (código final)

| Comprobación | Resultado |
| --- | --- |
| `cargo fmt --all -- --check` | pasa |
| `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings` (política del workspace) | pasa, 0 avisos |
| `cargo clippy --workspace --all-targets --locked -- -D warnings` (la configuración de AGENTS.md) | pasa |
| `cargo clippy --workspace --lib --bins` con `unwrap_used`, `expect_used`, `panic`, `todo` en `warn` (código de producción) | 0 avisos |
| `cargo test --workspace --all-features --locked --no-fail-fast` | **125 pasan, 0 fallan, 1 ignorada** (eran 119 + 6 nuevas, de las que 5 son de regresión y 1 de control) |
| `cargo check --workspace --all-targets --all-features --locked` | pasa, 0 avisos |
| `cargo doc --workspace --no-deps --locked` | pasa, 0 avisos |
| `npm run check` (desde `app/`) | pasa: 410 ficheros, 0 errores, 0 avisos |
| `npm test` | pasa: 12 ficheros, 62 pruebas |
| `npm run build` | pasa |
| `tools\e2e.ps1` (`app/tools/e2e.ps1`) | **No ejecutado.** Requiere un escritorio aparte sin ratón ni teclado, según AGENTS.md |
| `app/tools/measure.ps1` | **No ejecutado.** Es una medición, no una comprobación de regresión |
| Comprobaciones Java de `tools/` | **No ejecutadas.** No se ha tocado el código Java |

Notas sobre la ejecución de npm: `node_modules` no existía; se instaló con `npm ci` desde el `package-lock.json` (0 vulnerabilidades reportadas).

Sobre las pruebas con Python: la de TST-01 se ejecuta con Python presente, así que el camino de «falta Python» no se reproduce en este equipo. Está verificada por inspección.

### 3.2 Revisión por capítulo de la skill

| Capítulo | Estado al cierre | Observaciones |
| --- | --- | --- |
| 1. Estilo e idiomas | Mejorado | Clon redundante eliminado. Quedan tipos de cadena (`ParamKind`, idioma como `String`: ENG-02, ENG-03) y `format_push_string` (UTL-10, P3) |
| 2. Clippy y lints | **Resuelto en lo esencial** | Política en `[workspace.lints]`, `clippy.toml`, 6 `#[expect]` con motivo, 18 `#![allow]` con motivo en las pruebas. Pendiente: CI y versión de toolchain fijada (CFG-06) |
| 3. Rendimiento | Sin cambios | No se midió ningún hallazgo de rendimiento. Quedan sin medir: TAU-08 (E/S bajo `Mutex`), UTL-05 (markdown), ENG-06 (hilos de lectura), ENG-09 |
| 4. Errores | Mejorado | Los cuatro errores silenciosos de P1 se corrigieron. `unwrap`/`expect`/`panic!` fuera de pruebas: 0 (medido con clippy). Pendiente: el modelo de errores mixto (DOM-01) |
| 5. Pruebas | Mejorado | 125 pruebas. Regresión para cada P1 de comportamiento. Pendiente: dependencias de entorno sin declarar (TST-03), tiempos fijos (TST-07), pruebas con varios comportamientos (TST-08) |
| 6. Genéricos y dispatch | Sin cambios | Un único `dyn` y es local y justificado. Sin hallazgos P1 |
| 7. Type state | Evaluado, no aplicado | El candidato (flujo `Workdir`/`Program`) no evita estados inválidos reales hoy. Ver PRD, sección 9 |
| 8. Comentarios y documentación | Mejorado | Se corrigió el comentario de `onli_state::apply`, que afirmaba una paridad con Java no verificada. Pendiente: `# Errors` (DOC-01) |
| 9. Punteros y concurrencia | Mejorado | Guardia de `Mutex` corregida (SCR-01). Los 10 `unsafe` tienen `SAFETY:`. Pendiente: decisión sobre `panic = "abort"` (TAU-05), que invalida el código de recuperación de pánicos |

### 3.3 Hallazgos nuevos de la auditoría final

1. **DOM-17 — la copia `config.json.corrupt` sobrescribe una copia anterior (P2, nuevo).** Lo introdujo DOM-02 en esta sesión. Una segunda corrupción reemplaza la copia de la primera. Elegir la política (fecha, numeración o límite) es una decisión, así que queda pendiente y no se cambió en esta ejecución.
2. **La lectura tolerante descartaba el error sin registrarlo (corregido).** Era un fallo de mi propio cambio de DOM-02. Se añadió el registro con `Log` en `onli_state::apply`, en las dos lecturas tolerantes. El registro no tiene prueba propia.
3. **La paridad con la app Java no está verificada para el caso dañado.** El comentario de `apply` ya no afirma paridad. Si la app Java se comporta de otra forma con un `onlicode-state.json` dañado, hay que decidirlo con su código de referencia.
4. **Textos fijos fuera de i18n.** `NO_DATA_DIR` en `main.rs` y «Complete signature / complete la firma» en `engine/mod.rs` están en español fijo. Ya estaban como deuda; quedan registrados en el PRD (sección 15).

### 3.4 Cumplimiento de criterios de aceptación (PRD, sección 13)

| Criterio | Estado |
| --- | --- |
| CA-1 `clippy -D warnings` con `--all-targets --all-features` | Cumple |
| CA-2 `fmt --check` | Cumple |
| CA-3 `test --workspace` sin fallos | Cumple: 125 pasan, 0 fallan, 1 ignorada |
| CA-4 `check` y `doc` sin avisos | Cumple |
| CA-5 Cada P1 con prueba roja→verde | **Cumple parcialmente.** Verificado por ejecución: UTL-01, UTL-02, ENG-01, DOM-02. Por inspección: TST-01 (no reproducible aquí) y TAU-02 (el fallo ocurre antes de cualquier prueba posible) |
| CA-6 Sin `#[allow]` sin motivo | Cumple |
| CA-7 Sin `unwrap`/`expect`/`panic!` de producción sin excepción | Cumple: 0 avisos de clippy en lib y bins |

---

## 4. Recuento final de hallazgos

| Prioridad | Total | Implementados | Pendientes |
| --- | --- | --- | --- |
| P0 | 0 | 0 | 0 |
| P1 | 10 | 7 (DOM-02 solo en parte) | 3 (TAU-01, TAU-03, DOM-01) |
| P2 | 44 | 4 completos + 1 parcial (CFG-03) | 39 |
| P3 | 33 | 0 | 33 |

---

## 5. Decisiones pendientes

Estas decisiones cambian superficies de seguridad, de API o de entrega. No se han tomado sin la persona responsable.

1. **TAU-01 — enlaces dentro del proyecto.** Canonizar el último componente bloquea leer fuera del proyecto, pero `delete` debe seguir funcionando para borrar un enlace. Hay que decidir si el borrado de un enlace se trata como borrar el enlace o su destino.
2. **TAU-03 — permisos IPC.** Sin `AppManifest`, todos los comandos están disponibles para cualquier ventana. Definir permisos por comando y limitar `open_project` a carpetas elegidas por la persona, o aceptar el riesgo con la CSP actual.
3. **DOM-01 — modelo de errores.** Unificar en enums con `thiserror` es el cambio más grande de la lista. Debe planificarse por módulos (orden sugerido en el PRD) con los textos de los goldens como criterio.
4. **TAU-05 — `panic = "abort"`.** Quitarlo permite la recuperación de pánicos, pero hay que medir el tamaño del `.exe` frente al límite de 15 MB del PRD de migración (`tasks/prd-rust-migration.md`).
5. **DOM-04 — lectura lossy de sesiones.** Conservar un respaldo del original antes de reescribir, o rechazar la lectura como hace `project::read_text`.
6. **DOM-17 — retención de copias corruptas.** Fecha, numeración o límite.
7. **CFG-06 — CI y toolchain.** Runner (Windows, por WebView2 y Job Objects) y versión fijada de Rust.
8. **TAU-11 — cursor de OnliCode.** Cada guardado pone `cursor_position = 0`, y la fixture de la app Java trae `1234`. Hay que confirmar con la app Java si ese valor se restaura; si sí, es una regresión de compatibilidad.

---

## 6. Limitaciones de esta auditoría

- **Los P2 y P3 de los lotes no se han verificado línea a línea.** Son afirmaciones de lectura de código. Antes de implementar uno, hay que confirmarlo en el código.
- **Ningún hallazgo de rendimiento está medido.** TAU-08, UTL-05, ENG-06 y ENG-09 necesitan una medición antes de cambiar nada.
- **No se ha medido cobertura de código.** No se ha usado `cargo llvm-cov`.
- **El `e2e` no se ha ejecutado.** La aceptación sobre el `.exe` queda pendiente, en un escritorio aparte, antes de entregarlo.
- **El caso dañado de OnliCode no se ha comparado con la app Java.** Ver 3.3, punto 3.
- **Sin commits.** Los cambios están en el árbol de trabajo, para revisión. Los ficheros modificados aparecen con avisos de CRLF/LF de git porque `.gitattributes` normaliza a LF; eso no cambia el contenido.

---

## 7. Segunda fase (28 y 29 de diciembre de 2026)

Los hallazgos se repartieron en diez módulos, cada uno con su PRD y su commit (`tasks/rust-optimizacion-indice.md`).

### 7.1 Resultado

| Prioridad | Total | Implementados | Cerrados sin cambio |
| --- | --- | --- | --- |
| P1 | 10 | 10 | 0 |
| P2 | 44 | 41, y CFG-06 en parte | 2 (TAU-11, ENG-06) |
| P3 | 33 | 25 | 8 (ENG-09, ENG-10, UTL-14, DOM-10, DOM-11, DOM-14, CFG-08, CFG-09) |

Pruebas de Rust: 220 pasan, 0 fallan y 2 están ignoradas (eran 125 y 1).

### 7.2 Mediciones

Perfil `release`, contra el commit `422ffc9`, salvo que se diga otra cosa.

| Qué | Antes | Ahora | Hallazgo |
| --- | --- | --- | --- |
| Markdown: 100 KB de `[` | 13 265 ms | 0,93 ms | UTL-05 |
| Markdown: una nota normal de 100 KB | 3,38 ms | 2,18 ms | UTL-05, UTL-10 |
| JSON: objeto de 10 000 claves | 234,7 ms | 8,3 ms | UTL-07 |
| JSON: leer una sesión de 1 MB | 11,7 ms | 1,5 ms | TAU-12 |
| JSON: escribirla | 4,8 ms | 1,6 ms | TAU-12 |
| Listar 20 sesiones de 1 MB | 273 ms | 72 ms | TAU-12 |
| Listar 100 sesiones de 56 KB | 75 ms | 30 ms | TAU-12 |
| Árbol de un proyecto de 30 000 entradas | 1 390 ms | 155 ms | DOM-12 |
| Árbol de 3 300 entradas | 133 ms | 25 ms | DOM-12 |
| Guardar una sesión pequeña y su estado | 11,7 ms | 7,0 ms | DOM-09 |
| Arrancar y cerrar un proceso (`cmd /c exit`) | 97,7 ms | 31,2 ms | ENG-14 |
| Compilar y ejecutar 10 casos de Java | 3 645 ms | 2 620 ms | ENG-14 |
| Tamaño de `CodeBench.exe` | 6,0 MB | 10,7 MB | TAU-05 |

El tamaño se midió con el mismo código, con y sin `panic = "abort"`. El arranque de un proceso depende de cuántos hilos haya en el equipo: había unos 5 900.

Medido y sin cambio:

- **ENG-09:** los dos clones de 64 KiB cuestan 21 µs por caso, frente a unos 230 ms del proceso Java.
- **ENG-10:** un caso de 100 000 nodos tarda 12,3–12,4 ms con la copia y 12,5–13,4 ms sin ella.
- **ENG-06:** diez ejecuciones con un nieto vivo dejan 20 hilos, que desaparecen cuando mueren los nietos.

### 7.3 Que no cambia el resultado

Se comparó la salida con la del código anterior, en el mismo proceso:

- 30 585 000 textos JSON al azar (7 051 943 válidos): mismo valor o mismo mensaje.
- 3,8 millones de textos Markdown al azar: mismo HTML.
- 817 489 entradas de casos juez: las mismas.
- 1 785 674 firmas y 6 146 380 entradas tipadas al azar: mismo valor o mismo mensaje.

### 7.4 Comprobado en el `.exe`

- **Permisos (TAU-03):** en un `.exe` compilado sin el permiso de `task_box`, la ventana recibe `Command task_box not allowed by ACL` y los demás comandos responden.
- **Fallos (TAU-05):** con dos fallos puestos a propósito, la app sigue abierta y los registra. Un trabajo en segundo plano devuelve «Error interno»; un comando directo deja sin respuesta a quien lo llamó.
- **Sin carpeta de datos (TAU-02):** en una carpeta sin escritura y sin carpeta de respaldo, aparece el aviso y no se crea nada.
- **Aceptación (`tools\e2e.ps1`):** las 32 comprobaciones pasan: Leet en Java y Kotlin, juez, envíos, reapertura, OnliCode y aviso sin WebView2.

### 7.5 Límites

- No hay CI: las comprobaciones se pasan a mano (CFG-06).
- No se ha medido la cobertura de código.
- No se ha probado un fallo en el hilo de la ventana (`window_layout` y el arranque).
- La prueba con un enlace a un archivo está ignorada: crearlo necesita un permiso de Windows que la cuenta de desarrollo no tiene. Con carpetas enlazadas sí está probado.
- Los datos de rendimiento son de un solo equipo.
