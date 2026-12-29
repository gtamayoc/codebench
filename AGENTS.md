# CodeBench Desktop

Aplicación de Windows en Rust, Tauri 2 y Svelte 5. El código está en `app/`; `app/README.md` explica su estructura y las instrucciones de mantenimiento están en `README.md`.

## Dependencias

- Consulta el MCP Context7 antes de cambiar versiones, opciones de compilación o APIs de terceros. Usa `resolve-library-id` y después `query-docs` con la versión en uso o la versión propuesta.
- Verifica las versiones publicadas y la compatibilidad en las notas oficiales y, para Kotlin, en Maven Central.
- Los cuatro ayudantes de Java que ejecutan las soluciones están en `app/crates/core/helper/`. `build.rs` los compila con `javac --release 11` y los embebe en el `.exe`: no uses en ellos nada posterior a Java 11.
- Kotlin 2.5 exige un JDK 17 o posterior para su compilador: la app lo elige sola, y Kotlin no se ofrece si no hay ninguno (aprobado el 28-12-2026; ver `docs/decisiones-stack.md`, sección «Kotlin y JDK»).
- Los JAR de `lib/` no se versionan y solo sirven a las pruebas de Kotlin y a `e2e.ps1`. Se descargan con `tools\restore-lib.ps1` según `tools/dependencies/pom.xml`.

## Comprobaciones

- Antes de un commit, desde `app/`: `cargo fmt --all -- --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace`, `npm run check`, `npm test` y `npm run build`.
- Antes de entregar el `.exe`: `npm run build:exe` y `tools\e2e.ps1` (recorrido de aceptación en un escritorio aparte, sin usar el ratón ni el teclado).
- `.github/workflows/comprobaciones.yml` repite todo esto en GitHub y prueba el instalador: si cambia una comprobación, cambia en los dos sitios. Las acciones van fijadas por su commit.

## Reglas del código

- En Leet, Ctrl+Enter ejecuta los casos propios y Ctrl+Shift+Enter envía la solución a los casos juez. Ninguno ejecuta `main` (eso es «Ejecutar main», en el menú ⋯).
- Los casos juez y los envíos van en `workspace/judge` y `workspace/submissions`, no en la sesión.
- Los datos que ya tienen los usuarios se tienen que seguir abriendo. Los fixtures de `app/crates/core/tests/fixtures/` lo fijan: se editan a mano y solo cuando el cambio es a propósito.
- Los textos de la interfaz están en `app/i18n/`, en español y en inglés, con las mismas claves.
