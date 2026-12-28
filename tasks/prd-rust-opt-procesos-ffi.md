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

## Resultado (28-12-2026)

| Historia | Estado | Qué se hizo |
| --- | --- | --- |
| US-001 | Hecha | Dos pruebas: cada corte de un carácter de 2, 3 y 4 bytes, y ocho salidas (cinco con bytes no válidos) partidas de todas las formas |
| US-002 | Cerrada con la cifra, sin cambio | 10 ejecuciones con un nieto vivo dejan 20 hilos y 20 handles; al morir los nietos se vuelve al punto de partida. La app Java también deja de esperarlos a los 2 s |
| US-003 | Hecha | Los fallos de `keep_alive` y de `terminate` van al registro con su código |
| US-004 | Hecha | Un bloque por llamada. `resume` busca el hilo con `Child::main_thread_handle` y no enumera todos los del equipo |
| US-005 | Hecha | El código de `ShellExecuteW` va en el error, que `open_url` ya registraba. El mensaje de la app no cambia |
| US-006 | Hecha | `wide.rs` (UTF-16 de ida y vuelta) y `browser::opened`, con pruebas |
| US-007 | Hecha | `# Errors` en `run`, `run_streaming` y `browser::open` |

### Rendimiento
Con unos 5 900 hilos en el equipo (`release`, contra el commit `422ffc9`):

| Medida | Antes | Hilo principal | Y sin esperas de más | Mínimo (`Command::output`) |
| --- | --- | --- | --- | --- |
| `cmd /c exit`, mediana de 40 | 97,7 ms | 50,8 ms | 31,2 ms | 29,6 ms |
| Compilar y ejecutar 10 casos Java, mediana de 5 | 3 645 ms | | 2 620 ms | |

- Para reanudar cada proceso se recorrían todos los hilos del equipo: unos 47 ms.
- Al terminar, el bucle dormía 10 ms dos veces aunque ya no quedara nada que leer: unos 20 ms. Esta parte no estaba en el PRD; se añadió al medir US-004. `GRACE` y el intervalo de lectura no cambian.

`main_thread_handle` es estable desde Rust 1.100: `Cargo.toml` declara `rust-version = "1.100"`.

## User Stories

### US-001: Frontera de UTF-8 partido probada (ENG-05)
**Description:** As a mantenedor, I want a test for a multibyte character split across pipe reads so that `complete_length` cannot regress unnoticed.

**Acceptance Criteria:**
- [x] Confirmar en `process.rs` la función `complete_length` (~283) y `Capture::push`.
- [x] Prueba `#[cfg(test)]` en el mismo módulo: para cada prefijo de caracteres de 2, 3 y 4 bytes, `complete_length` devuelve el corte correcto.
- [x] Prueba que alimenta `Capture::push` byte a byte y compara con la decodificación completa.
- [x] Mutación: con 2 bytes en vez de 3 para `€`, fallan las dos pruebas (`left: "ñandú ��1 😀\r\n"`, `right: "ñandú €1 😀\r\n"`).

### US-002: Hilos de lectura medidos cuando un nieto retiene el pipe (ENG-06)
**Description:** As a mantenedor, I want the reader threads measured so that a leak with `keep_alive` is either fixed or documented with a number.

**Acceptance Criteria:**
- [x] Confirmar en `pump` (~204) que los `JoinHandle` no se guardan y que, tras `GRACE` (2 s, ~32), el bucle sale sin esperar a los hilos.
- [x] Medir: número de hilos y de handles antes y después de N ejecuciones con un nieto que retiene el pipe. Registrar la cifra.
- [ ] Si los hilos se acumulan, corregir (guardar los handles y unirlos con plazo) y añadir una prueba que compare el recuento de hilos con el inicial. No hizo falta: duran lo que el nieto.
- [x] Si no se acumulan, documentar el comportamiento en `pump` con un comentario `//` que explique el porqué.

### US-003: Error de `set_limits` en `keep_alive` registrado (ENG-13)
**Description:** As a mantenedor, I want the `set_limits(0)` failure in `keep_alive` logged so that a job that is not limited is visible.

**Acceptance Criteria:**
- [x] Confirmar en `keep_alive` (~349) que el resultado de `set_limits(0)` se ignora.
- [x] El error se registra con `Log` (código de error de Windows incluido). `Engine` y `Runner` reciben el registro y lo pasan en `Spec::log`.
- [x] La ejecución continúa como hoy (no se cambia el comportamiento visible).

### US-004: Bloques `unsafe` mínimos (ENG-14)
**Description:** As a mantenedor, I want each `unsafe` block to cover one FFI call so that the safety argument is local and checkable.

**Acceptance Criteria:**
- [x] Confirmar en `resume` (~362) que un único `unsafe` cubre toda la función.
- [x] Cada bloque `unsafe` envuelve solo la llamada FFI, con un `// SAFETY:` que nombre la invariante concreta.
- [ ] El número de bloques `unsafe` del crate no aumenta (hoy son 10, en 5 ficheros). **No se cumple: son 16**, porque leer el portapapeles son siete llamadas y antes compartían un bloque. Contradice el criterio anterior, que se ha preferido: cada llamada dice por qué es válida.
- [x] `cargo clippy` sin avisos nuevos de `undocumented_unsafe_blocks` si se activa en el PRD de calidad.

### US-005: Código de error de `ShellExecuteW` registrado (UTL-13)
**Description:** As a mantenedor, I want the `ShellExecuteW` return code logged so that a failed browser open can be diagnosed.

**Acceptance Criteria:**
- [x] Confirmar en `browser.rs` (~13–23) que el código devuelto por `ShellExecuteW` se descarta y el error siempre dice «no hay un navegador».
- [x] El código se registra con `Log`.
- [x] El texto que ve la persona usuaria no cambia (si el texto sale de `app/i18n/`, no se toca).

### US-006: Parte pura de las funciones FFI probada (TST-11)
**Description:** As a mantenedor, I want the pure logic around FFI tested so that untested Win32 calls stay the only untested part.

**Acceptance Criteria:**
- [x] Identificar la validación y la decisión dentro de `clipboard.rs`, `alert.rs` y `browser.rs`, separadas de la llamada FFI.
- [x] Cada parte pura tiene una prueba con nombre de frase (en español, como las demás).
- [x] No se añade simulación de Win32.

### US-007: `# Errors` en las APIs de procesos y navegador (DOC-01, parte de este módulo)
**Description:** As a mantenedor, I want the error contract of these APIs documented.

**Acceptance Criteria:**
- [x] Sección `# Errors` en las funciones públicas de `process.rs` y `browser.rs` que devuelven `Result`.
- [x] `cargo doc --workspace --no-deps --locked` sin avisos.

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
- Cada bloque `unsafe`, una sola llamada con su `SAFETY:` específico (16 bloques; ver US-004).
- Los fallos de Windows que cambian lo que pasa con un proceso quedan en el registro. Cerrar un handle propio y soltar el portapapeles no se comprueban: no hay nada que hacer si fallan.
- Cifra de hilos y handles registrada en US-002.

## Open Questions
- Resuelta: un nieto que retiene el pipe ocurre si el programa abre un servidor y termina. Cuesta dos hilos mientras el servidor viva, mucho menos que el propio servidor: basta con documentarlo.
- ¿El tiempo de gracia de 2 s tiene que ser configurable? Por ahora no se cambia.
