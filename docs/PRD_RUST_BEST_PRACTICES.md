# PRD: Rust Best Practices en CodeBench Desktop

**Estado:** borrador de trabajo ejecutado en la sesión del 28 de diciembre de 2026; no está aprobado formalmente. Las decisiones marcadas «pendiente de decisión» en la sección 17 requieren la confirmación de la persona responsable. La implementación y su estado figuran en [`RUST_IMPLEMENTATION_PLAN.md`](RUST_IMPLEMENTATION_PLAN.md); la auditoría y sus cifras, en [`RUST_AUDIT_REPORT.md`](RUST_AUDIT_REPORT.md).

**Ámbito:** todo el código Rust de `app/`: el workspace con los paquetes `crates/core` (`codebench-core`, biblioteca) y `src-tauri` (`codebench`, binario Tauri 2), más sus pruebas, build scripts y configuración de Cargo, Clippy y CI.

**Skills usadas:** `ralph-tui-prd` para planificación y especificación (QUÉ, POR QUÉ y orden). `rust-best-practices` (Apollo GraphQL) para el estándar técnico (CÓMO). Esta separación se mantiene: el PRD no sustituye ni relaja ningún criterio técnico de la skill.

---

## 1. Resumen ejecutivo

CodeBench Desktop es una reescritura en Rust y Tauri 2 de una aplicación Java Swing. El núcleo funciona, las 119 pruebas activas pasaban antes del cambio, y Clippy con sus lints por defecto estaba limpio. Pero el código no tenía **ninguna política de lints versionada**, ni workflow de CI, ni convenciones aplicadas por herramienta: el estándar vivía en una línea de comandos de `AGENTS.md`.

La auditoría leyó todo el Rust del workspace (≈10.400 líneas en `src/`, con sus pruebas en línea, y ≈3.700 en `tests/`) en cinco lotes, contra los nueve capítulos de la skill. Encontró **0 hallazgos P0 confirmados**, **10 P1** (7 implementados en esta sesión, uno de ellos solo en parte, y 3 pendientes de una decisión de producto o de seguridad), y **77 P2 y P3** (5 con algún avance, todos P2, y 72 pendientes). Los P1 implementados son errores reales. Cuatro tienen prueba de regresión que falla antes de la corrección y pasa después (UTL-01, UTL-02, ENG-01 y DOM-02); los otros dos (TAU-02 y TST-01) se verifican por inspección:

- Un desbordamiento silencioso de `i128` en el parser de límites de los casos de prueba.
- Un veredicto de rendimiento que podía elegir una versión sin medidas (`NaN`).
- Un arranque que cerraba la app en silencio si no había carpeta de datos.
- Una carga de estado que descartaba todos los proyectos recientes por un único campo mal escrito.
- Una configuración dañada que se sobrescribía sin copia de seguridad.
- Errores de entrada del usuario que se presentaban como «Error interno».
- Un test que pasaba sin ejecutarse cuando faltaba Python.

Con la política de lints, `cargo clippy --workspace --all-targets --all-features -- -D warnings` es ahora la puerta de calidad real, y lo que antes era una recomendación en la documentación se verifica en cada compilación.

---

## 2. Contexto y descripción de la aplicación

CodeBench es una herramienta de escritorio para practicar y ejecutar código Java y Kotlin (y Python en OnliCode). Tiene dos modos:

- **Leet:** resolver problemas tipo LeetCode con casos propios, casos juez ocultos, generador, comparador de versiones y envíos.
- **OnliCode:** explorar un proyecto, editar archivos y ejecutarlos, con notas Markdown.

Los datos viven junto al ejecutable (`workspace/`, `logs/`), con el mismo formato que la app Java, que sigue siendo **la referencia de comportamiento** (`tools/GoldenDump.java` regenera los fixtures y los textos de `app/i18n/`).

### 2.1 Stack

| Componente | Versión | Nota |
| --- | --- | --- |
| Rust | 1.100.1 estable, MSVC | edición 2024, resolver 3 |
| tauri / tauri-build | 2.13.1 / 2.8.1 | WebView2 en Windows |
| rusqlite | 0.44.0 (bundled) | historial de ejecuciones |
| ureq | 3.6.0 (feature `native-tls-no-default`) | descarga de problemas |
| serde / serde_json | 1.0.230 / 1.0.157 | formatos compatibles con Java |
| windows-sys | 0.61.2 | Job Objects, portapapeles, diálogos |
| uuid, sha2 | 1.29.3, 0.11.3 | identificadores y huellas |

### 2.2 Puntos de entrada

- `app/src-tauri/src/main.rs`: `main()` crea `DataDir`, `App`, la ventana de WebView2 y registra los 62 comandos IPC (`#[tauri::command]`).
- `app/crates/core/src/lib.rs`: 30 módulos públicos (ver UTL-12).
- `app/crates/core/build.rs` y `app/src-tauri/build.rs`: compilan con `javac --release 11` los ayudantes Java embebidos y crean `../dist`.

---

## 3. Arquitectura actual

```
src-tauri (codebench)            IPC: commands/{shell,onli,leet,judge,notes}.rs
   │  App (state.rs): Mutex por estado compartido
   ▼
crates/core (codebench-core)
   ├─ engine/   compilación, ejecución, envíos y arneses Java/Kotlin
   ├─ process   procesos con Job Object (Win32), salida acotada, cancelación
   ├─ judge*    casos juez: generación, huella, almacén
   ├─ problem*, session, store, submissions, history (SQLite)
   ├─ onli_*, project, notes_store, outbox   OnliCode y proyectos
   ├─ json, markdown, i18n, typed, limits, compare, generator, sample
   └─ files (escritura atómica), data_dir, config, log, alert, browser, clipboard
```

**Capas.** `crates/core` no depende de Tauri: es la lógica testeable. `src-tauri` es el puente y la presentación. Esta separación es correcta y se conserva.

**Errores.** Hay cuatro modelos sin unificar: `Result<_, String>` (parser, límites, compilación), `Problem { key, arg }` con claves i18n (en el borde IPC), `FetchError` y `io::Error` convertido a texto. Ver DOM-01.

**Concurrencia.** Los comandos pesados van a `spawn_blocking` o son `async`. El estado compartido está en `Mutex` detrás del helper `lock()`, que recupera el estado envenenado a propósito. Ver TAU-05 sobre `panic = "abort"`.

**Unsafe.** 10 bloques, todos en FFI Win32 (`alert`, `browser`, `clipboard`, `log`, `process`), todos con comentario `// SAFETY:`. `src-tauri` no tiene `unsafe`.

---

## 4. Problemas identificados

El catálogo completo está en la sección 17 (anexo). Resumen por prioridad:

| Prioridad | Total | Implementados | Pendientes |
| --- | --- | --- | --- |
| P0 | 0 | 0 | 0 |
| P1 | 10 | 7 (DOM-02 parcial) | 3 |
| P2 | 44 | 4 completos y 1 parcial (CFG-03) | 39 |
| P3 | 33 | 0 | 33 |

**Clasificación revisada.** Tres hallazgos de los lotes de auditoría se reclasificaron tras verificarlos en el código:

- **TAU-01** (enlaces dentro del proyecto) se reportó como P0. Se rebaja a **P1**: el enlace tiene que existir ya dentro de la carpeta del proyecto, y en el análisis no se encontró un camino de envío ni de escritura a través de él. Sigue siendo un fallo de la validación de rutas: `ensure_inside` no canoniza el último componente.
- **TST-02** (ACL de `icacls` sin restauración) se rebaja a **P2**: la restauración solo falla si hay un pánico entre `icacls /deny` y `icacls /remove:d`, y no hay ninguna llamada que pueda pánicar ahí salvo un fallo imprevisto de `DataDir::resolve`.
- **ENG-06** (hilos de lectura de un nieto que retiene el pipe) se queda en **P2** sin medir: no hay ninguna medición de coste.

---

## 5. Objetivos

### 5.1 Generales

1. Establecer un estándar de calidad Rust verificable para todo `app/`.
2. Corregir los defectos reales encontrados en la auditoría con pruebas de regresión.
3. Dejar documentación que permita mantener el estándar en futuras modificaciones.

### 5.2 Específicos

- **O1.** Una política de lints única en `app/Cargo.toml` (`[workspace.lints]`) heredada por todos los paquetes, y `app/clippy.toml` para el comportamiento en pruebas.
- **O2.** Cero excepciones de lint sin motivo: `#[allow]` sustituido por `#[expect(..., reason = "...")]`.
- **O3.** Cero `unwrap`/`expect`/`panic!` en código de producción (lib y bins), salvo excepciones con `#[expect]` y motivo. Cumplido: clippy no reporta ninguno.
- **O4.** Corregir los P1 verificados (sección 17) con una prueba que falle antes del cambio.
- **O5.** Mantener la funcionalidad original: el mismo comportamiento visible y los mismos formatos en disco que la app Java.
- **O6.** Dejar explícitas las decisiones que requieren una persona (seguridad IPC, modelo de errores), en lugar de tomarlas en silencio.

---

## 6. Alcance de la intervención

**Dentro.**

- `app/Cargo.toml`, `app/clippy.toml`, `Cargo.toml` de cada paquete, build scripts.
- Código de producción de `crates/core/src` y `src-tauri/src` para los hallazgos de la sección 17.
- Pruebas de `crates/core/tests` y los `#[cfg(test)]` existentes.
- Documentación: este PRD, el informe de auditoría y el plan. Pendiente: `app/README.md` (comandos y política de lints).

**Fuera.**

- Cambios de interfaz (`app/ui`), salvo que un hallazgo lo exija. Ninguno lo exige.
- Cambios de formato en disco, textos i18n o comportamiento visible.
- Refactorizaciones grandes sin decisión previa (modelo de errores, `ParamKind`, `AppManifest`): quedan como tareas con criterio de aceptación pero sin ejecutar.
- La prueba de aceptación `app/tools/e2e.ps1` (requiere un escritorio aparte sin ratón ni teclado) y la medición `app/tools/measure.ps1`: ninguna se ejecuta desde esta sesión.
- Dependencias nuevas. No se añade ninguna.

---

## 7. Requisitos funcionales y técnicos

### 7.1 Funcionales (sin cambio de comportamiento salvo lo indicado)

- **FR-1.** Un fallo de arranque sin carpeta de datos muestra un aviso del sistema (antes cerraba la app sin rastro).
- **FR-2.** Un cálculo de límites que no cabe en `i128` se rechaza (antes daba la vuelta).
- **FR-3.** Un veredicto de rendimiento ignora las filas sin medidas.
- **FR-4.** Un proyecto reciente con un campo mal escrito no hace perder los demás.
- **FR-5.** Una configuración no válida se guarda como `config.json.corrupt` antes de usar la predeterminada.
- **FR-6.** Un dato tipado mal escrito se muestra con su explicación, no como «Error interno».
- **FR-7.** Las pruebas de Python fallan si falta Python, en lugar de pasar en silencio.

### 7.2 Técnicos

- **TR-1.** La política de lints vive en `app/Cargo.toml` (`[workspace.lints]`). `clippy.toml` solo configura comportamiento (`allow-*-in-tests`), no niveles de lint: Clippy no permite activar lints desde `clippy.toml`.
- **TR-2.** Cada paquete declara `[lints] workspace = true`. Sin esa línea, la política no se aplica a ese paquete.
- **TR-3.** Las excepciones se escriben con `#[expect(lint, reason = "...")]`. Solo los tests de integración usan `#![allow(...)]` de crate, porque `expect` produciría «expectativa no cumplida» en los archivos que no usan `unwrap`.
- **TR-4.** `cargo fmt --all -- --check`, `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings`, `cargo test --workspace --all-features --locked`, `cargo check --workspace --all-targets --all-features --locked` y `cargo doc --workspace --no-deps --locked` pasan sin avisos.
- **TR-5.** Ningún cambio requiere reescribir un componente completo.

---

## 8. Estándares obligatorios de Rust

Obligatorios para este proyecto, con justificación. Se distinguen de las recomendaciones opcionales de la skill, que **no** se convierten en requisitos sin justificación.

| Estándar | Fuente | Obligatorio porque |
| --- | --- | --- |
| Sin `unwrap`/`expect`/`panic!` en producción salvo invariante justificada | ch. 4.2, 4.1 | Un pánico en release con `panic = "abort"` cierra la app sin aviso. |
| `#[expect(..., reason)]` en vez de `#[allow]` | ch. 2.4 | Un `expect` avisa cuando la excepción deja de hacer falta. |
| Lints `redundant_clone`, `needless_collect`, `large_enum_variant`, `clone_on_copy` en `warn` | ch. 2.3 | Son los que la skill nombra como clave y el código ya cumple. |
| Errores de librería tipados; `anyhow` solo en binarios | ch. 4.3–4.4 | Ver DOM-01: pendiente de decisión, no se aplica aún. |
| `//` con prefijo `SAFETY:` en cada `unsafe` | ch. 8.2 | Ya se cumple en los 10 bloques. |
| Nombres de test como frase (`accion_debe_resultado_cuando_condicion`) | ch. 5.1 | Ya se usa; los casos con varios comportamientos son TST-08. |

**Recomendaciones de la skill que NO se vuelven obligatorias** (con razón):

- **`clippy::pedantic` y `clippy::nursery` completos:** 1.193 avisos únicos con el código actual; en su mayoría `must_use_candidate`, `cast_*` numéricos (necesarios en el juez) y `missing_docs`. Adoptarlos en bloque no aporta un criterio verificable. Se pueden activar lint a lint en el futuro.
- **`#![deny(missing_docs)]`:** 401 avisos. `codebench-core` es una biblioteca interna (`publish = false`) que solo consume la propia app; documentar cada `pub` no compensa. Se documentan las APIs con contrato (DOC-01).
- **Type State:** no hay un caso donde reduzca estados inválidos reales hoy. Ver sección 9.
- **`Box<dyn Trait>`:** no hay ningún trait objet en el código de producción salvo un `&dyn Display` local. Nada que cambiar.

---

## 9. Patrones que se evalúan y no se introducen

- **Type State.** Candidato evaluado: el flujo de `Workdir`/`Program` (creado → compilado → ejecutado). Se descarta: el estado vive en un solo `run_all` y la complejidad añadida no evita ningún estado inválido observado. Se documenta aquí para no reabrirlo sin datos nuevos.
- **Tipos newtype para rutas validadas** (`ProjectPath`, `DataFile`): atractivo para `ensure_inside`, pero el riesgo de TAU-01 necesita una decisión de modelo de amenazas primero. Pendiente.

---

## 10. Estrategia de refactorización

1. **Primero la política, luego el código.** La política de lints se activa antes que las correcciones: así cada corrección se verifica con la misma puerta que va a proteger la base.
2. **Pruebas primero para los P1.** Cada corrección P1 se escribe como prueba, se ejecuta sobre el código sin corregir para confirmar que falla por la causa descrita, y después se corrige. (Hecho para los P1 de comportamiento: cinco pruebas nuevas, ver plan.)
3. **Cambios mínimos y locales.** Ninguna corrección cambia una firma pública salvo que el hallazgo lo exija.
4. **Decisiones fuera de esta ejecución.** TAU-01, TAU-03 y DOM-01 cambian superficies de seguridad o de API. Se documentan con opciones y no se implementan sin decisión.
5. **Una corrección, una razón.** Ningún commit mezcla limpieza de estilo con corrección de comportamiento. (Sin commits en esta sesión: el cambio queda en el árbol de trabajo para revisión.)

---

## 11. Plan de implementación por fases

| Fase | Contenido | Estado |
| --- | --- | --- |
| F0 | Recuperar dependencias declaradas (`lib/` con `tools/restore-lib.ps1`) y línea base de verificación | Hecho |
| F1 | Auditoría con `rust-best-practices` (5 lotes en paralelo, verificación manual de P0/P1) | Hecho |
| F2 | PRD y plan (este documento y el plan) | Hecho |
| F3 | Política de lints, `#[expect]`, correcciones P1 con prueba, P2 mecánicos de bajo riesgo | Hecho (ver plan) |
| F4 | Decisiones pendientes: TAU-01, TAU-03, DOM-01 | Pendiente de decisión |
| F5 | Resto de P2 y P3 | Pendiente, planificado |
| F6 | Auditoría final con `rust-best-practices` y actualización de documentos | Hecho en el informe |

---

## 12. Priorización de tareas

1. **Bloqueantes de calidad:** política de lints y `#[expect]` (CFG-01 a CFG-05). Hechos.
2. **P1 de comportamiento verificados:** UTL-01, UTL-02, ENG-01, TAU-02, DOM-02, TST-01. Hechos.
3. **P1 que requieren decisión:** TAU-01, TAU-03, DOM-01. Pendientes.
4. **P2 de consistencia y seguridad de datos:** TAU-04, DOM-04, DOM-08, TST-02, TST-03, TST-04. Pendientes.
5. **P2 de mantenibilidad:** ENG-02/03/04, UTL-04, TAU-10, TST-05 a TST-08. Pendientes.
6. **P3:** rendimiento no medido, estilo y documentación.

---

## 13. Criterios de aceptación

Cada criterio es verificable con un comando o con una prueba nombrada.

- **CA-1.** `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings` sale con código 0 (hoy: sí).
- **CA-2.** `cargo fmt --all -- --check` sale con código 0 (hoy: sí).
- **CA-3.** `cargo test --workspace --all-features --locked` no tiene fallos. Hoy: 125 pasan, 0 fallan, 1 ignorado (la prueba que lee datos reales, que exige `CODEBENCH_WORKSPACE`).
- **CA-4.** `cargo check --workspace --all-targets --all-features --locked` y `cargo doc --workspace --no-deps --locked` sin avisos (hoy: sí).
- **CA-5.** Cada P1 implementado tiene una prueba que falla sobre el código anterior y pasa sobre el nuevo (verificado por ejecución sobre el código anterior para UTL-01, UTL-02, ENG-01 y DOM-02; TST-01 y TAU-02 se verifican por inspección: en este equipo Python está presente, así que el camino de TST-01 no se puede reproducir, y el fallo de TAU-02 ocurre antes de cualquier prueba posible).
- **CA-6.** Ningún `#[allow]` sin `reason` en `app/` (hoy: solo los `#![allow]` de crate de los tests, con motivo).
- **CA-7.** Ningún `unwrap`, `expect` ni `panic!` en código de producción sin excepción justificada (hoy: 0 en lib y bins, medido con clippy (`unwrap_used`, `expect_used`, `panic` y `todo` en `warn`); las 13 coincidencias textuales están en módulos `#[cfg(test)]` o en pruebas, y los build scripts usan `#![expect]`).

---

## 14. Estrategia de pruebas

- **Pruebas de regresión por P1:** nombre como frase; una aserción de comportamiento; datos mínimos en el propio test.
- **Pruebas de integración** siguen en `crates/core/tests`, con el helper `Temp` (que limpia en `Drop`).
- **Dependencias de entorno:** JDK (`javac`), `lib/*.jar` (`tools/restore-lib.ps1`), Python para OnliCode. Un test que las necesita debe fallar con mensaje si faltan, no pasar en silencio (TST-01, TST-03).
- **Lo que no se prueba en CI:** la aceptación sobre el `.exe` (`tools/e2e.ps1`). Requiere un escritorio aparte; se ejecuta a mano antes de entregar.
- **Pruebas que no se añaden:** para FFI de Win32 se propone aislar la parte pura (TST-11), no simular Win32.

---

## 15. Riesgos y posibles incompatibilidades

| Riesgo | Mitigación |
| --- | --- |
| Clippy cambia la semántica de `redundant_clone` entre versiones (es nursery). | Versión fijada por `rust-toolchain` pendiente (CFG-06). Hoy la medición se hizo con 1.100.1. |
| `[lints] workspace = true` requiere Cargo ≥ 1.74. | Edición 2024 ya exige Rust ≥ 1.85; sin riesgo real. |
| `#![allow]` de crate en tests puede ocultar un `unwrap` nuevo en un test. | Está acotado a tests de integración; un `unwrap` en producción sigue fallando. |
| `panic = "abort"` (Cargo.toml raíz) invalida el código que recupera pánicos (TAU-05). | Decisión pendiente: quitar `abort` mide el tamaño del `.exe` (límite de 15 MB en el PRD de migración). |
| Cambiar `Settings::load` y `OnliCodeState::load` altera qué ve la persona al arrancar con datos dañados. | Antes eran valores por defecto perdiendo datos; ahora se conservan. Se documenta; el criterio es no perder datos. |
| El aviso de `main.rs` está en español fijo, fuera de i18n. | Los textos i18n se generan desde la app Java (`GoldenDump.java`); no se añade clave allí sin decidirlo. Deuda registrada. |
| Pruebas dependientes de Windows (`icacls`, `cmd`, `mklink`). | Ver TST-03: el crate ya es Windows-only en la práctica; hay que declararlo. |

---

## 16. Métricas de calidad

| Métrica | Antes | Después |
| --- | --- | --- |
| Avisos de `clippy` con lints por defecto | 0 | 0 |
| Avisos de `clippy` con la política del workspace | no existía | 0 con `-D warnings` |
| `#[allow]` y `#![allow]` sin motivo | 4 (3 `#[allow]` y 1 `#![allow(dead_code)]`) | 0 |
| `#[expect]` y `#![expect]` con motivo | 0 | 6 |
| `#![allow]` de crate en tests, con motivo | 0 | 18 |
| `unwrap`/`expect`/`panic!` en código de producción (lib y bins) | no medido con esta herramienta; el `expect` de arranque de `main.rs` (TAU-02) estaba fuera de pruebas | 0 (clippy) |
| Pruebas que pasan | 119 | 125 |
| Pruebas ignoradas | 1 | 1 |
| Pruebas nuevas de regresión (P1) | 0 | 5 (más 1 de control) |
| Avisos de `cargo doc` | no medido | 0 |
| Avisos de `cargo check` | no medido | 0 |
| Clippy con la política del workspace (`-D warnings`) | no existía | 0 |
| Clippy con la configuración de AGENTS.md (`--all-targets -- -D warnings`) | pasa (lints por defecto) | pasa |
| npm: check / test / build | no ejecutado | 0 errores; 62 pruebas pasan; build correcto |

---

## 17. Catálogo de hallazgos

Cada hallazgo tiene: **ID**, **módulo**, **descripción**, **evidencia**, **impacto**, **prioridad**, **solución propuesta**, **criterio de aceptación** y **validación**. El estado indica lo que se hizo en esta sesión.

**Nivel de verificación.** Los P1, SCR-01 y los hallazgos que se citan como verificados se comprobaron leyendo el código y, cuando fue posible, ejecutando una prueba. El resto de P2 y P3 procede de los lotes de auditoría: se leyeron, pero cada afirmación no se ha comprobado en el código. Antes de implementar uno de ellos hay que confirmarlo.

**Equivalencias con la numeración de los lotes:** TST-12 y TAU-06 → CFG-01; ENG-08 y TAU-13 → CFG-02; DOM-15 → DOC-01 (en el lote era P3; aquí queda dentro de DOC-01).

### 17.1 P1

#### CFG-01 — Política de lints ausente en el workspace
- **Módulo:** `app/Cargo.toml`, `app/clippy.toml`, `*/Cargo.toml`, `.github/`.
- **Descripción:** no hay `[workspace.lints]`, ni `clippy.toml`, ni `rust-toolchain`, ni workflow de CI. La plantilla de PR (`.github/PULL_REQUEST_TEMPLATE.md`) pide `cargo clippy --workspace --all-targets -- -D warnings`, y nada lo impone.
- **Evidencia:** búsqueda de `[lints]`, `clippy.toml`, `rustfmt.toml` y `.github/workflows` sin resultados.
- **Impacto:** el estándar depende de la disciplina de cada persona; el IDE y `cargo clippy` sin flags aplican niveles distintos.
- **Prioridad:** P1.
- **Solución:** `[workspace.lints.rust]` y `[workspace.lints.clippy]` en `app/Cargo.toml`; `[lints] workspace = true` en cada paquete; `app/clippy.toml` con `allow-unwrap-in-tests`, `allow-expect-in-tests` y `allow-panic-in-tests`.
- **Criterio:** CA-1 y CA-6.
- **Validación:** puerta de clippy con `-D warnings`.
- **Estado:** **implementado.**

#### TAU-02 — Arranque con `expect` antes de cualquier aviso
- **Módulo:** `app/src-tauri/src/main.rs`.
- **Descripción:** `DataDir::for_current_exe().expect(...)` se ejecuta antes de instalar el hook de pánico y antes de tener log.
- **Evidencia:** la app compila con `windows_subsystem = "windows"` en release y `panic = "abort"` en el perfil raíz: un pánico termina el proceso sin consola ni aviso.
- **Impacto:** en una carpeta de solo lectura sin `LOCALAPPDATA`, la app desaparece sin explicación.
- **Prioridad:** P1.
- **Solución:** `let Ok(data) = … else { alert::error(…); return; }` con un texto fijo, igual que el aviso de WebView2 que ya existe en el mismo archivo.
- **Criterio:** la app no termina sin aviso cuando no hay carpeta de datos.
- **Validación:** inspección del código y compilación. Una prueba automática no es viable: el fallo ocurre antes de cualquier diálogo que se pueda interceptar. Prueba manual pendiente con el `.exe` en una carpeta sin permisos.
- **Estado:** **implementado.**

#### TAU-01 — Validación de rutas sin comprobar el último componente
- **Módulo:** `crates/core/src/project.rs` (`ensure_inside`, `read_text`), usado por `commands/onli.rs` y `commands/notes.rs`.
- **Descripción:** `ensure_inside` comprueba el ancestro existente con `skip(1)`, así que nunca canoniza el último componente. Un archivo que sea un enlace simbólico dentro del proyecto puede apuntar fuera y `read_text` lo leerá.
- **Evidencia:** `path.ancestors().skip(1).find(|p| p.exists())`; `read_text` usa `fs::metadata` y `fs::read`, que siguen el enlace.
- **Impacto:** `read_text` sigue el enlace (usa `fs::metadata` y `fs::read`), así que el contenido de fuera del proyecto llega al editor. Requiere que el enlace ya exista dentro del proyecto (un repositorio descargado, por ejemplo). En el análisis no se encontró un camino de escritura a través del enlace; no está verificado.
- **Prioridad:** P1 (reclasificado desde P0).
- **Solución propuesta:** canonizar el destino de lectura y escritura y comprobar que cae dentro de la raíz real. **Decisión pendiente:** `delete` necesita aceptar uniones que apuntan fuera (para borrar el enlace, no su destino); la solución debe distinguir borrar el enlace de leer a través de él.
- **Criterio:** `open_file` de un enlace a un archivo externo devuelve error; borrar un enlace dentro del proyecto sigue funcionando.
- **Validación:** prueba con `std::os::windows::fs::symlink_file`, que exige privilegio de creación de enlaces. Hay que verificar si el equipo de CI lo tiene.
- **Estado:** **pendiente de decisión.**

#### TAU-03 — Comandos IPC sin AppManifest
- **Módulo:** `app/src-tauri/build.rs`, `capabilities/default.json`.
- **Descripción:** `tauri_build::build()` sin `AppManifest`: todos los comandos registrados quedan permitidos a cualquier ventana. `open_project` acepta cualquier carpeta existente.
- **Evidencia:** `build.rs` llama a `tauri_build::build()` sin atributos; `open` solo comprueba `is_dir()`.
- **Impacto:** código que corra en el WebView puede fijar la raíz en `C:\` y borrar dentro con `delete_entry`. Hoy el daño se limita con la CSP (`default-src 'self'`, que no permite scripts inline) y con el escape del renderizador Markdown (`escape_into`). El lote no encontró un sumidero.
- **Prioridad:** P1 (superficie de seguridad, decisión de modelo de amenazas).
- **Solución propuesta:** `AppManifest::commands` con permisos por comando en `capabilities`, y limitar `open_project` a carpetas elegidas con el diálogo o a la lista reciente. **Decisión pendiente** del modelo de amenazas.
- **Criterio:** un comando no listado devuelve error desde el WebView.
- **Validación:** con la app en marcha, invocar un comando sin permiso desde la consola del WebView (manual).
- **Estado:** **pendiente de decisión.**

#### DOM-01 — Cuatro modelos de error sin unificar
- **Módulo:** `crates/core` (`problem.rs`, `problem_file.rs`, `onli_run.rs`, `store.rs`, `engine/`, `json.rs`, `typed.rs`), `src-tauri`.
- **Descripción:** `Result<_, String>` con textos bilingües o técnicos, `Problem { key, arg }` con claves i18n, `FetchError`, y `io::Error` convertido a `to_string()`. `thiserror` no está en `crates/core/Cargo.toml`.
- **Evidencia:** `return Err("Parameters / parámetros".into())`; `.map_err(|e| format!("judge: {e}"))?`; `if error == UNSUPPORTED`.
- **Impacto:** la UI recibe texto sin clave traducible; la clasificación depende de comparar cadenas; el tipo de error se pierde en el borde IPC.
- **Prioridad:** P1 (arquitectura). Es el hallazgo más grande y no se ejecuta en esta sesión.
- **Solución propuesta:** un enum por módulo con `thiserror`, un método `key()` para la UI y `Display` idéntico al actual (los goldens de texto lo comprueban). Orden sugerido: `problem_file` → `onli_run` → `engine`.
- **Criterio:** cada variante tiene prueba; los textos de los goldens no cambian; ningún `Err(String)` nuevo en API pública.
- **Validación:** `cargo test --workspace` y los fixtures de textos.
- **Estado:** **pendiente de decisión y de planificación** (cambio de API interna grande).

#### DOM-02 — Configuración y estado dañados se pierden al guardar
- **Módulo:** `crates/core/src/config.rs` (`Settings::load`), `onli_state.rs` (`apply`), `store.rs` (`clean_exit`).
- **Descripción:** si `config.json` no se lee, se usan valores por defecto y el siguiente guardado reemplaza el archivo sin copia. En `onli_state`, un campo con tipo incorrecto (`lastProjectPath: 5`, `name: 5` en un reciente) abortaba la carga entera.
- **Evidencia:** `parsed.unwrap_or_else(|error| { log.error(…); Self::default() })`; `text(entry, "name")?` dentro del bucle de recientes.
- **Impacto:** se pierde lo que la persona escribió a mano en `config.json`, y todos los recientes si uno solo estaba mal.
- **Prioridad:** P1.
- **Solución:** (a) copiar el archivo dañado a `config.json.corrupt` antes de usar la predeterminada; (b) leer cada campo de `onli_state` con tolerancia y registrar el campo descartado (`unwrap_or_else` con `Log`).
- **Criterio:** tras cargar un `config.json` inválido existe `config.json.corrupt` con el mismo contenido; un reciente malformado no impide cargar los demás.
- **Validación:** `un_proyecto_reciente_mal_escrito_no_borra_los_demas` (onlicode) falló sobre el código anterior. `una_configuracion_danada_se_guarda_aparte_antes_de_usar_la_predeterminada` (storage) falló sin la copia de seguridad: se quitó temporalmente el bloque, se ejecutó y se restauró; `config.rs` quedó idéntico y la prueba pasa.
- **Estado:** **implementado en parte.** Las lecturas tolerantes registran el campo descartado (el registro no tiene prueba propia, y la paridad con Java en este caso no está verificada). Queda pendiente, sin verificar, el lado de `store.rs`: `clean_exit` vale `true` por defecto (`store.rs:79`); si ningún cierre no limpio lo pone a `false`, la app no puede distinguir un cierre incorrecto.

#### ENG-01 — Dato tipado mal escrito presentado como «Error interno»
- **Módulo:** `crates/core/src/engine/mod.rs` (`run_all`).
- **Descripción:** los errores de `typed::validate` y `typed::arguments` atravesaban el closure `attempt`, que los envolvía con `self.internal(error)`, es decir, «Error interno: …».
- **Evidencia:** `attempt().unwrap_or_else(|error| failed(format!("{}\n", self.internal(error))))`.
- **Impacto:** un caso con `int` escrito como texto se muestra como un fallo de la aplicación.
- **Prioridad:** P1.
- **Solución:** validar los datos tipados antes de compilar, fuera de `attempt`, y devolver su mensaje con `failed()`. `internal` queda para errores de E/S.
- **Criterio:** la salida de compilación de un caso mal escrito no contiene «Error interno» y el informe tiene `compiled == false`.
- **Validación:** `un_dato_tipado_mal_escrito_no_se_presenta_como_error_interno` (engine). Falló sobre el código anterior.
- **Estado:** **implementado.** El texto «Complete signature / complete la firma» sigue fijo fuera de i18n (deuda registrada).

#### UTL-01 — Veredicto de rendimiento que compara NaN
- **Módulo:** `crates/core/src/compare.rs` (`verdicts`).
- **Descripción:** una fila compilada sin medidas (cancelada antes de la primera repetición) tiene medianas `NaN`. `verdicts` la compara: con `NaN >= x` falso, la fila sin medidas gana o el orden se corrompe.
- **Evidencia:** `Some(b) if value(row) >= value(&rows[b]) => Some(b)` sobre filas con `NaN`.
- **Impacto:** con [A=5 ms, B=NaN, C=10 ms], el veredicto «Más rápida» pasaba de A a C por culpa de B (salida de la prueba sobre el código anterior).
- **Prioridad:** P1 (ventana estrecha: requiere cancelar antes de la primera repetición).
- **Solución:** excluir de `best` las filas con mediana no finita.
- **Criterio:** `a_row_without_measurements_does_not_change_the_verdicts` pasa.
- **Validación:** la prueba falló sobre el código anterior.
- **Estado:** **implementado.**

#### UTL-02 — Desbordamiento silencioso de `i128` en el parser de límites
- **Módulo:** `crates/core/src/limits.rs` (`number`).
- **Descripción:** `product()` usaba `checked_mul`, pero la suma y la resta de términos usaban `+=` y `-`, sin comprobación.
- **Evidencia:** `total += …` sobre `i128`.
- **Impacto:** `99…9 (38 cifras) + 99…9 (38 cifras)` supera `i128::MAX`. En debug panica; en release (`overflow-checks` apagado, `panic = "abort"`) da la vuelta y el límite queda mal sin aviso.
- **Prioridad:** P1.
- **Solución:** `checked_mul` para el signo y `checked_add` para cada término, devolviendo `None`.
- **Criterio:** `number` de la suma desbordada devuelve `None`; `2*3+4` sigue dando 10.
- **Validación:** `number_rejects_a_sum_that_does_not_fit_instead_of_wrapping` (falló sobre el código anterior) y `number_reads_sums_and_products` (control, pasaba antes y pasa después).
- **Estado:** **implementado.**

#### TST-01 — Prueba de Python que pasa sin ejecutarse
- **Módulo:** `crates/core/tests/onli.rs` (`python_entrega_en_vivo_se_detiene_y_agota_el_tiempo`).
- **Descripción:** si falta Python, la prueba imprime un aviso y sale con `return`, en verde.
- **Evidencia:** `if outcome.status == Status::NoRuntime { println!(…); return; }`.
- **Impacto:** en un equipo sin Python, tres comprobaciones no se ejecutan y la suite sale verde.
- **Prioridad:** P1.
- **Solución:** `assert_ne!(outcome.status, Status::NoRuntime, "esta prueba necesita Python en el PATH")`, como ya hace `common::jdk()` con el JDK.
- **Criterio:** sin Python la prueba falla con el mensaje.
- **Validación:** inspección; en este equipo Python está presente y la prueba pasa.
- **Estado:** **implementado.**

### 17.2 P2

#### CFG-02 — `#[allow(clippy::too_many_arguments)]` sin motivo
- **Módulo:** `engine/mod.rs` (`run_case`), `engine/submit.rs` (`submit`), `src-tauri/src/commands/judge.rs` (`build_judge`).
- **Descripción:** tres excepciones sin justificación.
- **Solución:** `#[expect(clippy::too_many_arguments, reason = "…")]` con el motivo concreto de cada una.
- **Criterio:** CA-6.
- **Estado:** **implementado.**

#### CFG-03 — `#![allow(dead_code)]` en el módulo común de pruebas
- **Módulo:** `crates/core/tests/common/mod.rs`.
- **Solución:** `#![expect(dead_code, reason = "…")]`. La división en módulos por archivo de prueba es TST-05.
- **Estado:** **implementado** (la división, pendiente).

#### CFG-04 — Lints de pruebas en los 19 archivos de integración
- **Módulo:** `crates/core/tests/*.rs`, `tests/common/mod.rs`.
- **Descripción:** `clippy::allow-*-in-tests` solo cubre funciones `#[test]` o `#[cfg(test)]`. Los helpers de pruebas de integración quedan fuera.
- **Solución:** `#![allow(clippy::unwrap_used, clippy::expect_used, clippy::panic, reason = "…")]` a nivel de crate en cada archivo. Se usa `allow` y no `expect` porque algunos archivos no usan las tres macros, y `expect` avisaría de expectativa no cumplida.
- **Estado:** **implementado.** Decisión registrada en TR-3.

#### CFG-05 — Build scripts con `expect`
- **Módulo:** `crates/core/build.rs`, `src-tauri/build.rs`.
- **Solución:** `#![expect(clippy::expect_used, reason = "un build script no tiene a quién devolver un error…")]`. Un fallo de `javac` debe detener la compilación con su mensaje.
- **Estado:** **implementado.**

#### CFG-06 — Sin CI ni versión de toolchain fijada
- **Módulo:** `.github/`, raíz del repositorio.
- **Descripción:** no hay workflow de CI ni `rust-toolchain`. La plantilla de PR pide `cargo clippy … -D warnings` sin que nadie lo ejecute.
- **Solución:** un workflow que ejecute la puerta de la sección 13 y un `rust-toolchain.toml` con la versión usada (1.100.1). Requiere decidir el runner (Windows, por WebView2 y los Job Objects).
- **Criterio:** la puerta corre en cada PR.
- **Estado:** **pendiente de decisión** (runner y coste de CI).

#### SCR-01 — Guardia de `Mutex` vigente durante el cuerpo de `if let`
- **Módulo:** `src-tauri/src/commands/leet.rs` (sobre la línea 462) y `src-tauri/src/commands/onli.rs` (sobre la línea 350).
- **Descripción:** `if let Some(previous) = lock(&app.run).replace(cancel.clone()) { previous.cancel(); }` mantiene el `MutexGuard` durante todo el cuerpo del `if let`, aunque solo se necesite el valor anterior.
- **Evidencia:** la guardia es el valor del `if let` y vive hasta el final del bloque.
- **Impacto:** no hay interbloqueo (`cancel()` no toma `app.run`), pero un cambio futuro que tome ese lock dentro del cuerpo lo provocaría. Riesgo bajo.
- **Prioridad:** P2.
- **Solución:** soltar la guardia antes del cuerpo: `let previous = lock(&app.run).replace(cancel.clone()); if let Some(previous) = previous { previous.cancel(); }`.
- **Criterio:** la guardia termina antes de llamar a `cancel()`.
- **Validación:** inspección; la suite completa pasa (125 pruebas). No hay prueba automática de concurrencia en comandos de Tauri.
- **Estado:** **implementado.**

#### TAU-04 — `keep_judge` descarta el juez pendiente de otra sesión
- **Módulo:** `src-tauri/src/commands/judge.rs` (`keep_judge`).
- **Descripción:** se vacía `unsaved_judge` antes de comprobar que pertenece a la sesión pedida; con otro id se descarta sin error.
- **Evidencia:** `let unsaved = lock(&app.unsaved_judge).take();` seguido de `.filter(|(owner, _)| keep && owner == id)`.
- **Impacto:** pérdida silenciosa de un juez no guardado.
- **Solución:** comparar el dueño bajo el lock y tomar el valor solo si coincide.
- **Criterio:** con un juez pendiente de la sesión A, `keep(B)` no lo elimina.
- **Validación:** prueba de la función pura de decisión (a extraer). **Pendiente de verificación en código:** lo reporta el lote TAU con confianza media.
- **Estado:** **pendiente.**

#### TAU-05 — `panic = "abort"` invalida código que recupera pánicos
- **Módulo:** `Cargo.toml` raíz (`[profile.release]`), `state.rs` (`lock`), `leet.rs` y `onli.rs` (`work`/`run_file`).
- **Descripción:** con `abort`, el `JoinError` de `spawn_blocking` y el poisoning que `lock()` recupera no ocurren en release. Ese código es inactivo allí.
- **Impacto:** en release, un pánico alcanzable desde IPC cierra la app sin aviso.
- **Solución:** **decisión pendiente:** quitar `panic = "abort"` (medir el tamaño del `.exe`, límite de 15 MB) o documentar el supuesto y eliminar el código inactivo.
- **Estado:** **pendiente de decisión.**

#### TAU-07 — Lectura sin límite de un archivo elegido por el usuario
- **Módulo:** `src-tauri/src/commands/leet.rs` (`import_problem`).
- **Descripción:** `std::fs::read_to_string` sin tope. `project::read_text` sí tiene límite de 2 MB.
- **Impacto:** un archivo de varios GB agota memoria y, con `abort`, cierra la app.
- **Solución:** comprobar `metadata().len()` contra un tope existente (`MAX_DOWNLOAD`) antes de leer.
- **Criterio:** importar un archivo mayor que el tope devuelve error de tamaño.
- **Validación:** prueba con archivo temporal.
- **Estado:** **pendiente.**

#### TAU-08 — E/S de disco dentro de un `Mutex`
- **Módulo:** `notes.rs` (save bajo lock de onli), `onli.rs` (`save_project_state`), `shell.rs` (save de ajustes), `leet.rs` (`add_jdk_folder`).
- **Descripción:** se escribe a disco mientras se tiene el `MutexGuard`. En `add_jdk_folder` además bloquea un worker del runtime.
- **Impacto:** otros comandos esperan a la escritura. **No medido.**
- **Solución:** clonar, soltar el lock y escribir fuera; si se mantiene para evitar escrituras cruzadas, documentarlo en el código.
- **Estado:** **pendiente** (medir antes de cambiar).

#### TAU-09 — Errores de datos convertidos en valores vacíos
- **Módulo:** `leet.rs` (`check_cases`, `check_generator`, `generate_cases`), `judge.rs`.
- **Descripción:** `let Ok(session) = … else { return Vec::new() }`; `session_of(…).ok()?`; `ok_or_else(|| message(""))`.
- **Impacto:** una sesión corrupta devuelve «sin casos inválidos»; un aviso vacío en la UI.
- **Solución:** devolver `Result<_, Problem>` con claves; no usar `message("")`.
- **Estado:** **pendiente.**

#### TAU-10 — Dependencia circular entre módulos de comandos
- **Módulo:** `judge.rs` ↔ `leet.rs`.
- **Descripción:** `judge` importa `MAIN_CLASS`, `Tools`, `engine`, `message`, `record`, `session_of` y `work` de `leet`, y `leet` importa `judge`.
- **Solución:** mover esos helpers a `commands/common.rs`.
- **Criterio:** ningún `super::leet` en `judge.rs`.
- **Estado:** **pendiente.**

#### TAU-11 — El cursor de OnliCode se borra en cada guardado
- **Módulo:** `src-tauri/src/commands/onli.rs` (`save_project_state`), `onli_state.rs`.
- **Descripción:** cada guardado pone `cursor_position = 0`. La UI no envía el cursor y Rust no lo lee. La fixture de la app Java trae `cursorPosition: 1234`.
- **Impacto:** se pierde en el primer guardado el valor que dejó la app Java. Si Java lo restaura, es una regresión de compatibilidad. **Pendiente de verificar con la app Java.**
- **Solución:** no escribir ese campo desde `save_project_state`, o pasarlo desde la UI.
- **Validación:** cargar la fixture, guardar preferencias y comprobar que `cursorPosition` sigue en 1234.
- **Estado:** **pendiente de verificación.**

#### ENG-02 — Tipos de parámetro como `String`
- **Módulo:** `judge_cases.rs`, `limits.rs`, `problem.rs`.
- **Descripción:** el tipo de parámetro se compara con cadenas en más de seis sitios. El brazo `_` de `build()` trata un tipo desconocido como arreglo.
- **Impacto:** hoy `Signature::validate` limita los tipos, pero añadir un tipo sin tocar `build()` no da error.
- **Solución:** `enum ParamKind` con `serde(rename)` (el formato en disco no cambia) y `match` exhaustivo.
- **Criterio:** todas las variantes tienen prueba; `TYPES` y el enum coinciden.
- **Estado:** **pendiente.**

#### ENG-03 — Idioma como `String`
- **Módulo:** `judge.rs`, `build.rs`, `mod.rs` (`from_name`).
- **Descripción:** la comparación distingue mayúsculas, `from_name` no; un idioma desconocido cae a Java sin aviso. Con una referencia guardada como `kotlin`, los casos de expresión se omiten.
- **Confianza:** media. La app escribe el idioma en mayúsculas.
- **Solución:** `Reference.language: Language` con serde y `TryFrom` con error.
- **Estado:** **pendiente.** (Se fusiona con DOM-07.)

#### ENG-04 — Errores aplanados a `String` antes del llamador
- **Módulo:** `engine/mod.rs` (`io` closure), `program.rs`, `build.rs`.
- **Impacto:** se pierde `io::ErrorKind`; no se puede distinguir `NotFound` de `PermissionDenied`.
- **Solución:** `EngineError` con `thiserror` (queda dentro de DOM-01).
- **Estado:** **pendiente** (depende de DOM-01).

#### ENG-05 — Frontera de UTF-8 partido sin prueba
- **Módulo:** `engine/process.rs` (`decode`, `complete_length`).
- **Descripción:** `complete_length` es correcto para caracteres de 1 a 4 bytes, pero ningún test corta un pipe a mitad de carácter.
- **Solución:** prueba unitaria de `complete_length` para cada prefijo de caracteres de 2, 3 y 4 bytes, y `Capture::push` alimentado byte a byte.
- **Criterio:** prueba nueva que falle si se rompe el corte.
- **Estado:** **pendiente.**

#### ENG-06 — Hilos de lectura que sobreviven a un nieto que retiene el pipe
- **Módulo:** `engine/process.rs` (`pump`).
- **Descripción:** los hilos de `pump` no se guardan (`JoinHandle`) y, tras `GRACE`, el bucle sale sin esperarlos.
- **Impacto:** con `keep_alive`, cada ejecución deja dos hilos y dos handles hasta que el nieto termine. **No medido.** Confianza media.
- **Solución:** documentar el comportamiento en `pump` y comprobar en la prueba que el número de hilos vuelve al valor inicial.
- **Estado:** **pendiente** (medir).

#### ENG-12 — Fallbacks silenciosos
- **Módulo:** `judge.rs` (huella con `unwrap_or_default`), `mod.rs` (`unwrap_or(dir)`), `tools.rs` (`PATH` no Unicode se vacía).
- **Impacto:** si la huella falla, `is_outdated` no detecta cambios.
- **Solución:** `expect` con motivo en los invariantes; propagar o registrar en los demás.
- **Estado:** **pendiente.**

#### ENG-13 — Errores descartados en limpieza y en `keep_alive`
- **Módulo:** `engine/mod.rs` (borrado de la carpeta temporal tras 5 intentos), `process.rs` (`keep_alive` ignora `set_limits(0)`).
- **Solución:** registrar con `Log`.
- **Estado:** **pendiente.**

#### ENG-16 — `Verdict::name()` duplica el mapeo de serde
- **Módulo:** `engine/submit.rs`, usado para persistir en `src-tauri/.../judge.rs`.
- **Solución:** una sola fuente, o una prueba que compare ambos para cada variante.
- **Estado:** **pendiente.**

#### ENG-17 — `class_name` sin validar como identificador Java
- **Módulo:** `engine/mod.rs`, `program.rs`, `harness.rs`.
- **Descripción:** `method` se valida con `is_java_identifier`; `class_name` no, y se interpola en código Java. Hoy solo llega `"Solution"`: no alcanzable desde la UI.
- **Solución:** validarlo igual que `method`.
- **Estado:** **pendiente.**

#### ENG-18 — `DefaultHasher` para deduplicar casos
- **Módulo:** `judge_cases.rs` (líneas de hash).
- **Descripción:** el módulo promete reproducibilidad, pero `std` no garantiza el algoritmo de `DefaultHasher` entre versiones de Rust.
- **Impacto:** regenerar con otro compilador puede cambiar las entradas nuevas (los juegos guardados no cambian).
- **Solución:** hash fijo (por ejemplo FNV) o `HashSet<String>`.
- **Estado:** **pendiente.**

#### UTL-03 — `i18n::load` descarta errores de parseo
- **Módulo:** `crates/core/src/i18n.rs` (línea de `if let Ok`).
- **Descripción:** un error de sintaxis en `extra.*.json` muestra las claves en crudo. Ninguna prueba lee `extra.*.json`.
- **Solución:** prueba que parsea los cuatro archivos; `expect` como invariante en `load`.
- **Estado:** **pendiente.**

#### UTL-04 — Errores públicos de `String` o `Error(String)`
- **Módulo:** `json.rs` (`pub struct Error(String)`), `typed.rs`, `generator.rs`.
- **Solución:** enum tipado conservando el `Display` idéntico (los tests comparan mensajes con Java). `limits::validate` ya es un buen ejemplo.
- **Estado:** **pendiente** (depende de DOM-01).

#### UTL-06 — Indexación sin comprobar en `validate`
- **Módulo:** `limits.rs` (`validate`, línea de `types[i]`).
- **Descripción:** solo se compara `limits.len()` con `names.len()`; si `types` es más corto, indexa y panica. No se encontró un camino alcanzable (`from_json` y `parse` validan), pero los campos de `Signature` son `pub`.
- **Solución:** `signature.validate()` al inicio, o comprobar `types.len()` y devolver `Invalid`.
- **Criterio:** `validate()` con `names` de dos y `types` de uno devuelve error sin pánico.
- **Estado:** **pendiente.**

#### UTL-05 — Markdown inline con búsqueda lineal de cierre (O(n²))
- **Módulo:** `markdown.rs` (`find` de cierre por cada marca sin pareja).
- **Impacto:** párrafo con muchos `[` o `*` sin cierre. **No medido.**
- **Solución:** medir primero con 100 KB de `[` y de `*`; después precalcular el siguiente cierre.
- **Estado:** **pendiente** (medir).

#### DOM-03 — `notes_store::create` sin validación interna
- **Módulo:** `crates/core/src/notes_store.rs` (`create`).
- **Descripción:** no valida el nombre ni comprueba que la ruta quede en `notes/`. Hoy `create_note` sí valida antes, así que no es explotable desde la UI. Un fallo de `write_all` deja un `.md` vacío.
- **Solución:** validar dentro de `create` y borrar el archivo si la escritura falla.
- **Criterio:** `create(root, "../fuera", "")` falla sin crear nada.
- **Estado:** **pendiente.**

#### DOM-04 — Sesiones leídas con `from_utf8_lossy` y reescritas
- **Módulo:** `files.rs`, `store.rs` (`save`).
- **Impacto:** bytes no UTF-8 en el código guardado se convierten en U+FFFD en el siguiente guardado, sin aviso. Es paridad con Java.
- **Solución:** **decisión pendiente:** conservar un `.bak` del original antes de la primera escritura, o rechazar la lectura como hace `project::read_text`.
- **Estado:** **pendiente de decisión.**

#### DOM-05 — `can_write` trata cualquier error como falta de permiso
- **Módulo:** `data_dir.rs` (`can_write`).
- **Impacto:** un fallo transitorio manda la carpeta de datos a `%LOCALAPPDATA%` en esa ejecución; en la siguiente parecen desaparecer las sesiones.
- **Solución:** aceptar el fallback solo con `PermissionDenied` o equivalente de solo lectura.
- **Estado:** **pendiente.**

#### DOM-06 — Identidad de proyecto inconsistente
- **Módulo:** `onli_state.rs` (`add_recent_project` compara texto literal) frente a `project_key` (paneles, `rename`, `delete`).
- **Impacto:** la misma carpeta con otra capitalización o con barra final aparece duplicada.
- **Solución:** deduplicar y truncar por `project_key` al añadir y al cargar.
- **Criterio:** `add("C:\\P")` y `add("c:\\p\\")` dejan un solo reciente.
- **Estado:** **pendiente.**

#### DOM-07 — Idioma de proyecto como `String` (fusionado con ENG-03)
- **Módulo:** `problem.rs`, `problem_file.rs`, `session.rs`.
- **Solución:** `enum Language { Java, Kotlin }` con `FromStr`. Mismo plan que ENG-03.
- **Estado:** **pendiente.**

#### DOM-08 — `submissions::add` sin bloqueo
- **Módulo:** `crates/core/src/submissions.rs` (`add`).
- **Descripción:** lee, modifica y escribe sin bloqueo; el `Mutex` de `write_atomic` solo cubre la escritura.
- **Impacto:** dos `add` concurrentes sobre el mismo id pierden una entrada. La UI lo evita hoy (`if (this.mode) return`), así que es riesgo de API. Además, un archivo dañado bloquea los envíos futuros.
- **Solución:** bloqueo por almacén alrededor de la secuencia completa.
- **Criterio:** N hilos con `add` sobre el mismo id dejan N entradas.
- **Estado:** **pendiente.**

#### DOM-17 — La copia `config.json.corrupt` sobrescribe una copia anterior
- **Módulo:** `crates/core/src/config.rs` (`Settings::load`).
- **Descripción:** la copia de seguridad usa siempre el mismo nombre. Si `config.json` se daña otra vez, la copia nueva reemplaza a la anterior sin aviso.
- **Evidencia:** `std::fs::copy(&file, file.with_extension("json.corrupt"))`, sin comprobar si el destino ya existe.
- **Impacto:** se pierde la copia de la primera corrupción si hay una segunda antes de que la persona la recupere. Pérdida acotada: el archivo solo sirve de respaldo.
- **Prioridad:** P2. Introducido por la corrección de DOM-02 en esta sesión; descubierto en la revisión final.
- **Solución propuesta:** **decisión pendiente** sobre la política de retención: nombre con marca de tiempo (`config.json.corrupt-<fecha>`) o numeración (`.corrupt.1`, `.corrupt.2`), con un límite de copias.
- **Criterio:** dos cargas de `config.json` dañados distintos dejan dos copias con contenido distinto.
- **Validación:** prueba con dos corrupciones seguidas; se escribe cuando se decida la política.
- **Estado:** **pendiente de decisión.**

#### TST-02 — Cambio de ACL sin guarda de restauración
- **Módulo:** `crates/core/tests/storage.rs` (prueba de la carpeta bloqueada).
- **Descripción:** `icacls /deny` seguido de `DataDir::resolve` y `icacls /remove:d`, sin RAII. `USERNAME` con `unwrap`.
- **Impacto:** si algo pánica entre los dos comandos, queda un DENY en `%TEMP%` que impide borrar la carpeta. **Rebajado a P2.**
- **Solución:** guarda con `Drop` que restaure la ACL y falle con mensaje si no puede.
- **Estado:** **pendiente.**

#### TST-03 — Dependencias de entorno no declaradas y crate Windows-only sin declarar
- **Módulo:** `tests/common/mod.rs` (`jdk()`, `kotlin_home`), `generator.rs:203` (`find_jdks(...).remove(0)` panica sin mensaje), `crates/core/Cargo.toml`.
- **Descripción:** `windows-sys` es dependencia sin `target.cfg`; `cmd.exe`, `SystemRoot`, `mklink` y `icacls` no tienen `#[cfg(windows)]`. `lib/*.jar` es un requisito que no se versiona.
- **Solución:** un único `require_jdk()` con mensaje; declarar el carácter Windows-only en `Cargo.toml`; documentar los prerrequisitos en `app/README.md` (ya están parcialmente).
- **Estado:** **pendiente.** Se midió: la suite falla sin `lib/` (4 pruebas de Kotlin).

#### TST-04 — Ruta de arranque de producción sin prueba
- **Módulo:** `crates/core/src/data_dir.rs` (`for_current_exe`), `src-tauri/src/main.rs`.
- **Descripción:** los tests usan `DataDir::resolve(path)`, no `for_current_exe`. Un fallo en `current_exe` o en el respaldo de `LocalAppData` se descubre al abrir la app.
- **Solución:** prueba que compare la carpeta devuelta con la de `current_exe`.
- **Estado:** **pendiente.**

#### TST-05 — Módulo común de pruebas que compila entero en cada binario
- **Módulo:** `crates/core/tests/common/mod.rs`.
- **Solución:** dividir en `common/temp.rs`, `common/java.rs`, `common/fixtures.rs`, cada binario importa lo que usa. (`expect` por dead_code ya está, CFG-03.)
- **Estado:** **pendiente.**

#### TST-06 — Prueba que dice «como en Java» sin ejecutar `javac`
- **Módulo:** `crates/core/tests/engine.rs` (casos de paquete/método).
- **Descripción:** `Environment { jdk: None }` y se espera `CompileError` para todos los casos; la aserción `contains("package")` pasa aunque el mensaje sea el de «sin JDK».
- **Solución:** usar `java_env(&jdk())` y comprobar la salida real del compilador, o renombrar y mover la aserción a una prueba de «sin JDK».
- **Estado:** **pendiente.**

#### TST-07 — Pruebas con tiempos de pared y `sleep` fijos
- **Módulo:** `process.rs`, `judge.rs`, `program.rs`, `submit.rs` (20 líneas con `sleep`/`elapsed`).
- **Impacto:** bajo carga, el positivo de `si_termina_solo…` puede fallar; los negativos (`!exists`) pasan en falso si el plazo no se cumple.
- **Solución:** esperar por condición con plazo (sondeo) y comprobar eventos, no tiempos.
- **Estado:** **pendiente.**

#### TST-08 — Pruebas con varios comportamientos
- **Módulo:** `onli.rs` (`crear_renombrar_y_borrar_dentro_del_proyecto`), `engine.rs` (`cada_caso_tiene_su_resultado`, 9 aserciones), `build.rs`, `generator.rs`, `storage.rs`.
- **Solución:** separar por comportamiento, compartir el setup y no las aserciones (ch. 5.1).
- **Estado:** **pendiente.**

#### TST-10 — Carpetas temporales sin guarda
- **Módulo:** `crates/core/src/files.rs` y `project.rs` (pruebas en línea), `unwrap()` sin mensaje.
- **Solución:** usar `Temp` (que limpia en `Drop`) o un guard local.
- **Estado:** **pendiente.**

#### TST-11 — API con FFI sin pruebas
- **Módulo:** `clipboard.rs` (`read_text`), `alert.rs` (`error`), `browser.rs` (`open`).
- **Descripción:** ninguna referencia en los tests. Solo `is_web_url` se prueba.
- **Solución:** aislar la parte pura (validar y decidir) y probarla; el FFI se queda sin prueba automática.
- **Estado:** **pendiente.**

#### DOC-01 — APIs públicas que devuelven `Err` sin `# Errors`
- **Módulo:** `json.rs`, `browser.rs`, `generator.rs`, `limits.rs`, `typed.rs`, `process.rs`, `program.rs`, `build.rs`, `judge.rs`, `store.rs`, `notes_store.rs`, `problem_file.rs`.
- **Descripción:** `clippy::missing_errors_doc` marca 47 casos.
- **Solución:** sección `# Errors` en las APIs con contrato, no en todo lo público.
- **Criterio:** `cargo doc` sin avisos y las funciones de la lista con `# Errors`.
- **Estado:** **pendiente.**

### 17.3 P3

Cada hallazgo P3 tiene el mismo esquema; aquí se listan con su solución. No tienen criterio de aceptación de tiempo: se atienden cuando se toque el módulo.

- **TAU-12** — `leet.rs` `list()` deserializa sesiones completas para mostrar seis campos. Confianza baja. Medir con sesiones de 1 MB antes de cambiar.
- **TAU-14** — `main.rs`: `windows[0]` puede pánicar en `setup`; `process::exit(1)` dentro de `setup` en lugar de devolver `Err`; `.replace("{0}")` en lugar de `texts.format`; `build.rs` usa `../dist` relativo (usar `CARGO_MANIFEST_DIR`).
- **TAU-15** — `parse_signature` y `Signature::parse` devuelven `String`; usar `Problem` con clave.
- **TAU-16** — `check_new_entry` y `check_rename` comprueban `exists()` sin `inside()`; `Some("")` llega desde la UI y se guarda como `activeFile: ""`.
- **TAU-17** — copia campo a campo entre `Prefs` y `PanelPrefs`: implementar `From` en ambos sentidos.
- **ENG-07** — `JudgeStore::load` no valida `time_limit_ms` (un `0` da TIME_LIMIT en todo).
- **ENG-09** — `stdout` se clona dos veces por caso (hasta 64 KiB). No medido; el arranque de la JVM domina.
- **ENG-10** — `tree()` clona cada nodo de `judge_cases`; pasar `Vec<Value>` con `into_iter()`.
- **ENG-11** — `Copy` en `Metrics` (48 B) y `Suite` (72 B), por encima de la guía de 24 bytes. Quitar tras revisar usos por valor.
- **ENG-14** — un único `unsafe` cubre toda `resume()`; bloques mínimos con `SAFETY:` específico.
- **ENG-15** — `submit.rs:110` y `build.rs` indexan `call.index` sin `.get()`; con un resultado corrupto, pánico en un comando de Tauri. Confianza baja.
- **ENG-19** — funciones públicas con `Result` sin `# Errors` (cubierto por DOC-01).
- **UTL-07** — `json::Object` es un `Vec` con búsqueda lineal (O(N²) al parsear objetos grandes). No medido; los JSON del proyecto son pequeños.
- **UTL-08** — `limits::detect` se calcula dos veces en `sample.rs`.
- **UTL-09** — `typed.rs` clona el slice entero solo para serializarlo; exponer `json::write_array(&[Value])`.
- **UTL-10** — `push_str(&format!(…))` en `markdown.rs` (nueve sitios) y en `engine/mod.rs`/`harness.rs`: usar `write!`. Mecánico, sin cambio de salida.
- **UTL-11** — `json::Error`, `browser.rs`, `generator.rs`, `limits.rs`, `typed.rs`: ver DOC-01.
- **UTL-12** — `lib.rs` declara 30 módulos `pub`, incluidos detalles internos; reducir visibilidad a lo que usa `src-tauri`.
- **UTL-13** — `browser.rs` descarta el código de `ShellExecuteW` y el error siempre dice «no hay un navegador»; registrar el código.
- **UTL-14** — `build.rs` usa una ruta relativa `../../../src/codebench`; `env!("CARGO_MANIFEST_DIR")` la hace explícita.
- **DOM-09** — el `Mutex` global de `write_atomic` (`files.rs`) serializa todas las escrituras, incluido `sync_all`, con un comentario obsoleto (el nombre temporal ya es único por UUID).
- **DOM-10** — `is_identifier` acepta palabras reservadas de Java como nombres de parámetro. Confianza baja: no se comprobó si el generador escapa los nombres.
- **DOM-11** — un `observed` fuera de rango se informa como «Return / retorno»; no se sabe si es paridad con Java.
- **DOM-12** — `project.rs` (`while let` de carpetas): el `break` solo sale del `for`, así que se siguen abriendo carpetas con `remaining == 0`. Corregir con `while remaining > 0`.
- **DOM-13** — funciones con nombre de cálculo que hacen E/S (`root_file`, `project_key` con `current_dir`, `resolve`, `config::normalized`). Documentar los efectos o separar la E/S.
- **DOM-14** — dos codificadores JSON en el núcleo (`problem_file` y `submissions` hacen un viaje serde↔`json`). Sin impacto medible.
- **DOM-16** — `store::save` escribe en `<id>.json` y `read` no comprueba que el `id` coincida con el nombre del archivo.
- **TST-09** — números mágicos de inventario (`462`, `21`, `14`, `10`, `3`) en `fixtures.rs`, `judge_cases.rs`, `onlicode.rs` y `files.rs`. Quitar lo que el test no controla.
- **TST-12-misc** — `println!` de depuración en pruebas (`process.rs`, `judge.rs`, `sample.rs`, `program.rs`, `onli.rs`); `let _ =` que silencia errores de limpieza; `markdown.rs:47` con un `""` sin efecto; nombres de prueba que describen un tema, no una acción con resultado.
- **Fixtures sin lector en Rust** — `data/problem.codebench.json` no lo lee ninguna prueba; `note-editing.json` lo lee solo TypeScript y falta en la tabla del README.
- **CFG-07** — `rust-version` (MSRV) no declarado en el workspace.
- **CFG-08** — `clippy::pedantic` y `nursery` no adoptados en bloque (ver sección 8).
- **CFG-09** — `missing_docs` no impuesto globalmente (ver sección 8).

---

## 18. Definition of Done

Una tarea de este PRD está terminada cuando se cumplen **todas** estas condiciones:

1. Su hallazgo tiene estado explícito en el catálogo (implementado, parcial o pendiente) y el plan lo refleja.
2. Si es P1 o corrige un comportamiento, tiene una prueba que falla sobre el código anterior (verificada ejecutándola antes del cambio) y pasa sobre el nuevo.
3. Pasan `cargo fmt --all -- --check`, `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings`, `cargo test --workspace --all-features --locked`, `cargo check --workspace --all-targets --all-features --locked` y `cargo doc --workspace --no-deps --locked`.
4. No hay `#[allow]` nuevo sin `reason`, ni `unwrap`/`expect`/`panic!` nuevos en producción sin excepción justificada.
5. Si el cambio altera una decisión de arquitectura, la decisión queda escrita en este PRD o en el informe.
6. Ningún archivo de `app/i18n/` ni formato en disco cambia sin regenerar con `tools/GoldenDump.java`.
7. La prueba manual de aceptación (`tools/e2e.ps1`) se ejecuta antes de entregar el `.exe`, en un escritorio aparte.
