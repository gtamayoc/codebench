# CodeBench en Rust + Tauri

Migración de la app Java según `tasks/prd-rust-migration.md`. La app Java sigue en `src/`.

## Estructura

| Carpeta | Contenido |
| --- | --- |
| `crates/core` | Lógica sin dependencias de Tauri |
| `src-tauri` | Ventana y puente con la interfaz |
| `ui` | Interfaz Svelte 5 + TypeScript |
| `i18n` | Textos en español e inglés, generados desde la app Java |
| `tools` | Medición frente a Java (`measure.ps1`), aceptación sobre el `.exe` (`e2e.ps1`) y capturas de la interfaz (`capture.mjs`) |

## Requisitos para compilar

- Rust MSVC. La versión está en `rust-toolchain.toml` (1.100.1) y `rustup` la elige sola en esta carpeta; si falta,
  `rustup toolchain install --no-self-update`. El mínimo es Rust 1.100, por `Child::main_thread_handle`.
- Visual Studio 2022 Build Tools con MSVC (14.44) y Windows SDK (10.0.26100).
- Node 22.22 o posterior de la serie 22, 24.15 o posterior de la serie 24, o 26 (probado con 24.21).
- JDK 11 o posterior (`JAVA_HOME` o `javac` en el `PATH`): `crates/core/build.rs` compila con `--release 11` los
  ayudantes de las pruebas tipadas y del juez, que están en `crates/core/helper/`, y los embebe. Las pruebas de Kotlin usan los JAR de `../lib`, que se descargan antes con `..\tools\restore-lib.ps1`, y un JDK 17 o posterior para el compilador de Kotlin 2.5: la prueba se detiene con un mensaje si no lo encuentra.
- Python 3 en el `PATH`, solo para las pruebas de OnliCode y `tools\e2e.ps1`.

Quien solo ejecute `CodeBench.exe` necesita WebView2, incluido en Windows 10 y 11 actualizados.

## Comandos (desde `app/`)

```powershell
npm ci
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace      # un JDK, Python y los JAR de ..\lib
npm run check
npm test
npm run build
npm run build:exe   # target\release\CodeBench.exe
```

`tools\e2e.ps1` copia el `.exe` solo a una carpeta vacía y recorre la aceptación en un escritorio de Windows aparte, por
el puerto de depuración de WebView2 (necesita JDK, Python y Node). Con `-Workspace <carpeta>` comprueba además, sobre
una copia, que los datos creados por Java se abren y que Java vuelve a leerlos.

`node tools\capture.mjs <salida> "<nombre>:<ancho>x<alto>:<consulta>"` fotografía la interfaz en Edge sin ventana, con el
núcleo simulado (`ui/src/mock/`).

`tools\measure.ps1 -Java <portable Java>` compara el `.exe` con el portable Java en un escritorio aparte (unos
minutos; necesita un JDK y Node). La línea base está en `tasks/rust-linea-base.md`.

## Paridad con Java

`crates/core/tests/fixtures/` guarda las salidas de referencia; su README explica cómo regenerarlas y qué
comportamientos de Java hay que igualar.

## Datos

Junto al `.exe`, como en la app Java: `workspace/` y `logs/`. Si la carpeta es de solo lectura, en
`%LOCALAPPDATA%\CodeBench\data`. Para comprobar que unos datos reales se leen y se reescriben sin cambios (no los
modifica), desde Git Bash:

```sh
CODEBENCH_WORKSPACE="C:/ruta/workspace" cargo test -p codebench-core --test storage -- --ignored --nocapture
```

## Versiones fijadas

Las exactas están en `Cargo.lock` y `package-lock.json`.

| Dependencia | Versión |
| --- | --- |
| tauri / tauri-build / @tauri-apps/cli | 2.13.1 / 2.8.1 / 2.13.1 |
| tauri-plugin-dialog / @tauri-apps/api | 2.9.0 / 2.13.0 |
| @codemirror/view, state, commands, language | 6.44.5, 6.7.6, 6.11.2, 6.13.1 |
| @codemirror/lang-java, lang-python, legacy-modes, lint, search | 6.0.3, 6.2.1, 6.5.5, 6.9.8, 6.7.3 |
| wry / tao | 0.58.2 / 0.38.0 |
| serde_json | 1.0.157 |
| uuid / windows-sys / thiserror | 1.30.0 / 0.101.0 / 2.0.21 |
| rusqlite (SQLite compilado dentro del `.exe`) | 0.44.0 |
| ureq (TLS de Windows) | 3.6.0 |
| svelte / svelte-check | 5.63.0 / 4.8.2 |
| vite / @sveltejs/vite-plugin-svelte | 8.4.6 / 7.4.0 |
| typescript | 7.1.2 |
| vitest / jsdom / @testing-library/svelte | 5.1.2 / 31.3.0 / 5.4.2 |

## Notas

- Todo componente `.svelte` necesita `<script lang="ts">`; sin él, `npm run check` no puede importarlo.
- WebView2 guarda su perfil en `workspace\webview`, con los demás datos: el portable no escribe fuera.
- Un comando nuevo necesita su permiso `allow-…` en `src-tauri/capabilities/default.json`. Sin él, la ventana recibe un
  error; una prueba avisa si falta.
