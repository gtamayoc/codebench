# Cómo contribuir

Gracias por tu interés en CodeBench Desktop. Antes de empezar, lee el [código de conducta](CODE_OF_CONDUCT.md). Si encuentras una vulnerabilidad, no abras un issue público: sigue la [política de seguridad](SECURITY.md).

## Antes de empezar

- Para cambios grandes, abre un issue y coméntalo antes de escribir el código.
- Lee la [guía de uso](docs/USO.md) y la [documentación de seguridad](docs/SEGURIDAD.md) para conocer el comportamiento esperado de la aplicación.
- La app Java en `src/` sigue siendo la referencia de comportamiento de la versión Rust en `app/`.

## Preparar el entorno

- Windows 10 u 11 con WebView2.
- **JDK 11 o posterior** con `javac` en el `PATH` o en `JAVA_HOME`.
- Para la app Rust y Tauri: los requisitos de [app/README.md](app/README.md).
- Para la app Java y sus comprobaciones: descarga los JAR de `lib/` con `tools\restore-lib.ps1`. Los JAR no se versionan.

## Comprobaciones antes de un pull request

**Versión Rust** (desde `app/`):

```powershell
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
npm run check
npm test
npm run build
```

**Versión Java** (desde la raíz del repositorio): compila con `javac --release 11` y ejecuta las comprobaciones de `tools/`. Los comandos exactos están en la sección [Comprobaciones locales](README.md#comprobaciones-locales) del README.

Si tu cambio afecta a la interfaz, comprueba también el texto en español e inglés.

## Reglas del proyecto

- **Compatibilidad con JDK 11** en la app Java y en las herramientas de compilación. Al actualizar Kotlin, comprueba que el compilador siga funcionando con JDK 11.
- **Sin binarios en el repositorio.** `.exe`, `.jar`, `.dll` y similares están ignorados en `.gitignore`. Las fuentes e iconos de `assets/` son la única excepción.
- **Textos y fixtures generados.** Los textos de `app/i18n/` y los fixtures de `app/crates/core/tests/fixtures/` los genera `tools/GoldenDump.java`. Cambia el generador y regenera los archivos en lugar de editarlos a mano.
- **Sin datos personales.** No incluyas rutas de tu equipo, nombres de usuario, direcciones de correo ni datos reales en el código, los tests o la documentación. Usa rutas genéricas como `C:\Ejemplo`.
- **Dependencias.** Antes de cambiar una versión, revisa la documentación oficial y la compatibilidad con JDK 11. Las versiones fijadas están en el [README](README.md#dependencias) y en [app/README.md](app/README.md).

## Pull requests

- Describe qué cambia y por qué, y enlaza el issue correspondiente.
- Indica qué comprobaciones ejecutaste y su resultado. La plantilla del PR incluye la lista.
- Prefiere cambios pequeños y centrados en un solo asunto.
- Escribe mensajes de commit claros y concretos.

## Licencia de las contribuciones

Al enviar una contribución aceptas que se distribuya bajo la [licencia MIT](LICENSE) del proyecto.
