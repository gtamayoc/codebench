# PRD: Optimización Rust — procesos y FFI de Windows

## Overview
Cubre `app/crates/core/src/process.rs` (392 líneas: Job Objects, salida acotada, cancelación, hilos de lectura), `alert.rs` (18), `browser.rs` (61), `clipboard.rs` (33) y `log.rs` (50). Son los ficheros con los bloques `unsafe` del crate (FFI Win32, todos con `// SAFETY:`).

Nota de ruta: el informe (`docs/RUST_AUDIT_REPORT.md`) cita `engine/process.rs` para ENG-05 y ENG-06. Ese fichero no existe: la ruta correcta es `app/crates/core/src/process.rs`. Confirmado al revisar el código para este PRD.

Hallazgos pendientes: ENG-05, ENG-06, ENG-13 (parte de `keep_alive`), ENG-14, UTL-13, TST-11. Los P2 y P3 no están verificados línea a línea: cada historia lo confirma primero.

Índice y orden: `tasks/rust-optimizacion-indice.md`.

## Goals
- Probar la frontera de UTF-8 partido en la lectura de salida de procesos.
- Medir y documentar el comportamiento de los hilos de lectura cuando un nieto retiene el pipe.
- Reducir los bloques `unsafe` a su mínimo, cada uno con su `SAFETY:` específico.
- Dejar registrados los errores Win32 que hoy se descartan.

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
- Si toca `app/i18n/` o `crates/core/tests/fixtures/`: regenerar con `tools/GoldenDump.java` y revisar el diff.
- Antes de entregar el `.exe` (no por historia): `npm run build:exe` y `tools\e2e.ps1` en un escritorio aparte, sin ratón ni teclado.

## User Stories

### US-001: Frontera de UTF-8 partido probada (ENG-05)
**Description:** As a mantenedor, I want a test for a multibyte character split across pipe reads so that `complete_length` cannot regress unnoticed.

**Acceptance Criteria:**
- [ ] Confirmar en `process.rs` la función `complete_length` (~283) y `Capture::push`.
- [ ] Prueba `#[cfg(test)]` en el mismo módulo: para cada prefijo de caracteres de 2, 3 y 4 bytes, `complete_length` devuelve el corte correcto.
- [ ] Prueba que alimenta `Capture::push` byte a byte y compara con la decodificación completa.
- [ ] Mutación: al cambiar temporalmente la lógica de corte, la prueba falla. Se registra la salida.

### US-002: Hilos de lectura medidos cuando un nieto retiene el pipe (ENG-06)
**Description:** As a mantenedor, I want the reader threads measured so that a leak with `keep_alive` is either fixed or documented with a number.

**Acceptance Criteria:**
- [ ] Confirmar en `pump` (~204) que los `JoinHandle` no se guardan y que, tras `GRACE` (2 s, ~32), el bucle sale sin esperar a los hilos.
- [ ] Medir: número de hilos y de handles antes y después de N ejecuciones con un nieto que retiene el pipe. Registrar la cifra.
- [ ] Si los hilos se acumulan, corregir (guardar los handles y unirlos con plazo) y añadir una prueba que compare el recuento de hilos con el inicial.
- [ ] Si no se acumulan, documentar el comportamiento en `pump` con un comentario `//` que explique el porqué.

### US-003: Error de `set_limits` en `keep_alive` registrado (ENG-13)
**Description:** As a mantenedor, I want the `set_limits(0)` failure in `keep_alive` logged so that a job that is not limited is visible.

**Acceptance Criteria:**
- [ ] Confirmar en `keep_alive` (~349) que el resultado de `set_limits(0)` se ignora.
- [ ] El error se registra con `Log` (código de error de Windows incluido).
- [ ] La ejecución continúa como hoy (no se cambia el comportamiento visible).

### US-004: Bloques `unsafe` mínimos (ENG-14)
**Description:** As a mantenedor, I want each `unsafe` block to cover one FFI call so that the safety argument is local and checkable.

**Acceptance Criteria:**
- [ ] Confirmar en `resume` (~362) que un único `unsafe` cubre toda la función.
- [ ] Cada bloque `unsafe` envuelve solo la llamada FFI, con un `// SAFETY:` que nombre la invariante concreta.
- [ ] El número de bloques `unsafe` del crate no aumenta (hoy son 10, en 5 ficheros).
- [ ] `cargo clippy` sin avisos nuevos de `undocumented_unsafe_blocks` si se activa en el PRD de calidad.

### US-005: Código de error de `ShellExecuteW` registrado (UTL-13)
**Description:** As a mantenedor, I want the `ShellExecuteW` return code logged so that a failed browser open can be diagnosed.

**Acceptance Criteria:**
- [ ] Confirmar en `browser.rs` (~13–23) que el código devuelto por `ShellExecuteW` se descarta y el error siempre dice «no hay un navegador».
- [ ] El código se registra con `Log`.
- [ ] El texto que ve la persona usuaria no cambia (si el texto sale de `app/i18n/`, no se toca).

### US-006: Parte pura de las funciones FFI probada (TST-11)
**Description:** As a mantenedor, I want the pure logic around FFI tested so that untested Win32 calls stay the only untested part.

**Acceptance Criteria:**
- [ ] Identificar la validación y la decisión dentro de `clipboard.rs`, `alert.rs` y `browser.rs`, separadas de la llamada FFI.
- [ ] Cada parte pura tiene una prueba con nombre de frase (`is_web_url_rejects_...`).
- [ ] No se añade simulación de Win32.

### US-007: `# Errors` en las APIs de procesos y navegador (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of these APIs documented.

**Acceptance Criteria:**
- [ ] Sección `# Errors` en las funciones públicas de `process.rs` y `browser.rs` que devuelven `Result`.
- [ ] `cargo doc --workspace --no-deps --locked` sin avisos.

## Functional Requirements
- FR-1: La salida de los procesos y los límites del Job Object no cambian.
- FR-2: La cancelación y el tiempo de gracia (`GRACE`) no cambian sin medición que lo justifique.
- FR-3: Ningún error Win32 que hoy llega a la persona usuaria cambia de texto.

## Non-Goals
- Cambiar de Job Objects a otro mecanismo, ni añadir crates de Win32.
- Simular Win32 en pruebas.
- Tipar los errores de `browser.rs` y `clipboard.rs` (depende de DOM-01, decisión pendiente).

## Technical Considerations
- Crate Windows-only en la práctica: las pruebas que usan Win32 deben declararlo (TST-03, en el PRD de calidad).
- Capítulo 9 de la skill (punteros y `Send`/`Sync`): revisar los hilos de `pump` al tocar US-002.
- Capítulo 8: los `unsafe` llevan `// SAFETY:` específico, no genérico.
- Medir siempre con `--release` antes de cambiar código por rendimiento (capítulo 3).

## Success Metrics
- Número de bloques `unsafe` igual o menor que 10; cada uno con `SAFETY:` específico.
- Cero llamadas FFI sin registro de error donde el resultado se descarta.
- Cifra de hilos y handles registrada en US-002.

## Open Questions
- ¿Un nieto que retiene el pipe ocurre en uso real (p. ej. un servidor lanzado por la solución)? Decide si US-002 es P2 o se queda en documentación.
- ¿El tiempo de gracia de 2 s tiene que ser configurable? Por ahora no se cambia.
