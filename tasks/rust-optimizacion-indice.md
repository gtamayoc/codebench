# Optimización Rust por módulo — índice

**Rama:** `optimizacion/rust-por-modulo` (desde `main`, base `5cb7d36`).
**Origen:** auditoría de `rust-best-practices` del 28/12/2026: `docs/PRD_RUST_BEST_PRACTICES.md` (catálogo, sección 17), `docs/RUST_AUDIT_REPORT.md` (informe) y `docs/RUST_IMPLEMENTATION_PLAN.md` (plan).
**Estado (29-12-2026):** los diez módulos están terminados. Solo queda fuera el CI (CFG-06). Las mediciones están en `docs/RUST_AUDIT_REPORT.md`, sección 7.

## 1. Línea base verificada (28-12-2026, antes de empezar)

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

Cada módulo es un commit. La tabla «Resultado» de cada PRD dice qué se hizo en cada historia y qué se cerró sin cambio.

| # | Módulo | PRD | Commit | Lo principal |
| --- | --- | --- | --- | --- |
| 1 | Texto | `tasks/prd-rust-opt-texto.md` | `219d94e` | JSON y Markdown en tiempo lineal |
| 2 | Casos y medición | `tasks/prd-rust-opt-casos-medicion.md` | `89aec49` | Tipos de parámetro cerrados y errores con tipo |
| 3 | Juez | `tasks/prd-rust-opt-juez.md` | `c0e6365` | Los envíos simultáneos ya no se pierden |
| 4 | Procesos y FFI | `tasks/prd-rust-opt-procesos-ffi.md` | `e5c9def` | Cada proceso arranca y termina unos 65 ms antes |
| 5 | Motor | `tasks/prd-rust-opt-motor.md` | `748e5b2` | Un resultado inesperado es un error, no un cierre |
| 6 | Persistencia Leet | `tasks/prd-rust-opt-persistencia-leet.md` | `fde1e52` | Sesiones que se leen siete veces más rápido |
| 7 | Proyecto OnliCode y datos | `tasks/prd-rust-opt-proyecto-onlicode.md` | `fe0bf27` | Árbol nueve veces más rápido; nada se lee fuera del proyecto |
| 8 | IPC Leet y juez | `tasks/prd-rust-opt-ipc-leet-juez.md` | `9010024` | Los fallos llegan a la interfaz con su explicación |
| 9 | Puente Tauri | `tasks/prd-rust-opt-puente-tauri.md` | `5a1d255` | Permisos por comando |
| 10 | Calidad transversal | `tasks/prd-rust-opt-calidad-transversal.md` | `4bbd484` | Un fallo en un comando ya no cierra la app |

El mensaje de `219d94e` atribuye las mejoras de velocidad a «US-001 y US-002». Son US-004 (JSON) y US-002 (Markdown). El commit ya estaba subido y no se reescribe.

## 3. Decisiones tomadas

El encargo fue seguir sin pausas, así que estas decisiones se tomaron durante el trabajo. La app Java es la referencia, y en la duda se eligió lo que no pierde datos. Todas se pueden cambiar.

1. **TAU-01, enlaces dentro del proyecto.** Borrar un enlace borra solo el enlace. Leer, abrir o ejecutar a través de uno que sale del proyecto es un error.
2. **TAU-03, permisos.** Uno por comando. `open_project` sigue admitiendo cualquier carpeta, como en Java. La única ventana necesita todos los permisos: lo que se limita son otras ventanas y los comandos nuevos.
3. **DOM-01, errores.** Con tipo (`thiserror`), módulo a módulo y con los mismos mensajes.
4. **TAU-05, `panic = "abort"`.** Se quita: el `.exe` pasa de 6,0 a 10,7 MB, por debajo del límite de 15.
5. **DOM-04, archivos que no son UTF-8.** Se leen como antes, pero el original se guarda en `<archivo>.corrupt` antes de sustituirlo.
6. **DOM-17, copias de `config.json` dañado.** Numeradas, sin sustituir ni repetir ninguna, hasta 20.
7. **CFG-06, CI.** Rust 1.100.1 fijado, sin flujo de GitHub. Subir uno exige una credencial con el permiso `workflow`, y se decidió no usarla. Las comprobaciones se pasan a mano.
8. **TAU-11, cursor de OnliCode.** Sin cambio: Java también lo guarda en 0.

### Diferencias con la app Java

- Java borra el contenido de una carpeta enlazada; Rust, solo el enlace. Java lee a través de un enlace que sale del proyecto; Rust no.
- Java repite un proyecto en recientes si su ruta se escribe de otra forma; Rust no.
- Una sesión con un lenguaje desconocido se abre en Java como Java; Rust la omite y lo registra. El archivo no se toca.
- Rust acepta el lenguaje en minúsculas en una ficha; Java la rechaza.
- En una ficha, una firma sin la línea `->` vale en Java como si devolviera `int`; en Rust es un error. Ya era así, y ninguna historia pedía cambiarlo.

## 4. Orden seguido

El de la tabla de la sección 2: primero los módulos de los que dependen los demás; los que tocan la ventana, al final.

## 5. Correcciones al informe

Al verificar el código para redactar los PRD se encontraron estas diferencias con `docs/RUST_AUDIT_REPORT.md`. Los PRD usan la ruta correcta; las secciones 1 a 6 del informe se dejan como estaban.

- **ENG-05 y ENG-06:** la ruta es `app/crates/core/src/process.rs`. `engine/process.rs` no existe.
- **TST-03:** la llamada `find_jdks(...).remove(0)` está en `app/crates/core/tests/generator.rs:209`, no en `generator.rs:203`.
- **TAU-07:** el tope existente (`MAX_DOWNLOAD`, 4 MiB) está en `app/crates/core/src/problem_file.rs:22`, no en `src-tauri`.
- **TAU-12:** `list_sessions` (`leet.rs`) llama a `store.list()` (`crates/core/src/store.rs:36`). El cuello está en el núcleo.
- **Estado de commits:** el informe dice «sin commits». El historial tiene dos commits de Rust (`cfb7649`, `5cb7d36`), y `[workspace.lints]` ya está en `app/Cargo.toml`.
- **`main.rs:164` (`expect`):** está dentro de `#[cfg(test)]`. No es un hallazgo de producción.

## 6. Qué está verificado y qué no

- **Verificado:** cada hallazgo se confirmó en el código antes de cambiarlo, y las correcciones de comportamiento llevan su prueba. Cada PRD dice cuáles se vieron fallar antes del cambio. `docs/PRD_RUST_BEST_PRACTICES.md`, sección 17, dice cómo quedó cada uno.
- **Aceptación con el `.exe`:** `tools\e2e.ps1`, 32 comprobaciones sin fallos.
- **Sin verificar:** un enlace a un archivo no se ha podido probar en este equipo (con carpetas enlazadas sí). El resto de límites está en el informe, sección 7.5.

## 7. Cómo revisar

1. Leer las decisiones de la sección 3. Son lo único que depende de una preferencia.
2. Revisar un commit por módulo, con la tabla «Resultado» de su PRD al lado.
3. Los commits no llevan `Co-Authored-By` desde el 29-12-2026. Los siete anteriores ya estaban subidos y se quedan como están.
