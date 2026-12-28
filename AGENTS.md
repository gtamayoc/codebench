# CodeBench Desktop

- Consulta el MCP Context7 antes de cambiar versiones, opciones de compilación o APIs de terceros. Usa `resolve-library-id` y después `query-docs` con la versión en uso o la versión propuesta.
- Verifica las versiones publicadas y la compatibilidad en las notas oficiales y en Maven Central. Java sigue compilándose con `javac --release 11`. Kotlin 2.5 exige un JDK 17 o posterior para su compilador: la app lo elige sola, y Kotlin no se ofrece si no hay ninguno (aprobado el 28-12-2026; ver `docs/decisiones-stack.md`, sección «Kotlin 2.5 y JDK»).
- Los JAR de `lib/` no se versionan: se descargan con `tools\restore-lib.ps1` según `tools/dependencies/pom.xml`. Compila con `javac --release 11` y ejecuta las comprobaciones de `tools/` antes de actualizar el portable.
- Consulta las instrucciones de mantenimiento en `README.md`.

## Versión Rust (`app/`)

- Antes de un commit, desde `app/`: `cargo fmt --all -- --check`, `cargo clippy --workspace --all-targets -- -D warnings`, `cargo test --workspace`, `npm run check`, `npm test` y `npm run build`.
- Antes de entregar el `.exe`: `npm run build:exe` y `tools\e2e.ps1` (recorrido de aceptación en un escritorio aparte, sin usar el ratón ni el teclado).
- La app Java sigue siendo la referencia de comportamiento: `tools/GoldenDump.java` regenera los fixtures y los textos de `app/i18n/`.
- En Leet, Ctrl+Enter ejecuta los casos propios y Ctrl+Shift+Enter envía la solución a los casos juez. Ninguno ejecuta `main` (eso es «Ejecutar main», en el menú ⋯).
- Los casos juez y los envíos van en `workspace/judge` y `workspace/submissions`, no en la sesión: la app Java la reescribe sin lo que no conoce.
