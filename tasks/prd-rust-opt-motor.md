# PRD: Optimización Rust — motor de compilación y ejecución

## Overview
Cubre `app/crates/core/src/engine/` (`mod.rs` 873 líneas, `build.rs` 350, `program.rs` 365, `submit.rs` 178, `harness.rs` 61, `diagnostics.rs` 75) y `app/crates/core/src/tools.rs` (248). Es el módulo que genera el arnés Java/Kotlin, compila, ejecuta los casos y envía soluciones al juez.

La auditoría (`docs/PRD_RUST_BEST_PRACTICES.md`, sección 17) deja pendientes en este módulo los hallazgos ENG-02 a ENG-17 que le corresponden. ENG-01 (datos tipados presentados como «Error interno») ya está corregido. Los P2 y P3 no se han verificado línea a línea (`docs/RUST_AUDIT_REPORT.md`, sección 6): cada historia empieza confirmando el hallazgo en el código.

Índice, orden y dependencias entre módulos: `tasks/rust-optimizacion-indice.md`.

## Goals
- Ningún índice sin comprobar en la ruta de los casos: un dato inesperado devuelve un error, no un pánico.
- Ningún fallo de limpieza ni de fallback se descarta en silencio: queda en el registro de la aplicación.
- Una sola fuente para los nombres de veredicto y para el idioma; un idioma desconocido no cae a Java en silencio.
- Sin cambios en la salida visible ni en el protocolo del arnés.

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
- Si toca `app/i18n/` o `crates/core/tests/fixtures/`: regenerar con `tools/GoldenDump.java` (instrucciones en su cabecera) y revisar el diff. Ningún formato en disco cambia sin decisión explícita.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## Resultado (28-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | `Program::run` exige que cada resultado sea el de la entrada que tocaba. Una solución que escribía en `results-1.txt` provocaba un pánico en `submit.rs`; ahora el veredicto es «error interno: resultado ilegible» |
| US-002 | Hecha | Una carpeta temporal que no se puede borrar queda en el registro. Un `PATH` con una carpeta no Unicode ya no se pierde entero. El `unwrap_or(dir)` ya no existe: `Kotlinc` guarda la carpeta `lib` |
| US-003 | Hecha | Una prueba compara `name()` con lo que se guarda, y no compila si falta una variante |
| US-004 | Hecha | `class_name` se valida antes de escribir ningún archivo |
| US-005 | Hecha | `Language` (`language.rs`) sustituye a los textos en casos, sesiones, fichas, referencias y envíos |
| US-006 | Hecha | `EngineError` con `thiserror`. Los mensajes son los mismos, y los fallos de la app quedan además en el registro |
| US-007 | Hecha | `Metrics` (48 bytes) y `Suite` (72) dejan de ser `Copy`. Ningún uso los copiaba |
| US-008 | Cerrada sin cambio, por medición | Los dos clones de 64 KiB cuestan 21 µs por caso, frente a unos 230 ms del proceso Java |
| US-009 | Hecha | `writeln!` en `engine/mod.rs` y `harness.rs` |
| US-010 | Hecha | `# Errors` en `program`, `run` y `build_judge` |

Diferencias con la app Java, a propósito:
- Una sesión con un lenguaje desconocido se omite y queda en el registro; el archivo no se toca. Java la abre y la ejecuta como Java.
- Una ficha o un caso con `kotlin` en minúsculas se acepta y se guarda como `KOTLIN`. Java los rechaza.

## User Stories

### US-001: Índices de llamada comprobados
**Description:** As a mantenedor, I want an out-of-range call index to return an error so that a corrupt harness result cannot panic a Tauri command.

**Acceptance Criteria:**
- [x] Antes de cambiar, confirmar de dónde llega `call.index`: de `results-N.txt`, que escribe `JudgeRuntime.java` en la misma carpeta en la que corre la solución. Escribe una línea por entrada y en orden.
- [x] Cada indexación queda como invariante documentada en `Call::index`, que `Program::run` comprueba en un solo sitio.
- [x] Prueba roja→verde: un resultado con un índice que no existe, o repetido, devuelve error y no provoca pánico.
- [x] Las pruebas existentes de `crates/core/tests/engine.rs` y `program.rs` pasan. Solo cambia cómo comparan los errores, que ya no son textos.

### US-002: Fallbacks y limpieza que se registran
**Description:** As a mantenedor, I want cleanup and fallback failures logged so that a broken temporary folder or PATH is visible in `logs/`.

**Acceptance Criteria:**
- [x] Confirmar en `engine/mod.rs` el borrado de la carpeta temporal tras 5 intentos y el `unwrap_or(dir)`; y en `tools.rs` el PATH no Unicode que se vacía (ENG-12, ENG-13).
- [x] Cada fallo final de limpieza se registra con `Log`, con la ruta y el error.
- [x] En `tools.rs`, un PATH no Unicode no se descarta: se buscan las demás carpetas. Con un PATH normal, la lista de JDK detectada no cambia.
- [x] Verificación: prueba con un archivo de la carpeta abierto sin compartir, que Windows no deja borrar.

### US-003: Nombre de veredicto con una sola fuente
**Description:** As a mantenedor, I want `Verdict::name()` derived from the serde mapping so that the two lists cannot drift apart.

**Acceptance Criteria:**
- [x] Confirmar ENG-16 en `engine/submit.rs`: `Verdict::name()` y los `serde` de `Verdict` son dos listas.
- [x] Queda una sola fuente, o una prueba que recorre todas las variantes y compara `name()` con la cadena serializada.
- [x] El texto guardado en disco no cambia (fixtures de juez y de sesión sin diferencias).
- [x] El consumidor de `src-tauri/src/commands/judge.rs` sigue compilando sin cambio de comportamiento (coordinar con `tasks/prd-rust-opt-ipc-leet-juez.md`).

### US-004: `class_name` validado como identificador
**Description:** As a mantenedor, I want the class name validated like the method name so that no unvalidated text is interpolated into harness code.

**Acceptance Criteria:**
- [x] Confirmar ENG-17: `method` se valida con `is_java_identifier`; `class_name` no, y se interpola en `engine/mod.rs`, `program.rs` y `harness.rs`.
- [x] `class_name` usa la misma validación antes de cualquier interpolación.
- [x] Prueba roja→verde: `class_name` = `1X` o `a b` devuelve error sin compilar; `Solution` sigue funcionando.
- [x] Para Kotlin basta la regla de Java: lo único que acepta de más es `$`, que no abre ni cierra nada en el código generado. Documentado en `check_class_name`.

### US-005: Idioma como tipo cerrado
**Description:** As a mantenedor, I want the language to be a closed type so that an unknown language cannot silently run as Java.

**Acceptance Criteria:**
- [x] Confirmar ENG-03 y DOM-07: `Language::from_name` en `engine/mod.rs` (~49), y el idioma como `String` en `judge.rs`, `build.rs`, `problem.rs`, `problem_file.rs`, `session.rs`.
- [x] Un idioma desconocido devuelve error; deja de caer a Java.
- [x] Una sola comparación, sin distinción de mayúsculas, en `Language::from_name`. La app Java escribe `JAVA` o `KOTLIN` y compara con `equalsIgnoreCase`.
- [x] Prueba roja→verde: una referencia guardada en minúsculas no omite los casos de expresión (con `java`, para no depender de `kotlinc`).
- [x] El cambio de firma abarca el juez y la persistencia de Leet: US-005 de `tasks/prd-rust-opt-persistencia-leet.md` queda hecha en este commit.

### US-006: Error tipado del motor (BLOQUEADA por DOM-01)
**Description:** As a mantenedor, I want engine errors typed so that `io::ErrorKind` is not lost (ENG-04).

**Acceptance Criteria:**
- [x] No empezar hasta decidir DOM-01. Decidido: errores con tipo por módulo (`tasks/rust-optimizacion-indice.md`, sección 3).
- [x] `EngineError` conserva el `io::Error` entero, y lo que se enseña no cambia.

### US-007: `Copy` solo en tipos pequeños
**Description:** As a mantenedor, I want `Copy` removed from large types so that by-value copies are not hidden (ENG-11).

**Acceptance Criteria:**
- [x] Medir `size_of::<Metrics>()` (48 B) y `size_of::<Suite>()` (72 B).
- [x] Quitar `Copy` de `Metrics` y `Suite` en `engine/mod.rs` (~169 y ~296) si los usos por valor pasan a referencia (capítulo 1: los `Copy` por encima de 24 B se pasan por referencia).
- [x] Sin avisos nuevos de clippy; los tests no cambian de resultado.

### US-008: Clon de `stdout` medido antes de tocar (ENG-09)
**Description:** As a mantenedor, I want the cost of the double `stdout` clone measured so that the change is made only if it matters.

**Acceptance Criteria:**
- [x] Medir con `--release` el coste de un caso con 64 KiB de salida, antes de cambiar nada.
- [x] Si el coste no es medible frente al arranque de la JVM, ENG-09 se cierra como «descartado por medición» en el informe.
- [ ] Si es medible, se elimina el segundo clon y se vuelve a medir. No lo es.
- [x] La medición queda anotada en `docs/RUST_AUDIT_REPORT.md` (capítulo 3).

### US-009: Formato sin asignaciones intermedias (UTL-10, parte del motor)
**Description:** As a mantenedor, I want harness text built with `write!` so that clippy's `format_push_string` stops reporting it.

**Acceptance Criteria:**
- [x] Sustituir en `engine/mod.rs` y `engine/harness.rs` los `push_str(&format!(…))` y `+= &format!(…)` que marca `clippy::format_push_string` por `write!` (`std::fmt::Write`).
- [x] `clippy::format_push_string` sin avisos en estos dos ficheros.
- [x] `fixtures/harness.json` y `fixtures/diagnostics.json` pasan sin cambios.

### US-010: `# Errors` en las APIs del motor (DOC-01, parte del motor)
**Description:** As a mantenedor, I want the error contract of engine APIs documented.

**Acceptance Criteria:**
- [x] Al inicio de la historia, listar con `cargo clippy -p codebench-core -- -W clippy::missing_errors_doc` las funciones públicas de `engine/` que devuelven `Result`.
- [x] Cada una tiene sección `# Errors` con los casos reales de error.
- [x] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: La salida de compilación, los diagnósticos y los veredictos son idénticos a los actuales en todos los fixtures.
- FR-2: El protocolo del arnés (`harness.rs`) y el formato de `results-*.txt` no cambian.
- FR-3: Un índice o un idioma inválido devuelve un error con mensaje; no se sustituye por un valor por defecto en silencio.
- FR-4: Cada fallo de limpieza queda registrado.

## Non-Goals
- Reescribir el motor, cambiar los flags de `javac`/`kotlinc` o el orden de búsqueda de JDK.
- Cambiar textos de `app/i18n/` (solo se usan claves que ya existen).
- Añadir dependencias (`thiserror` ya estaba en el núcleo).
- Tocar `process.rs` (está en `tasks/prd-rust-opt-procesos-ffi.md`).
- Adoptar `clippy::pedantic` en bloque (decisión CFG-08 del informe).

## Technical Considerations
- Capítulos de la skill: 1 (`Copy`, `&str`), 3 (clones medidos con `--release`), 4 (errores), 8 (`# Errors` y comentarios de invariante).
- Cada corrección con prueba: la prueba se escribe antes y se ejecuta sobre el código actual para confirmar que falla por la causa descrita (`docs/PRD_RUST_BEST_PRACTICES.md`, sección 10).
- `Verdict` y `Language` se usan desde `judge.rs` y desde `src-tauri`: cambiar su firma exige tocar esos módulos en el mismo cambio.
- `Language.java` (`src/codebench/engine/`) es la referencia de comportamiento para el idioma.

## Success Metrics
- Cada `[call.index]` descansa en la comprobación de `Program::run`.
- Los fixtures de `crates/core/tests/fixtures/` (harness, diagnostics, generator, typed) sin cambios.
- Cero avisos de clippy con la política del workspace en `engine/` y `tools.rs`.
- ENG-09 cerrado con medición (implementado o descartado).

## Open Questions
- Resuelta: `Language.java` escribe el idioma en mayúsculas y lo lee sin distinguirlas.
- Resuelta: la regla de identificador de Java basta para `class_name` en Kotlin.
- Resuelta: ENG-04 (US-006) se hizo en este módulo, con DOM-01 decidido.
