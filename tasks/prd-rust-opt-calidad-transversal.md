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

## User Stories

### US-001: `tests/common` dividido por necesidad (TST-05, CFG-03)
**Description:** As a mantenedor, I want each integration test binary to compile only the helpers it uses.

**Acceptance Criteria:**
- [ ] Dividir `crates/core/tests/common/mod.rs` en `temp.rs`, `java.rs` y `fixtures.rs` (o los nombres que resulten de la división), con `mod.rs` como fachada.
- [ ] Cada binario de prueba importa solo lo que usa.
- [ ] `#![expect(dead_code, reason = …)]` se quita si ya no es necesario, o se conserva con motivo actualizado.
- [ ] Mismo número de pruebas pasando que antes; ninguna pierde su aserción.

### US-002: Guarda de ACL en la prueba de la carpeta bloqueada (TST-02)
**Description:** As a mantenedor, I want the ACL removed even if the test panics between `icacls /deny` and `icacls /remove:d`.

**Acceptance Criteria:**
- [ ] Confirmar en `crates/core/tests/storage.rs` (~207–219) que `icacls /deny` y `icacls /remove:d` no tienen guarda.
- [ ] Guarda con `Drop` que restaura la ACL y, si no puede, lo informa con un mensaje claro.
- [ ] Prueba: un pánico forzado entre los dos comandos (con `catch_unwind`) deja la carpeta borrable.
- [ ] `USERNAME` sin `unwrap` (mensaje explícito).

### US-003: Dependencias de entorno declaradas y con mensaje (TST-03)
**Description:** As a mantenedor, I want a missing JDK, a missing `lib/` or a non-Windows machine to fail with a message that says what to do.

**Acceptance Criteria:**
- [ ] Una función `require_jdk()` en `tests/common` (o en `java.rs`) falla con mensaje que indica `tools\restore-lib.ps1` o la instalación de JDK 11.
- [ ] `crates/core/tests/generator.rs` (~209): `tools::find_jdks(…).remove(0)` sin mensaje se sustituye por `require_jdk()`.
- [ ] Las pruebas que usan Windows (`icacls`, `cmd`, `mklink`, `SystemRoot`) tienen `#[cfg(windows)]` o el crate declara su carácter Windows-only en `Cargo.toml`.
- [ ] `app/README.md` documenta los prerrequisitos (JDK 11, `lib/` con `tools\restore-lib.ps1`, `npm ci`).

### US-004: Ruta de arranque de producción con prueba (TST-04)
**Description:** As a mantenedor, I want a test that the production startup path resolves the data folder the same way the app does.

**Acceptance Criteria:**
- [ ] Confirmar que las pruebas usan `DataDir::resolve(path)` y no `DataDir::for_current_exe()`.
- [ ] Prueba que compara la carpeta devuelta por `for_current_exe()` con la carpeta del ejecutable de la prueba (o con el respaldo de `LocalAppData`).
- [ ] La prueba no crea nada fuera de su carpeta temporal.

### US-005: Prueba «como en Java» que ejecuta `javac` (TST-06)
**Description:** As a mantenedor, I want the package and method cases to test the real compiler output, not a missing-JDK message.

**Acceptance Criteria:**
- [ ] Confirmar en `crates/core/tests/engine.rs` que los casos de paquete y método usan `Environment { jdk: None }` y esperan `CompileError`.
- [ ] Usar `java_env(&jdk())` y comprobar la salida real del compilador, o separar la aserción en una prueba de «sin JDK».
- [ ] Ninguna aserción pasa con el mensaje de «sin JDK».

### US-006: Esperas por condición en vez de tiempos fijos (TST-07)
**Description:** As a mantenedor, I want timing tests to wait for an event with a deadline so that a loaded machine does not make them flaky.

**Acceptance Criteria:**
- [ ] Localizar los `sleep` y las comprobaciones de `elapsed` en `process.rs`, `judge.rs`, `program.rs` y `submit.rs` (unas 20 líneas).
- [ ] Un helper `wait_until(deadline, || condition)` en `tests/common`.
- [ ] Las comprobaciones negativas (`!exists`) esperan a que el plazo se cumpla antes de afirmar.
- [ ] Ninguna prueba depende de un tiempo fijo para un positivo.

### US-007: Pruebas con un solo comportamiento (TST-08)
**Description:** As a mantenedor, I want each test to check one behaviour with a name that says so.

**Acceptance Criteria:**
- [ ] Separar `crear_renombrar_y_borrar_dentro_del_proyecto` (`onli.rs`), `cada_caso_tiene_su_resultado` (`engine.rs`, nueve aserciones), y las de `build.rs`, `generator.rs` y `storage.rs` que mezclan comportamientos.
- [ ] Compartir el montaje (fixture), no las aserciones.
- [ ] Los nombres siguen el formato de frase del capítulo 5 (`accion_debe_resultado_cuando_condicion`).

### US-008: Pruebas sin ruido ni silencios (TST-12)
**Description:** As a mantenedor, I want no debug output and no swallowed cleanup errors in the tests.

**Acceptance Criteria:**
- [ ] `println!` de depuración quitado en `process.rs`, `judge.rs`, `sample.rs`, `program.rs` y `onli.rs`.
- [ ] Los `let _ =` que silencian errores de limpieza se sustituyen por registro o por aserción.
- [ ] `markdown.rs:47` con un `""` sin efecto: se quita (confirmar primero).
- [ ] Números mágicos de inventario (`462`, `21`, `14`, `10`, `3` en `fixtures.rs`, `judge_cases.rs`, `onlicode.rs`, `files.rs`) se sustituyen por constantes con nombre o se quitan si la prueba no los controla (TST-09).

### US-009: Fixtures sin lector (fixtures sin lector en Rust)
**Description:** As a mantenedor, I want every fixture to have a reader or to be removed.

**Acceptance Criteria:**
- [ ] `crates/core/tests/fixtures/data/problem.codebench.json` no lo lee ninguna prueba de Rust. Decidir: añadir lector o eliminarlo. Anotar la decisión.
- [ ] `note-editing.json` lo lee solo TypeScript y falta en la tabla de `fixtures/README.md`. Documentar su lector o moverlo.
- [ ] La tabla de `crates/core/tests/fixtures/README.md` refleja el estado final.

### US-010: Ruta de `build.rs` independiente del directorio de trabajo (UTL-14)
**Description:** As a mantenedor, I want the build script to find `src/codebench` from its own manifest, not a relative path.

**Acceptance Criteria:**
- [ ] `crates/core/build.rs` (~21) usa `Path::new("../../../src/codebench")`. Sustituir por `Path::new(env!("CARGO_MANIFEST_DIR")).join("../../../src/codebench")`.
- [ ] El build funciona desde un directorio distinto de `app/` (comprobación con `cargo build` desde otra carpeta).

### US-011: Superficie pública de `lib.rs` mínima (UTL-12)
**Description:** As a mantenedor, I want only the modules the Tauri crate uses to be public.

**Acceptance Criteria:**
- [ ] Listar los módulos de `crates/core/src/lib.rs` (30 `pub mod`) y los usos desde `src-tauri/src`.
- [ ] Los que no usa `src-tauri` pasan a `pub(crate)`, salvo que las pruebas de integración los necesiten (en ese caso, se anota).
- [ ] `cargo check --workspace --all-targets --all-features --locked` y `cargo doc` sin avisos.

### US-012: TAU-05 — `panic = "abort"` (BLOQUEADA por decisión)
**Description:** As a mantenedor, I want the release profile's abort setting decided with a measurement.

**Acceptance Criteria:**
- [ ] No empezar hasta decidir TAU-05 (`docs/RUST_AUDIT_REPORT.md`, sección 5). `panic = "abort"` está en `app/Cargo.toml` (línea 47).
- [ ] Medir el `.exe` con `npm run build:exe` con y sin `abort`. El límite de tamaño es 15 MB (`tasks/prd-rust-migration.md`).
- [ ] Si se quita `abort`: el código de recuperación de `lock()` y de `JoinError` deja de ser inactivo; se revisa en los PRD de Leet y de Tauri.
- [ ] Si se mantiene: el supuesto se documenta en `app/Cargo.toml` con un comentario `//`, y el código inactivo se elimina.

### US-013: Versión de Rust fijada y CI (CFG-06, BLOQUEADA por decisión)
**Description:** As a mantenedor, I want the quality gate to run on every change with a pinned toolchain.

**Acceptance Criteria:**
- [ ] No empezar hasta decidir el runner (Windows, por WebView2 y Job Objects) y el coste de CI (`docs/RUST_AUDIT_REPORT.md`, sección 5, punto 7).
- [ ] Cuando se decida: `rust-toolchain.toml` con la versión 1.100.1 y un workflow en `.github/workflows/` que ejecute la puerta de la sección de Quality Gates.
- [ ] El workflow falla si cualquier paso falla.

### US-014: MSRV declarado (CFG-07)
**Description:** As a mantenedor, I want the minimum supported Rust version declared.

**Acceptance Criteria:**
- [ ] `rust-version` en `[workspace.package]` de `app/Cargo.toml`. Valor a confirmar: la edición 2024 exige Rust ≥ 1.85 (lo menciona `docs/PRD_RUST_BEST_PRACTICES.md`, sección 15).
- [ ] `cargo check` pasa con el valor declarado.

### US-015: Lints `pedantic` y `nursery` (CFG-08) y `missing_docs` (CFG-09) — sin cambio por defecto
**Description:** As a mantenedor, I want these decisions recorded, not adopted in bulk.

**Acceptance Criteria:**
- [ ] No se activan `pedantic` ni `nursery` en bloque (1.193 avisos con el código actual; ver el informe, sección 1.3).
- [ ] Si se quiere activar un lint concreto, se añade por nombre con un commit propio y su número de avisos.
- [ ] `#![deny(missing_docs)]` no se activa (CFG-09).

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
- TAU-05 y CFG-06 son decisiones; sin ellas, las historias US-012 y US-013 no empiezan.
- DOC-01 (`# Errors`) se reparte entre los PRD de cada módulo, no está aquí.

## Success Metrics
- `grep "println!"` en `crates/core/tests/`: cero resultados de depuración.
- `grep "sleep("` en pruebas de tiempo: cero positivos con tiempo fijo.
- Número de `pub mod` en `lib.rs`: igual o menor que 30.
- Tamaño del `.exe` con y sin `abort` registrado.

## Open Questions
- CFG-06: ¿runner Windows en CI y coste asumible?
- TAU-05: ¿qué pesa más, el tamaño del `.exe` o la recuperación de pánicos?
- CFG-07: ¿qué versión mínima de Rust se declara?
