# Cómo contribuir

Gracias por tu interés en CodeBench Desktop. Antes de empezar, lee el [código de conducta](CODE_OF_CONDUCT.md). Si encuentras una vulnerabilidad, no abras un issue público: sigue la [política de seguridad](SECURITY.md).

## Antes de empezar

- Para cambios grandes, abre un issue y coméntalo antes de escribir el código.
- Lee la [guía de uso](docs/USO.md) y la [documentación de seguridad](docs/SEGURIDAD.md) para conocer el comportamiento esperado de la aplicación.
- El código está en `app/`. [app/README.md](app/README.md) explica su estructura.

## Preparar el entorno

- Windows 10 u 11 con WebView2.
- Los requisitos de [app/README.md](app/README.md): Rust, Node, un JDK y las herramientas de Visual Studio.
- Los JAR de Kotlin para las pruebas: descárgalos en `lib/` con `tools\restore-lib.ps1`, que necesita Maven. No se versionan.

## Comprobaciones antes de un pull request

Desde `app/`:

```powershell
cargo fmt --all -- --check
cargo clippy --workspace --all-targets -- -D warnings
cargo test --workspace
npm run check
npm test
npm run build
```

GitHub las repite en cada pull request, junto con la aceptación del `.exe`. Pásalas antes en tu equipo e indica su resultado.

Si tu cambio afecta a la interfaz, comprueba también el texto en español e inglés.

## Reglas del proyecto

- **Compatibilidad con JDK 11** en los ayudantes de `app/crates/core/helper/`, que ejecutan las soluciones con el JDK de cada usuario.
- **Compatibilidad con los datos existentes.** Las sesiones y los ajustes que ya tienen los usuarios se tienen que seguir abriendo.
- **Sin binarios en el repositorio.** `.exe`, `.jar`, `.dll` y similares están ignorados en `.gitignore`. Las fuentes e iconos de `assets/` son la única excepción.
- **Textos en los dos idiomas.** Todo texto de la interfaz va en `app/i18n/`, en español y en inglés, con la misma clave.
- **Fixtures congelados.** Los de `app/crates/core/tests/fixtures/` se editan a mano, y solo cuando cambia a propósito lo que fijan. Su [README](app/crates/core/tests/fixtures/README.md) lo explica.
- **Sin datos personales.** No incluyas rutas de tu equipo, nombres de usuario, direcciones de correo ni datos reales en el código, los tests o la documentación. Usa rutas genéricas como `C:\Ejemplo`.
- **Dependencias.** Antes de cambiar una versión, revisa la documentación oficial. Las versiones fijadas están en [app/README.md](app/README.md).

## Pull requests

- Describe qué cambia y por qué, y enlaza el issue correspondiente.
- Indica qué comprobaciones ejecutaste y su resultado. La plantilla del PR incluye la lista.
- Prefiere cambios pequeños y centrados en un solo asunto.
- Escribe mensajes de commit claros y concretos.

## Licencia de las contribuciones

Al enviar una contribución aceptas que se distribuya bajo la [licencia MIT](LICENSE) del proyecto.
