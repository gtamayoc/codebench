# Plan de implementación — Rust Best Practices

**Última actualización:** 29 de diciembre de 2026. Todo está cerrado, salvo el CI (CFG-06).
**Referencias:** [PRD](PRD_RUST_BEST_PRACTICES.md) (hallazgos, prioridades y criterios) · [Informe de auditoría](RUST_AUDIT_REPORT.md) (medidas, verificación y decisiones pendientes)

Este documento se actualiza al cerrar cada tarea. Un hallazgo pasa a «Hecho» solo con su verificación registrada. Los estados son **Hecho**, **Hecho en parte** y **Cerrado sin cambio** (con su motivo). El detalle de cada historia está en `tasks/prd-rust-opt-<módulo>.md`.

---

## 1. Fases

| Fase | Contenido | Estado | Notas |
| --- | --- | --- | --- |
| F0 | Dependencias declaradas (`tools\restore-lib.ps1`) y línea base | Hecho | 119 pruebas pasan tras restaurar `lib/` |
| F1 | Auditoría con `rust-best-practices`: cinco lotes de lectura y verificación manual de P0 y P1 | Hecho | 78 hallazgos; ningún P0 |
| F2 | PRD e informe de auditoría inicial | Hecho | `PRD_RUST_BEST_PRACTICES.md`, `RUST_AUDIT_REPORT.md` (sección 1) |
| F3 | Política de lints, `#[expect]` y P1 de comportamiento con pruebas | Hecho | 7 P1 implementados (DOM-02 solo en parte); 5 pruebas nuevas de regresión y 1 de control |
| F4 | Decisiones: TAU-01, TAU-03, DOM-01, DOM-17 y las de la sección 5 del informe | Hecho | `tasks/rust-optimizacion-indice.md`, sección 3 |
| F5 | P2 y P3 | Hecho | Un PRD y un commit por módulo. 10 hallazgos se cierran sin cambio |
| F6 | Revisión final con `rust-best-practices` y actualización de documentos | Hecho | Encontró DOM-17 y un registro de error que faltaba (corregido) |

---

## 2. Tareas

### 2.1 P1

| ID | Tarea | Estado | Verificación | Siguiente paso |
| --- | --- | --- | --- | --- |
| CFG-01 | Política de lints del workspace (`[workspace.lints]`, `clippy.toml`) | Hecho | `clippy -D warnings` pasa | — |
| TAU-02 | Arranque sin `expect`; aviso del sistema si no hay carpeta de datos | Hecho | Comprobado con el `.exe` en una carpeta sin escritura | — |
| TAU-01 | Validación de enlaces en `ensure_inside` | Hecho | Leer, abrir o ejecutar a través de un enlace que sale del proyecto es un error. Borrar un enlace borra solo el enlace | proyecto-onlicode US-001 |
| TAU-03 | `AppManifest` y permisos por comando | Hecho | Cada comando tiene su permiso en `capabilities/default.json`; uno sin permiso se rechaza. `open_project` sigue admitiendo cualquier carpeta | puente-tauri US-001 |
| DOM-01 | Modelo de errores unificado con `thiserror` | Hecho | Errores con `thiserror` por módulo y los mismos mensajes | motor US-006, casos-medicion US-006, texto US-005, persistencia-leet US-007 |
| DOM-02 | Lectura tolerante de `onli_state` y copia de `config.json` | Hecho | La parte de `store.rs` ya funcionaba: se añade su prueba | persistencia-leet US-001 |
| ENG-01 | Datos tipados sin «Error interno» | Hecho | Prueba roja→verde | Texto fijo «Complete signature» a i18n (deuda) |
| UTL-01 | Medianas no finitas fuera de los veredictos | Hecho | Prueba roja→verde | — |
| UTL-02 | Límites sin desbordamiento de `i128` | Hecho | Prueba roja→verde (+ control) | — |
| TST-01 | El test de Python falla si falta Python | Hecho | Comprobado quitando Python del `PATH`: las cuatro pruebas que lo usan fallan | — |

### 2.2 P2

| ID | Tarea | Estado | Notas |
| --- | --- | --- | --- |
| CFG-02 | `#[allow]` → `#[expect]` con motivo en tres sitios | Hecho | — |
| CFG-03 | `#![expect(dead_code)]` en `tests/common` | Hecho | `tests/common` está dividido (calidad-transversal US-001) |
| CFG-04 | `#![allow]` con motivo en las pruebas de integración | Hecho | 18 ficheros |
| CFG-05 | `#![expect(expect_used)]` en los build scripts | Hecho | — |
| CFG-06 | CI y `rust-toolchain` | Hecho en parte | Rust 1.100.1 está fijado. Falta el CI (calidad-transversal US-013) |
| SCR-01 | Soltar el `Mutex` antes de llamar a `cancel()` | Hecho | Inspección |
| TAU-04 | `keep_judge` descarta el juez de otra sesión | Hecho | El juez pendiente solo se toma si es de esa sesión, y no se pierde si falla el guardado (ipc-leet-juez US-001) |
| TAU-05 | `panic = "abort"` invalida la recuperación de pánicos | Hecho | Se quita `panic = "abort"`: el `.exe` pasa de 6,0 a 10,7 MB (límite, 15) (calidad-transversal US-012, ipc-leet-juez US-009) |
| TAU-07 | Lectura sin límite en `import_problem` | Hecho | Tope de 128 MB antes de leer (ipc-leet-juez US-002) |
| TAU-08 | E/S de disco dentro de un `Mutex` | Hecho | Medido: de 3,4 a 29 ms por guardado con el bloqueo tomado. Ahora se escribe fuera, en orden (ipc-leet-juez US-007, puente-tauri US-006) |
| TAU-09 | Errores de datos convertidos en valores vacíos | Hecho | Error con clave, y la interfaz lo enseña (ipc-leet-juez US-003) |
| TAU-10 | Dependencia circular entre `judge` y `leet` | Hecho | Lo compartido está en `commands/common.rs` (ipc-leet-juez US-005) |
| TAU-11 | El cursor de OnliCode se borra en cada guardado | Cerrado sin cambio | La app Java también guarda el cursor en 0 (puente-tauri US-002) |
| ENG-02 | `ParamKind` como `String` | Hecho | `enum ParamKind` (casos-medicion US-002) |
| ENG-03 | Idioma como `String` | Hecho | `enum Language` (motor US-005) |
| ENG-04 | Errores aplanados a `String` | Hecho | `EngineError` conserva el `io::Error` (motor US-006) |
| ENG-05 | Frontera de UTF-8 partido sin prueba | Hecho | Probado cada corte de un carácter (procesos-ffi US-001) |
| ENG-06 | Hilos de lectura que sobreviven a un nieto | Cerrado sin cambio | Medido: los hilos duran lo que el nieto y no se acumulan (procesos-ffi US-002) |
| ENG-12 | Fallbacks silenciosos | Hecho | Cada fallo se registra o se devuelve (motor US-002, juez US-002) |
| ENG-13 | Errores de limpieza descartados | Hecho | Los fallos de limpieza y de `keep_alive` van al registro (motor US-002, procesos-ffi US-003) |
| ENG-16 | `Verdict::name()` duplica el mapeo de serde | Hecho | Una prueba compara `name()` con lo que se guarda (motor US-003) |
| ENG-17 | `class_name` sin validar | Hecho | Se valida antes de escribir ningún archivo (motor US-004) |
| ENG-18 | `DefaultHasher` no es estable entre versiones | Hecho | FNV-1a de 64 bits; los casos generados son los mismos (juez US-003) |
| UTL-03 | `i18n::load` ignora errores de parseo | Hecho | `Texts::errors()`, y el arranque los registra (texto US-001) |
| UTL-04 | Errores públicos como `String` | Hecho | `json::Error`, `ValueError`, `InputError` y `generator::Error` (texto US-005, casos-medicion US-006) |
| UTL-05 | Markdown con búsqueda lineal de cierre (O(n²)) | Hecho | Era cuadrático y ahora es lineal: 100 KB de `[`, de 13 265 a 0,93 ms (texto US-002) |
| UTL-06 | `validate()` indexa `types[i]` sin comprobar | Hecho | Se comparan las longitudes antes de recorrer (casos-medicion US-001) |
| DOM-03 | `notes_store::create` sin validación interna | Hecho | `create` valida el nombre y la carpeta (proyecto-onlicode US-005) |
| DOM-04 | Sesiones leídas con `from_utf8_lossy` y reescritas | Hecho | El original se guarda en `<archivo>.corrupt` antes de sustituirlo (persistencia-leet US-004) |
| DOM-05 | `can_write` trata cualquier error como falta de permiso | Hecho | Solo la falta de permiso cambia la carpeta de datos (proyecto-onlicode US-003) |
| DOM-06 | Identidad de proyecto inconsistente | Hecho | Los recientes se comparan con `project_key` (proyecto-onlicode US-004) |
| DOM-07 | Idioma de proyecto como `String` | Hecho | `enum Language` (motor US-005) |
| DOM-08 | `submissions::add` sin bloqueo | Hecho | Un bloqueo alrededor de leer, cambiar y escribir (juez US-005) |
| DOM-17 | La copia `config.json.corrupt` sobrescribe la anterior | Hecho | Copias numeradas, sin sustituir ni repetir, hasta 20 (proyecto-onlicode US-002) |
| TST-02 | ACL de `icacls` sin guarda de restauración | Hecho | Guarda con `Drop` (calidad-transversal US-002) |
| TST-03 | Dependencias de entorno no declaradas | Hecho | Los mensajes dicen qué instalar, y el crate no compila fuera de Windows (calidad-transversal US-003) |
| TST-04 | Ruta de arranque de producción sin prueba | Hecho | Prueba de `for_current_exe` (calidad-transversal US-004) |
| TST-05 | El módulo común de pruebas compila en cada binario | Hecho | `temp`, `fixtures`, `java` y `wait` (calidad-transversal US-001) |
| TST-06 | Prueba «como en Java» sin ejecutar `javac` | Hecho | Los casos pasan por `javac`, y «sin JDK» tiene su prueba (calidad-transversal US-005) |
| TST-07 | Pruebas con tiempos fijos | Hecho | Esperas por condición, con plazo (calidad-transversal US-006) |
| TST-08 | Pruebas con varios comportamientos | Hecho | Una prueba por comportamiento (calidad-transversal US-007) |
| TST-10 | Carpetas temporales sin guarda | Hecho | `testing::Folder`, que se borra sola (proyecto-onlicode US-009) |
| TST-11 | FFI sin pruebas | Hecho | `wide.rs` y `browser::opened`, con pruebas (procesos-ffi US-006) |
| DOC-01 | `# Errors` en las APIs con contrato (incluye DOM-15) | Hecho | `clippy::missing_errors_doc` sin avisos en el núcleo (la última historia de cada módulo; proyecto-onlicode US-010) |

### 2.3 P3

| ID | Estado | Resultado |
| --- | --- | --- |
| TAU-12 | Hecho | Sin tipo resumen: el lector de JSON es más rápido. Listar 20 sesiones de 1 MB, de 273 a 72 ms (persistencia-leet US-009) |
| TAU-14 | Hecho | Salvo `process::exit(1)`, que se queda: en Tauri 2.13 un `Err` en `setup` cierra la app sin aviso. La ruta `../dist`, como UTL-14 (puente-tauri US-005) |
| TAU-15 | Hecho | `Problem` con clave (ipc-leet-juez US-004) |
| TAU-16 | Hecho | Las dos comprueban la carpeta. `activeFile: ""` no cambia: Java guarda lo mismo y al abrir se descarta (puente-tauri US-003) |
| TAU-17 | Hecho | `PanelPrefs` viaja tal cual: ya no hay copia (puente-tauri US-004) |
| ENG-07 | Hecho | Un límite fuera de 500–15 000 ms se cambia por el predeterminado y se registra (juez US-001) |
| ENG-09 | Cerrado sin cambio | Medido: 21 µs por caso (motor US-008) |
| ENG-10 | Cerrado sin cambio | Medido: quitar la copia no gana nada (juez US-004) |
| ENG-11 | Hecho | `Metrics` y `Suite` ya no son `Copy` (motor US-007) |
| ENG-14 | Hecho | Un bloque por llamada: pasan de 10 a 16 (procesos-ffi US-004) |
| ENG-15 | Hecho | Un índice inesperado es un error, no un pánico (motor US-001) |
| ENG-19 | Hecho | Con DOC-01 (motor US-010) |
| UTL-07 | Hecho | Era cuadrático: 10 000 claves, de 234,7 a 8,3 ms (texto US-004) |
| UTL-08 | Hecho | Una sola llamada (casos-medicion US-003) |
| UTL-09 | Hecho | `json::write_array` (casos-medicion US-004, texto US-006) |
| UTL-10 | Hecho | Se escribe directamente en la salida (texto US-003, motor US-009) |
| UTL-11 | Hecho | Con UTL-04 y DOC-01 (casos-medicion US-006, procesos-ffi US-007) |
| UTL-12 | Hecho | `language` es privado. `judge_cases` sigue público solo para las pruebas (calidad-transversal US-011) |
| UTL-13 | Hecho | El código de `ShellExecuteW` va en el error y en el registro (procesos-ffi US-005) |
| UTL-14 | Cerrado sin cambio | Cargo ejecuta el script en la carpeta del paquete: la ruta relativa funciona desde cualquier sitio (calidad-transversal US-010) |
| DOM-09 | Hecho | El bloqueo se queda, porque protege el orden de dos guardados. Lo ya escrito no se vuelve a escribir (proyecto-onlicode US-007) |
| DOM-10 | Cerrado sin cambio | El nombre de un parámetro no llega al código que se compila (persistencia-leet US-003) |
| DOM-11 | Cerrado sin cambio | Es lo que hace la app Java; ahora hay prueba y comentario (casos-medicion US-005) |
| DOM-12 | Hecho | Al llegar al tope no se listan más carpetas. El árbol tarda nueve veces menos (proyecto-onlicode US-006) |
| DOM-13 | Hecho | Documentada la E/S de las cuatro funciones (proyecto-onlicode US-008) |
| DOM-14 | Cerrado sin cambio | Sin impacto medible (texto US-007, persistencia-leet US-006) |
| DOM-16 | Hecho | Una sesión con el `id` de otra se omite y se registra (persistencia-leet US-002) |
| TST-09 | Hecho | Constantes con nombre (calidad-transversal US-008) |
| TST-12 | Hecho | Sin `println!`, y la limpieza que falla se dice (calidad-transversal US-008) |
| Fixtures sin lector | Hecho | Los dos tienen lector, y una prueba lo exige a los nuevos (calidad-transversal US-009) |
| CFG-07 | Hecho | `rust-version = "1.100"` (calidad-transversal US-014) |
| CFG-08 | Cerrado sin cambio | No se activan en bloque (calidad-transversal US-015) |
| CFG-09 | Cerrado sin cambio | No se impone (calidad-transversal US-015) |

---

## 3. Orden seguido

Texto, casos y medición, juez, procesos, motor, persistencia, proyecto OnliCode, IPC de Leet, puente Tauri y calidad transversal. Primero los módulos de los que dependen los demás; los que tocan la ventana, al final. Cada uno es un commit.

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
| 28/12/2026 | Texto, casos, juez, procesos, motor y persistencia | 177 pruebas |
| 29/12/2026 | Proyecto OnliCode, IPC de Leet, puente Tauri y calidad transversal | 220 pruebas |
| 29/12/2026 | `npm run build:exe` y `tools\e2e.ps1` | 10,7 MB; las 32 comprobaciones pasan |

---

## 5. Comandos de verificación

Desde `app/`, en este orden:

```powershell
cargo fmt --all -- --check
cargo clippy --workspace --all-targets --all-features --locked -- -D warnings
cargo clippy --workspace --all-targets --locked -- -D warnings      # configuración de AGENTS.md
cargo test --workspace --all-features --locked --no-fail-fast
cargo doc --workspace --no-deps --locked
npm run check
npm test
npm run build
```

Antes de entregar el `.exe`, además: `npm run build:exe` y `tools\e2e.ps1`, que usa un escritorio de Windows aparte y exige que CodeBench esté cerrado.

Prerrequisitos: `lib/` restaurado con `tools\restore-lib.ps1`; un JDK 17 o posterior (compila con `--release 11`, y el compilador de Kotlin lo exige); Python 3; `node_modules` con `npm ci`.

---

## 6. Commits

Rama `optimizacion/rust-por-modulo`: uno por módulo, sin `Co-Authored-By` desde el 29-12-2026. Los siete anteriores ya estaban subidos y se quedan como están.

---

## 7. Riesgos abiertos

- **No hay CI.** La política depende de que alguien pase las comprobaciones a mano.
- **Textos fijos en español** (`NO_DATA_DIR`, «Complete signature») fuera de i18n.
- **Un comando directo que falla deja sin respuesta a quien lo llamó.** La app sigue abierta y el fallo queda en el registro. Los trabajos en segundo plano sí responden.
- **La prueba con un enlace a un archivo está ignorada:** crear uno necesita un permiso de Windows que la cuenta de desarrollo no tiene. Con carpetas enlazadas sí está probado.
