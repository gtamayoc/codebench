# CodeBench: el código

La aplicación, en Rust, Tauri 2 y Svelte 5. Sustituye a una versión anterior en Java, que está en la etiqueta `java-final`.

## Estructura

| Carpeta | Contenido |
| --- | --- |
| `crates/core` | Lógica sin dependencias de Tauri |
| `crates/core/helper` | Los cuatro ayudantes de Java que ejecutan las soluciones. `crates/core/build.rs` los compila y los embebe |
| `src-tauri` | Ventana y puente con la interfaz |
| `ui` | Interfaz Svelte 5 + TypeScript |
| `i18n` | Textos en español e inglés |
| `tools` | Medición de tamaño, arranque y memoria (`measure.ps1`), aceptación sobre el `.exe` (`e2e.ps1`), capturas de la interfaz (`capture.mjs`), licencias de las dependencias (`licenses.mjs`) y prueba del instalador (`installer-test.ps1`) |

## Requisitos para compilar

- Rust MSVC. La versión está en `rust-toolchain.toml` (1.100.1) y `rustup` la elige sola en esta carpeta; si falta,
  `rustup toolchain install --no-self-update`. El mínimo es Rust 1.100, por `Child::main_thread_handle`.
- Visual Studio 2022 Build Tools con MSVC (14.44) y Windows SDK (10.0.26100).
- Node 22.22 o posterior de la serie 22, 24.15 o posterior de la serie 24, o 26 (probado con 24.21).
- JDK 11 o posterior (`JAVA_HOME` o `javac` en el `PATH`): `crates/core/build.rs` compila con `--release 11` los
  ayudantes de `crates/core/helper/`.
- Para las pruebas de Kotlin, los JAR de `../lib`, que se descargan antes con `..\tools\restore-lib.ps1`, y un JDK 17 o
  posterior: la prueba se detiene con un mensaje si no lo encuentra.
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

El instalador se hace después, con ese mismo `.exe`. La primera vez Tauri descarga NSIS:

```powershell
node tools\licenses.mjs paquete\licencias
Copy-Item ..\LICENSE paquete
npm run build:installer   # target\release\bundle\nsis\CodeBench_<versión>_x64-setup.exe
powershell -NoProfile -ExecutionPolicy Bypass -File tools\installer-test.ps1
```

`installer-test.ps1` instala, actualiza y desinstala en una carpeta aparte, sin accesos directos, y no deja nada
instalado. La configuración está en `src-tauri/tauri.installer.conf.json`.

`tools\e2e.ps1` copia el `.exe` solo a una carpeta vacía y recorre la aceptación en un escritorio de Windows aparte, por
el puerto de depuración de WebView2 (necesita JDK, Python y Node). Con `-Workspace <carpeta>` abre además una copia
de unos datos anteriores y comprueba que no pierden nada. [`docs/ACEPTACION.md`](../docs/ACEPTACION.md) dice qué cubre.

`node tools\capture.mjs <salida> "<nombre>:<ancho>x<alto>:<consulta>"` fotografía la interfaz en Edge sin ventana, con el
núcleo simulado (`ui/src/mock/`).

`tools\measure.ps1` mide el `.exe` en un escritorio aparte: tamaño, arranque y memoria (unos minutos; necesita Node).
Las cifras con las que comparar están en [`docs/decisiones-stack.md`](../docs/decisiones-stack.md).

## Publicar una versión

`.github/workflows/comprobaciones.yml` pasa las comprobaciones, compila el `.exe`, recorre la aceptación, prueba el
instalador y deja los dos en la ejecución. `publicar.yml` hace lo mismo con una etiqueta y, si todo va bien, publica en
Releases el instalador, el portable y un `.zip`.

1. Sube la versión en `src-tauri/tauri.conf.json` y `Cargo.toml`, y con `npm version <versión> --no-git-tag-version`.
   Actualiza `Cargo.lock` con `cargo update --workspace --offline` y llévalo todo a `main`.
2. Descarga el paquete de esa ejecución y prueba lo que [`docs/ACEPTACION.md`](../docs/ACEPTACION.md) pide mirar a mano.
3. Sube la etiqueta: `git tag v<versión>` y `git push origin v<versión>`. Tiene que coincidir con la de `tauri.conf.json`.

Al cambiar una comprobación, cámbiala también en `comprobaciones.yml`.

El paquete lleva en `licencias/` los textos de lo que el `.exe` tiene dentro. Los reúne `tools/licenses.mjs` a partir de
`Cargo.lock` y `package-lock.json`. Si una dependencia nueva se publica sin su texto, el flujo falla y dice cuál es:
cópialo de su repositorio a `tools/licenses/<crate>.txt`.

## Datos de referencia

`crates/core/tests/fixtures/` fija el comportamiento y los formatos que hay que conservar. Su
[README](crates/core/tests/fixtures/README.md) explica qué guarda cada archivo y cuándo se cambia.

## Datos

Junto al `.exe`: `workspace/` y `logs/`. Si la carpeta es de solo lectura, en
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
| uuid / windows-sys / thiserror | 1.30.0 / 0.101.0 / 2.0.27 |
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
