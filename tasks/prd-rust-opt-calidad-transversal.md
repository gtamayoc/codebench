# PRD: Optimización Rust — calidad transversal (pruebas, build, lints y API pública)

## Overview
Cubre las pruebas de integración de `app/crates/core/tests/` (unos 3.700 líneas, con `common/mod.rs` compartido), los build scripts `app/crates/core/build.rs` y `app/src-tauri/build.rs` (en lo que toca a `core`), la configuración de Cargo y Clippy (`app/Cargo.toml`, `app/clippy.toml`), la superficie pública de `app/crates/core/src/lib.rs` y la infraestructura de CI y toolchain.

Ya corregidos: CFG-01 (política de lints), CFG-02 a CFG-05 (`#[expect]` y `#![allow]` con motivo), TST-01 (test de Python que falla si falta Python).

Hallazgos pendientes: CFG-03 (resto), CFG-06 (decisión), CFG-07, CFG-08 y CFG-09 (decisiones de estilo, sin cambio por defecto), TAU-05 (decisión), TST-02 a TST-09, TST-12, UTL-12, UTL-14 y los fixtures sin lector. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Las pruebas no dependen de tiempos fijos ni de carpetas temporales sin limpieza.
- Cada prueba comprueba un solo comportamiento y su nombre lo dice.
- Las dependencias de entorno (JDK, `lib/`, Windows) fallan con mensaje claro.
- La superficie pública del crate es la mínima que usa la aplicación.
- La puerta de calidad corre en cada cambio, con una versión de Rust fijada.

## Quality Gates

Desde `app/`, en este orden; cada historia debe dejarlos en verde:
- `cargo fmt --all -- --check`
- `cargo clippy --workspace --all-targets --all-features --locked -- -D warnings`
- `cargo clippy --workspace --all-targets -- -D warnings` (configuración de AGENTS.md)
- `cargo test --workspace --all-features --locked --no-fail-fast`
- `cargo check --workspace --all-targets --all-features --locked`
- `cargo doc --workspace --no-deps --locked` (sin avisos)
- `npm run check`
- `npm test`
- `npm run build`

Reglas adicionales:
- Las historias de pruebas no pueden reducir el número de pruebas que pasan sin una razón escrita en el commit. Hoy la suite tiene 1 prueba ignorada (la que lee datos reales y exige `CODEBENCH_WORKSPACE`); no se añaden más.
- Historias de tamaño de `.exe` (TAU-05): `npm run build:exe` antes y después, y la cifra en el informe.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## Resultado (29-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | `tests/common` dividido en `temp`, `fixtures`, `java` y `wait` |
| US-002 | Hecha | La carpeta bloqueada se desbloquea aunque la prueba falle |
| US-003 | Hecha | Sin JDK, sin `lib/` o fuera de Windows, el mensaje dice qué hacer |
| US-004 | Hecha | `for_current_exe` tiene prueba |
| US-005 | Hecha | Los casos de paquete y método pasan por `javac` |
| US-006 | Hecha | Las esperas son por condición, con plazo |
| US-007 | Hecha | Las pruebas que mezclaban comportamientos están separadas |
| US-008 | Hecha | Sin `println!`, y la limpieza que falla se dice |
| US-009 | Hecha | Los dos fixtures tienen su lector, y una prueba lo exige a los nuevos |
| US-010 | Sin cambio | La ruta relativa ya funciona desde cualquier carpeta |
| US-011 | Hecha en parte | `language` pasa a privado. `judge_cases` sigue público solo para las pruebas |
| US-012 | Hecha | Sin `panic = "abort"`: 10,7 MB, por debajo de los 15 |
| US-013 | Hecha en parte | Rust 1.100.1 está fijado. No hay flujo de GitHub: subirlo exige una credencial con el permiso `workflow`, y se decidió no usarla |
| US-014 | Hecha con el módulo de procesos | `rust-version = "1.100"` |
| US-015 | Sin cambio | No se activan en bloque, como estaba previsto |

Pruebas de Rust que pasan: 198 antes de este módulo, 220 después. Las ignoradas son 2, las mismas que antes del módulo: la que lee datos reales y la de un enlace a un archivo, que esta cuenta de Windows no puede crear.

## User Stories

### US-001: `tests/common` dividido por necesidad (TST-05, CFG-03)
**Description:** As a mantenedor, I want each integration test binary to compile only the helpers it uses.

**Acceptance Criteria:**
- [x] Dividido en `temp.rs`, `fixtures.rs`, `java.rs` y `wait.rs`, con `mod.rs` como fachada.
- [x] Cada binario de prueba importa solo lo que usa.
- [x] `#![expect(dead_code, reason = …)]` se conserva con el motivo actualizado: cada binario compila los cuatro archivos y usa una parte.
- [x] Mismo número de pruebas pasando que antes; ninguna pierde su aserción.

### US-002: Guarda de ACL en la prueba de la carpeta bloqueada (TST-02)
**Description:** As a mantenedor, I want the ACL removed even if the test panics between `icacls /deny` and `icacls /remove:d`.

**Acceptance Criteria:**
- [x] Confirmar en `crates/core/tests/storage.rs` (~207–219) que `icacls /deny` y `icacls /remove:d` no tienen guarda.
- [x] Guarda con `Drop` que restaura la ACL y, si no puede, lo informa con un mensaje claro.
- [x] Prueba: un pánico con la carpeta bloqueada, recogido con `catch_unwind`, la deja borrable.
- [x] `USERNAME` sin `unwrap` (mensaje explícito).

### US-003: Dependencias de entorno declaradas y con mensaje (TST-03)
**Description:** As a mantenedor, I want a missing JDK, a missing `lib/` or a non-Windows machine to fail with a message that says what to do.

**Acceptance Criteria:**
- [x] `jdk()`, en `tests/common/java.rs`, dice qué instalar y dónde se busca. Conserva su nombre. La falta de `lib/` nombra `tools\restore-lib.ps1`.
- [x] `generator.rs` usa `jdk()`.
- [x] El crate no compila fuera de Windows: `compile_error!` en `lib.rs`.
- [x] `app/README.md` documenta los prerrequisitos, también Python, que faltaba.

### US-004: Ruta de arranque de producción con prueba (TST-04)
**Description:** As a mantenedor, I want a test that the production startup path resolves the data folder the same way the app does.

**Acceptance Criteria:**
- [x] Confirmar que las pruebas usan `DataDir::resolve(path)` y no `DataDir::for_current_exe()`.
- [x] Prueba que la compara con la carpeta del ejecutable de la prueba.
- [ ] **No se puede cumplir.** `for_current_exe` comprueba que puede escribir en la carpeta del ejecutable, que aquí es `target/`: crea un archivo y lo borra.

### US-005: Prueba «como en Java» que ejecuta `javac` (TST-06)
**Description:** As a mantenedor, I want the package and method cases to test the real compiler output, not a missing-JDK message.

**Acceptance Criteria:**
- [x] Confirmar en `crates/core/tests/engine.rs` que los casos de paquete y método usan `Environment { jdk: None }` y esperan `CompileError`.
- [x] Las dos cosas: los casos usan un JDK real, y «sin JDK» tiene su prueba.
- [x] Ninguna aserción pasa con el mensaje de «sin JDK».

### US-006: Esperas por condición en vez de tiempos fijos (TST-07)
**Description:** As a mantenedor, I want timing tests to wait for an event with a deadline so that a loaded machine does not make them flaky.

**Acceptance Criteria:**
- [x] Localizar los `sleep` y las comprobaciones de `elapsed` en `process.rs`, `judge.rs`, `program.rs` y `submit.rs` (unas 20 líneas).
- [x] `wait_until(limit, condition)`, en `tests/common/wait.rs`.
- [x] Las comprobaciones negativas (`!exists`) esperan a que el plazo se cumpla antes de afirmar.
- [x] Los `elapsed` que quedan son topes amplios: comprueban que algo se cortó antes de tiempo, no cuánto tarda.

### US-007: Pruebas con un solo comportamiento (TST-08)
**Description:** As a mantenedor, I want each test to check one behaviour with a name that says so.

**Acceptance Criteria:**
- [x] Separar `crear_renombrar_y_borrar_dentro_del_proyecto` (`onli.rs`), `cada_caso_tiene_su_resultado` (`engine.rs`, nueve aserciones), y las de `build.rs`, `generator.rs` y `storage.rs` que mezclan comportamientos.
- [x] Compartir el montaje (fixture), no las aserciones.
- [x] Los nombres son frases en español que dicen el resultado, como en el resto del proyecto. No siguen la plantilla en inglés del capítulo 5.

### US-008: Pruebas sin ruido ni silencios (TST-12)
**Description:** As a mantenedor, I want no debug output and no swallowed cleanup errors in the tests.

**Acceptance Criteria:**
- [x] `println!` de depuración quitado en `process.rs`, `judge.rs`, `sample.rs`, `program.rs` y `onli.rs`.
- [x] Los `let _ =` que silencian errores de limpieza se sustituyen por registro o por aserción.
- [x] **No se cambia.** No hay ningún `""` sin efecto: son las comillas de la URL que la prueba escapa.
- [x] Constantes con nombre: `FIXTURES`, `JAVA_TEXTS` y `DEFAULT_COUNT`. Los que quedan (10 y 3, en `onlicode.rs`) son el contenido del fixture y los registros que hace la propia prueba.

### US-009: Fixtures sin lector (fixtures sin lector en Rust)
**Description:** As a mantenedor, I want every fixture to have a reader or to be removed.

**Acceptance Criteria:**
- [x] Se añade el lector: importar la ficha que exporta Java y volver a exportarla da el mismo contenido.
- [x] Documentado: lo lee la interfaz.
- [x] La tabla está al día, y una prueba falla si un fixture nuevo no aparece en ella.

### US-010: Ruta de `build.rs` independiente del directorio de trabajo (UTL-14)
**Description:** As a mantenedor, I want the build script to find `src/codebench` from its own manifest, not a relative path.

**Acceptance Criteria:**
- [x] **No se cambia.** Cargo ejecuta el script con la carpeta del paquete como directorio de trabajo, así que la ruta relativa ya parte del manifiesto.
- [x] Comprobado: compilar desde `C:\`, forzando a repetir el script, funciona.

### US-011: Superficie pública de `lib.rs` mínima (UTL-12)
**Description:** As a mantenedor, I want only the modules the Tauri crate uses to be public.

**Acceptance Criteria:**
- [x] Listar los módulos de `crates/core/src/lib.rs` (30 `pub mod`) y los usos desde `src-tauri/src`.
- [x] `language` es privado y se usa como `engine::Language`. `judge_cases` solo lo usan las pruebas de integración: sigue público, anotado en `lib.rs`.
- [x] `cargo check --workspace --all-targets --all-features --locked` y `cargo doc` sin avisos.

### US-012: TAU-05 — `panic = "abort"`
**Description:** As a mantenedor, I want the release profile's abort setting decided with a measurement.

**Acceptance Criteria:**
- [x] Decidido con la medición: se quita.
- [x] Medido con `npm run build:exe`: 5 987 840 bytes con `abort` y 10 713 088 sin él. Compilar tarda lo mismo (278 y 281 s).
- [x] Comprobado en el `.exe` con dos fallos puestos a propósito, en una copia: la app sigue abierta, responde a lo siguiente y los apunta en `logs/codebench.log`. Un trabajo en segundo plano (ejecutar, comparar, enviar) devuelve «Error interno». Un comando directo deja sin respuesta a quien lo llamó. No se ha probado un fallo en el hilo de la ventana (`window_layout` y el arranque).
- [x] No aplica: no se mantiene.

### US-013: Versión de Rust fijada y CI (CFG-06)
**Description:** As a mantenedor, I want the quality gate to run on every change with a pinned toolchain.

**Acceptance Criteria:**
- [x] Decidido: sin flujo por ahora. Si se añade, en Windows y lanzado a mano (`workflow_dispatch`), para no gastar minutos sin que nadie lo pida.
- [ ] `app/rust-toolchain.toml` está hecho; el flujo, no.
- [ ] El workflow falla si cualquier paso falla. No hay flujo.

### US-014: MSRV declarado (CFG-07)
**Description:** As a mantenedor, I want the minimum supported Rust version declared.

**Acceptance Criteria:**
- [x] `rust-version = "1.100"`. No basta 1.85: el arranque de procesos usa `Child::main_thread_handle`.
- [x] `cargo check` pasa con el valor declarado.

### US-015: Lints `pedantic` y `nursery` (CFG-08) y `missing_docs` (CFG-09) — sin cambio por defecto
**Description:** As a mantenedor, I want these decisions recorded, not adopted in bulk.

**Acceptance Criteria:**
- [x] No se activan `pedantic` ni `nursery` en bloque (1.193 avisos con el código actual; ver el informe, sección 1.3).
- [x] Si se quiere activar un lint concreto, se añade por nombre con un commit propio y su número de avisos.
- [x] `#![deny(missing_docs)]` no se activa (CFG-09).

## Functional Requirements
- FR-1: Ninguna prueba que pasa hoy deja de pasar sin decisión registrada.
- FR-2: Las dependencias de entorno que faltan producen un mensaje que dice cómo resolverlo.
- FR-3: La API pública del crate `codebench-core` se reduce solo a lo que usa la aplicación.

## Non-Goals
- Adoptar `clippy::pedantic`, `clippy::nursery` o `missing_docs` en bloque.
- Introducir dependencias nuevas de pruebas (p. ej. `insta`, `rstest`) sin decisión.
- Migrar las pruebas de Windows a otro sistema operativo.

## Technical Considerations
- Capítulo 2 (Clippy y lints): `#[expect]` con motivo; `allow` solo en pruebas de integración.
- Capítulo 5 (pruebas): nombres de frase, un comportamiento por prueba, sin tiempos fijos.
- TAU-05 y CFG-06 eran decisiones: están tomadas en US-012 y US-013.
- DOC-01 (`# Errors`) se reparte entre los PRD de cada módulo, no está aquí.

## Success Metrics
- `grep "println!"` en `crates/core/tests/`: cero resultados de depuración.
- `grep "sleep("` en pruebas de tiempo: cero positivos con tiempo fijo.
- Número de `pub mod` en `lib.rs`: igual o menor que 30.
- Tamaño del `.exe` con y sin `abort` registrado.

## Open Questions
- Resuelta (CFG-06): sin CI por ahora.
- Resuelta (TAU-05): la recuperación, porque el tamaño sigue por debajo del límite.
- Resuelta (CFG-07): 1.100.
